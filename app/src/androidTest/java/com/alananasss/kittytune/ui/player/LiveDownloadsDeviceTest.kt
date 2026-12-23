package com.alananasss.kittytune.ui.player

import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.data.network.getPlaylistMobile
import com.alananasss.kittytune.data.network.searchPlaylistsPageMobile
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadHealth
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.library.PlaylistDetailScreen
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Damaged downloads and desktop issue #208 with real songs from SoundCloud and YouTube, as a guest.
 *
 * Skipped unless the instrumentation runs with `-e live 1`, on an installation without an account.
 */
@RunWith(AndroidJUnit4::class)
class LiveDownloadsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val dao get() = AppDatabase.getDatabase(context).downloadDao()
    private lateinit var vm: PlayerViewModel

    private fun <T> main(action: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(action) }
        return result!!.getOrThrow()
    }

    private fun log(text: String) { android.util.Log.i("LiveDownloads", text) }

    private fun until(what: String, seconds: Int = 60, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!condition()) {
            if (System.currentTimeMillis() > end) fail("never: $what (" + main {
                "index ${vm.currentQueueIndex}, playing ${MusicManager.player.isPlaying}, wanted ${vm.playWhenReady}, " +
                    "at ${MusicManager.player.currentPosition}, error ${MusicManager.player.playerError}, " +
                    "uri ${MusicManager.player.currentMediaItem?.localConfiguration?.uri?.toString()?.take(90)}"
            } + ")")
            Thread.sleep(100)
        }
        log("ok: $what")
    }

    private fun youtube(query: String): List<Track> {
        StreamResolver.ensureExtractorReady()
        val service = ServiceList.YouTube
        return SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf("videos"), ""))
            .relatedItems.filterIsInstance<StreamInfoItem>().filter { it.duration in 60..400 }
            .map {
                Track(it.url.hashCode().toLong(), it.name, null, it.duration * 1000L, User(0L, it.uploaderName ?: "YouTube", null),
                    permalinkUrl = it.url, source = "youtube")
            }
    }

    private fun saved(track: Track): String = runBlocking { dao.getTrack(track.id)?.localAudioPath.orEmpty() }

    private fun download(track: Track) {
        DownloadManager.downloadTrack(track)
        until("downloaded ${track.source} ${track.id} ${track.title}", 120) { saved(track).isNotEmpty() }
        log("saved as ${saved(track).take(60)}")
    }

    /** What the saved audio of [track] becomes: its first [keep] parts of its bytes, or rubbish. */
    private fun damage(track: Track, keep: Float?) {
        val path = saved(track)
        val uri = if (path.startsWith("content://")) Uri.parse(path) else Uri.fromFile(File(path.removePrefix("file://")))
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val damaged = if (keep == null) ByteArray(60_000) { 9 } else bytes.copyOf((bytes.size * keep).toInt())
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(damaged) }
    }

    private fun playing(index: Int, track: Track) = main {
        vm.currentQueueIndex == index && vm.currentTrack?.id == track.id && MusicManager.player.isPlaying && MusicManager.player.currentPosition > 500
    }

    private fun live(test: () -> Unit) {
        assumeTrue("run with -e live 1", InstrumentationRegistry.getArguments().getString("live") == "1")
        assumeTrue("an account is signed in", TokenManager(context).getAccessToken().isNullOrBlank())
        TokenManager(context).setGuestMode(true)
        PlayerPreferences(context).setCrossfadeEnabled(false)
        main {
            compose.activity.setContent { MaterialTheme { } }
            vm = (context.applicationContext as KittyTuneApp).playerViewModel
        }
        val restoring = PlayerViewModel::class.java.getDeclaredField("isRestoringSession").apply { isAccessible = true }
        until("session restored") { main { !restoring.getBoolean(vm) } }
        main {
            if (vm.shuffleEnabled) vm.toggleShuffle()
            while (vm.repeatMode != RepeatMode.NONE) vm.toggleRepeatMode()
        }
        try { test() } finally {
            main { vm.resetPlaybackState() }
            runBlocking { dao.getAllTracksList() }.forEach { DownloadManager.deleteTrack(it.id) }
            Thread.sleep(1_000)
        }
    }

    @Test
    fun damagedDownloadsPlayAndDeletingOneKeepsTheQueue() = live {
        val (sc, scCut) = runBlocking { RetrofitClient.create(context).searchTracks("indie rock original song", limit = 40) }.collection
            .filter { (it.durationMs ?: 0L) in 60_000L..400_000L && it.policy != "BLOCK" && it.policy != "SNIP" &&
                it.media?.transcodings.orEmpty().any { t -> t.format?.protocol == "progressive" } }
        val found = listOf("daft punk around the world", "queen bohemian rhapsody", "coldplay yellow").flatMap(::youtube)
        val yt = found.first { it.id < 0 }
        val ytCut = found.first { it.id > 0 }
        listOf(sc, yt, scCut, ytCut).forEach(::download)
        damage(sc, null); damage(yt, 0f); damage(scCut, 0.5f); damage(ytCut, 0.5f)

        main { vm.playPlaylist(listOf(sc, yt, scCut, ytCut, sc), 0, autoPlay = true, respectShuffle = false) }
        until("the rubbish SoundCloud download plays, streamed") { playing(0, sc) }
        until("and is downloaded again behind it", 120) { !DownloadHealth.isBroken(sc.id) && DownloadHealth.canPlay(context, saved(sc)) }
        main { vm.playNext() }
        until("the emptied YouTube download plays, streamed") { playing(1, yt) }
        for ((index, track) in listOf(2 to scCut, 3 to ytCut)) {
            main { vm.playNext() }
            until("the ${track.source} download cut half way starts") { playing(index, track) }
            val half = track.durationMs!! / 2
            main { MusicManager.player.seekTo(half - 6_000) }
            until("and plays past the cut", 90) {
                main { vm.currentQueueIndex == index && MusicManager.player.isPlaying && MusicManager.player.currentPosition > half + 6_000 }
            }
        }

        main { vm.playPlaylist(listOf(sc, yt, sc, ytCut), 0, autoPlay = true, respectShuffle = false) }
        until("the queue with the same song twice plays") { playing(0, sc) }
        DownloadManager.deleteTrack(sc.id)
        until("the download is deleted") { saved(sc).isEmpty() }
        Thread.sleep(1_500)
        assertEquals(listOf(sc.id, yt.id, sc.id, ytCut.id), main { vm.queueState.map { it.id } })
        assertTrue("the song goes on", playing(0, sc))
        main { MusicManager.player.seekTo(MusicManager.player.duration - 2_500) }
        until("then comes the next song, not the same one") { playing(1, yt) }
        main { vm.playNext() }
        until("and the deleted download streams when its turn comes") { playing(2, sc) }
    }

    @Test
    fun aYoutubeSongShowsInASoundCloudPlaylistAndCanBeRemovedFromIt() = live {
        val playlist = runBlocking { RetrofitClient.create(context).searchPlaylistsPageMobile("my favourite songs", 50) }.collection
            .first { (it.trackCount ?: 0) in 3..40 }
        val song = youtube("daft punk around the world").first()
        val row = LocalPlaylist(playlist.id, playlist.title ?: "p", "x", "", playlist.trackCount ?: 0, isUserCreated = true)
        DownloadManager.removeTrackFromPlaylist(row.id, song.id)
        until("a clean start") { runBlocking { !DownloadManager.isTrackInPlaylist(row.id, song.id) } }
        runBlocking { dao.insertPlaylist(row) }
        open(playlist.id)
        val last = runBlocking { RetrofitClient.create(context).getPlaylistMobile(playlist.id) }.tracks!!.last { !it.title.isNullOrBlank() }
        assertTrue("the check sees the playlist's own songs", shows(last.title!!))
        assertFalse(shows(song.title!!))

        main { vm.addToPlaylist(row.id, song, row.title) }
        until("the song is added") { runBlocking { DownloadManager.isTrackInPlaylist(row.id, song.id) } }
        repeat(2) { visit -> open(row.id); until("visit ${visit + 1}: the YouTube song shows in it") { shows(song.title!!) } }
        download(song)
        open(row.id); until("it shows once downloaded") { shows(song.title!!) }
        DownloadManager.deleteTrack(song.id)
        until("the download is deleted") { saved(song).isEmpty() }
        open(row.id); until("it still shows without the download") { shows(song.title!!) }

        main {
            vm.trackForMenu = song; vm.tracksToAddInBulk = null
            vm.userPlaylists.clear(); vm.userPlaylists.add(row)
            compose.activity.setContent { MaterialTheme { Surface { AddToPlaylistContent(vm) } } }
        }
        val remove = context.getString(R.string.menu_remove)
        until("removing it is offered") { count(remove) == 1 }
        compose.onNodeWithText(remove).performClick()
        until("the sheet removes it") { runBlocking { !DownloadManager.isTrackInPlaylist(row.id, song.id) } && count(remove) == 0 }
        open(row.id)
        assertFalse(shows(song.title!!))
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun open(id: Long) {
        main { compose.activity.setContent { MaterialTheme { } } }
        compose.waitForIdle()
        main { compose.activity.setContent { MaterialTheme { Surface { PlaylistDetailScreen(id.toString(), {}, {}, vm) } } } }
        val list = hasScrollToNodeAction()
        until("the playlist is open") { compose.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() && count(runBlocking { dao.getPlaylist(id)!!.title }) > 0 }
        Thread.sleep(2_000)
    }

    /** Scrolls the open playlist down to [title]; the screen has other lists too, such as its buttons. */
    private fun shows(title: String): Boolean {
        val lists = compose.onAllNodes(hasScrollToNodeAction())
        return (0 until lists.fetchSemanticsNodes().size).any { runCatching { lists[it].performScrollToNode(hasText(title)) }.isSuccess }
            .also { shown -> screenshot("${System.currentTimeMillis()}-$shown") }
    }

    private fun screenshot(name: String) {
        val file = File(context.getExternalFilesDir("live")!!, "$name.png")
        file.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }
}
