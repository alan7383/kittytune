package com.alananasss.kittytune.data

import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDownloaderTest {
    private fun track(id: Long) = Track(id = id, title = "Song $id", artworkUrl = null, durationMs = 180_000L, user = null)

    /** An app with one account, whose downloads take no time. */
    private inner class App : AutoDownloadPort {
        var account: Long? = 7L
        var likes = AutoList(emptyList(), complete = true)
        val playlists = HashMap<Long, AutoPlaylistContent>()
        val saved = LinkedHashSet<Long>()
        val asked = mutableListOf<Long>()
        val folders = HashMap<Long, String?>()
        val broken = HashSet<Long>()
        var net = AutoNetwork.READY
        var room = Int.MAX_VALUE
        var playing: Long? = null
        var beforeEach: (Long) -> Unit = {}

        override fun accountId() = account
        override suspend fun likes() = likes
        override suspend fun playlist(playlist: AutoPlaylist) = playlists[playlist.id] ?: AutoPlaylistContent.Unknown
        override suspend fun savedIds() = saved.toSet()
        override suspend fun remove(ids: List<Long>): List<Long> = (ids - setOfNotNull(playing)).also { saved -= it.toSet() }
        override suspend fun network(fresh: Boolean) = net
        override suspend fun hasRoom(track: Track) = saved.size < room
        override suspend fun download(tracks: List<AutoTrack>, mayStart: suspend (Track) -> Boolean, onDone: suspend (Track, Boolean) -> Unit) {
            for ((track, folder) in tracks) {
                beforeEach(track.id)
                if (!mayStart(track)) continue
                asked += track.id
                folders[track.id] = folder
                val ok = track.id !in broken && net == AutoNetwork.READY
                if (ok) saved += track.id
                onDone(track, ok)
            }
        }
    }

    private val app = App()
    private var stored: String? = null
    private val store = AutoDownloadStore({ stored }, { stored = it })
    private var now = 1_000_000L
    private val downloader = AutoDownloader(app, store, { now })

    private fun like(vararg ids: Long) { app.likes = AutoList(ids.map(::track), complete = true) }
    private fun likesOn() { store.update { it.copy(likesOf = setOf(7L)) } }
    private fun keep(id: Long, vararg tracks: Long) {
        store.update { it.copy(playlists = it.playlists + (id to AutoPlaylist(id, "P$id"))) }
        app.playlists[id] = AutoPlaylistContent.Loaded(AutoList(tracks.map(::track), complete = true), "P$id")
    }
    private fun round(isChanged: () -> Boolean = { false }) = runBlocking { downloader.round(isChanged) }
    private fun later(ms: Long = AUTO_REMOVE_DELAY_MS) { now += ms }

    @Test
    fun nothingHappensUntilItIsTurnedOn() {
        like(1, 2)
        assertEquals(AutoDownloadStatus.OFF, round().status)
        assertTrue(app.asked.isEmpty())
    }

    @Test
    fun likesAreDownloadedInTheirOrderAndOnlyOnce() {
        likesOn(); like(3, 1, 2)
        assertEquals(AutoDownloadStatus.UP_TO_DATE, round().status)
        assertEquals(listOf(3L, 1L, 2L), app.asked)
        round()
        assertEquals(3, app.asked.size)
        like(4, 3, 1, 2)
        round()
        assertEquals(listOf(3L, 1L, 2L, 4L), app.asked)
    }

    @Test
    fun aSongUnlikedIsRemovedALittleLater() {
        likesOn(); like(1, 2); round()
        like(1)
        val report = round()
        assertEquals(setOf(1L, 2L), app.saved)
        assertEquals(now + AUTO_REMOVE_DELAY_MS, report.nextCheckAt)
        later(); round()
        assertEquals(setOf(1L), app.saved)
    }

    @Test
    fun aSongLikedAgainInTimeIsNeverTouched() {
        likesOn(); like(1, 2); round()
        like(1); round()
        later(1_000); like(1, 2); round()
        like(1); round()
        later(AUTO_REMOVE_DELAY_MS - 1); round()
        assertEquals(setOf(1L, 2L), app.saved)
    }

    @Test
    fun aSongDownloadedByHandIsNeverRemoved() {
        app.saved += 1L
        likesOn(); like(1, 2); round()
        like(); round(); later(); round()
        assertEquals(setOf(1L), app.saved)
    }

    @Test
    fun aListReadInPartNeverRemovesAnything() {
        likesOn(); like(1, 2, 3); round()
        app.likes = AutoList(emptyList(), complete = false)
        round(); later(); round(); later(); round()
        assertEquals(setOf(1L, 2L, 3L), app.saved)
        // It can still bring songs in.
        app.likes = AutoList(listOf(track(9)), complete = false)
        round()
        assertTrue(9L in app.saved)
    }

    @Test
    fun aPlaylistThatCannotBeReadProtectsTheOtherLists() {
        likesOn(); like(1); keep(50, 2); round()
        app.playlists.remove(50)
        like(); round(); later(); round()
        assertEquals(setOf(1L, 2L), app.saved)
    }

    @Test
    fun aSongIsKeptAsLongAsOneListHoldsIt() {
        likesOn(); like(1, 2); keep(50, 2, 3); round()
        assertEquals("P50", app.folders[3])
        like(1); round(); later(); round()
        assertEquals(setOf(1L, 2L, 3L), app.saved)
        app.playlists[50] = AutoPlaylistContent.Loaded(AutoList(listOf(track(3)), complete = true), "P50")
        round(); later(); round()
        assertEquals(setOf(1L, 3L), app.saved)
    }

    @Test
    fun aPlaylistDeletedOnSoundCloudLeavesItsSongs() {
        keep(50, 1, 2); round()
        app.playlists[50] = AutoPlaylistContent.Gone
        likesOn(); like(); round(); later(); round()
        assertEquals(setOf(1L, 2L), app.saved)
        assertFalse(50L in store.value.playlists)
    }

    @Test
    fun anotherAccountKeepsTheFilesOfTheLast() {
        likesOn(); like(1, 2); round()
        app.account = null; like(); round(); later(); round()
        assertEquals(setOf(1L, 2L), app.saved)
        app.account = 8L; keep(50, 5); round(); later(); round()
        assertEquals(setOf(1L, 2L, 5L), app.saved)
    }

    @Test
    fun withoutTheRightNetworkNothingStarts() {
        likesOn(); like(1, 2)
        app.net = AutoNetwork.WAITING_FOR_WIFI
        assertEquals(AutoDownloadReport(AutoDownloadStatus.WAITING_FOR_WIFI, 2), round())
        app.net = AutoNetwork.OFFLINE
        assertEquals(AutoDownloadStatus.OFFLINE, round().status)
        assertTrue(app.asked.isEmpty())
        app.net = AutoNetwork.READY
        assertEquals(AutoDownloadStatus.UP_TO_DATE, round().status)
        assertEquals(setOf(1L, 2L), app.saved)
    }

    @Test
    fun losingTheNetworkIsNotTheSongsFault() {
        likesOn(); like(1, 2, 3)
        app.beforeEach = { if (it == 2L) app.net = AutoNetwork.WAITING_FOR_WIFI }
        assertEquals(AutoDownloadReport(AutoDownloadStatus.WAITING_FOR_WIFI, 2), round())
        assertTrue(store.value.failures.isEmpty())
        app.beforeEach = {}; app.net = AutoNetwork.READY; round()
        assertEquals(setOf(1L, 2L, 3L), app.saved)
    }

    @Test
    fun aSongThatCannotBeDownloadedWaitsLongerEachTime() {
        likesOn(); like(1, 2); app.broken += 1L
        round(); round()
        assertEquals(listOf(1L, 2L), app.asked)
        later(6 * 3_600_000L); round()
        assertEquals(listOf(1L, 2L, 1L), app.asked)
        later(6 * 3_600_000L); round()
        assertEquals(3, app.asked.size)
        later(24 * 3_600_000L); app.broken.clear(); round()
        assertTrue(1L in app.saved)
        assertTrue(store.value.failures.isEmpty())
    }

    @Test
    fun aServiceInTroubleIsLeftAloneAndTheRestStillComes() {
        likesOn(); like(*(1L..12L).toList().toLongArray()); app.broken += 1L..5L
        val first = round()
        assertEquals(AutoDownloadStatus.RETRYING, first.status)
        assertEquals(5, app.asked.size)
        later(15 * 60_000L); round()
        assertEquals((6L..12L).toSet(), app.saved)
    }

    @Test
    fun theLimitStopsTheRoundAndLiftingItGoesOn() {
        likesOn(); like(1, 2, 3); app.room = 2
        assertEquals(AutoDownloadReport(AutoDownloadStatus.STORAGE_FULL, 1), round())
        assertEquals(AutoDownloadReport(AutoDownloadStatus.STORAGE_FULL, 1), round())
        app.room = 10; round()
        assertEquals(setOf(1L, 2L, 3L), app.saved)
    }

    @Test
    fun aChangeInTheMiddleStartsOver() {
        likesOn(); like(1, 2, 3)
        var changed = false
        app.beforeEach = { if (it == 2L) changed = true }
        assertEquals(AutoDownloadStatus.CHANGED, round { changed }.status)
        assertEquals(setOf(1L), app.saved)
        app.beforeEach = {}; like(3); round(); later(); round()
        assertEquals(setOf(3L), app.saved)
    }

    @Test
    fun theSongBeingPlayedIsRemovedOnceItIsOver() {
        likesOn(); like(1); round()
        app.playing = 1L; like(); round(); later(); round()
        assertEquals(setOf(1L), app.saved)
        app.playing = null; round()
        assertTrue(app.saved.isEmpty())
    }

    @Test
    fun aDownloadDeletedByHandStaysDeletedUntilTheSongLeavesTheList() {
        likesOn(); like(1, 2); round()
        app.saved -= 1L
        store.update { it.copy(owned = it.owned - 1L, declined = setOf(1L)) }
        round()
        assertFalse(1L in app.saved)
        like(2); round(); like(1, 2); round()
        assertTrue(1L in app.saved)
    }

    @Test
    fun turningAPlaylistOffKeepsItsFiles() {
        keep(50, 1, 2); round()
        downloader.drop(50)
        likesOn(); like(9); round(); later(); round()
        assertEquals(setOf(1L, 2L, 9L), app.saved)
    }

    @Test
    fun aClockSetBackDoesNotRemoveOrBlockAnything() {
        likesOn(); like(1); round(); like(); round()
        now -= 100 * 24 * 3_600_000L; round()
        assertEquals(setOf(1L), app.saved)
        later(); round()
        assertTrue(app.saved.isEmpty())
    }

    @Test
    fun everythingIsRememberedAcrossARestart() {
        likesOn(); keep(50, 1, 2); app.broken += 2L; round()
        store.update { it.copy(declined = setOf(4L)) }
        assertEquals(store.value, AutoDownloadStateJson.read(stored))
        assertEquals(AutoDownloadState(), AutoDownloadStateJson.read("{broken"))
        assertEquals(AutoDownloadState(), AutoDownloadStateJson.read("null"))
        assertEquals(AutoDownloadState(), AutoDownloadStateJson.read(null))
    }

    @Test
    fun songsDownloadedTogetherNeverPassTheLimit() = runBlocking {
        val used = java.util.concurrent.atomic.AtomicLong(40)
        val budget = StorageBudget({ 100 }, { used.get() })
        val taken = (1L..50L).map { id -> async(Dispatchers.Default) { budget.reserve(id, 20) } }.awaitAll()
        assertEquals(3, taken.count { it })
        taken.forEachIndexed { i, ok -> if (ok) { used.addAndGet(20); budget.release(i + 1L) } }
        assertFalse(budget.hasRoom(99, 1))
        assertTrue(StorageBudget({ 0 }, { error("not needed without a limit") }).reserve(1, 1))
    }
}
