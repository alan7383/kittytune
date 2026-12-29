package com.alananasss.kittytune

import android.content.ContextWrapper
import android.content.SharedPreferences
import com.alananasss.kittytune.data.local.AppIconSwitcher
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.TrackSwipeAction
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.LauncherShortcuts
import com.alananasss.kittytune.ui.common.SwipeToPlayNextMath
import com.alananasss.kittytune.ui.search.ProcessTextResult
import com.alananasss.kittytune.ui.search.ProcessTextSearchSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

/**
 * Unit tests for SoundCloud Lot 4 parity features:
 * - TrackSwipeAction default (REMOVE) and toggle persistence
 * - SwipeToPlayNext geometry (20% threshold + resistance curve)
 * - PROCESS_TEXT query sanitization and 5-item result merging
 * - LauncherShortcuts dynamic component resolution across AppIconSwitcher aliases
 */
class Lot4ParityTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun createPreferences(
        initialValues: Map<String, Any> = emptyMap(),
    ): Pair<PlayerPreferences, MutableMap<String, Any>> {
        val values = initialValues.toMutableMap()
        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "putString", "putBoolean", "putInt", "putFloat", "putLong" -> {
                    values[args!![0] as String] = args[1]
                    proxy
                }
                "remove" -> {
                    values.remove(args!![0] as String)
                    proxy
                }
                "apply", "commit" -> true
                else -> proxy
            }
        } as SharedPreferences.Editor

        val store = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when {
                method.name == "edit" -> editor
                method.name == "contains" -> values.containsKey(args!![0])
                method.name == "getAll" -> values.toMap()
                method.name.startsWith("get") -> values[args!![0]] ?: args[1]
                else -> null
            }
        } as SharedPreferences

        val prefs = PlayerPreferences(object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String?, mode: Int) = store
            override fun getFilesDir() = temp.root
            override fun getPackageName() = "com.alananasss.kittytune"
        })
        return prefs to values
    }

    private fun fakeTrack(id: Long) = Track(
        id = id,
        title = "Track $id",
        artworkUrl = null,
        durationMs = 180_000L,
        user = User(id = 100L + id, username = "Artist $id", avatarUrl = null),
    )

    private fun fakeUser(id: Long) = User(id = id, username = "User $id", avatarUrl = null)

    private fun fakePlaylist(id: Long) = Playlist(
        id = id,
        title = "Playlist $id",
        artworkUrl = null,
        calculatedArtworkUrl = null,
        trackCount = 10,
        user = fakeUser(id + 1000L),
    )

    @Test
    fun `track swipe action defaults to existing remove behavior and persists play next`() {
        val (prefs, _) = createPreferences()
        assertEquals(TrackSwipeAction.REMOVE, prefs.getTrackSwipeAction())

        prefs.setTrackSwipeAction(TrackSwipeAction.PLAY_NEXT)
        assertEquals(TrackSwipeAction.PLAY_NEXT, prefs.getTrackSwipeAction())

        val (corruptPrefs, _) = createPreferences(mapOf("track_swipe_action" to "UNKNOWN_VALUE"))
        assertEquals(TrackSwipeAction.REMOVE, corruptPrefs.getTrackSwipeAction())
    }

    @Test
    fun `swipe to play next threshold respects 20 percent width clamped between min and max`() {
        assertEquals(200f, SwipeToPlayNextMath.thresholdPx(1000f, minPx = 120f, maxPx = 280f), 0.01f)
        assertEquals(120f, SwipeToPlayNextMath.thresholdPx(300f, minPx = 120f, maxPx = 280f), 0.01f)
        assertEquals(280f, SwipeToPlayNextMath.thresholdPx(2000f, minPx = 120f, maxPx = 280f), 0.01f)
        assertEquals(120f, SwipeToPlayNextMath.thresholdPx(0f, minPx = 120f, maxPx = 280f), 0.01f)
    }

    @Test
    fun `swipe to play next applies linear drag before threshold and damped resistance past it`() {
        assertEquals(0f, SwipeToPlayNextMath.applyResistance(-15f, 150f, 300f), 0.01f)
        assertEquals(100f, SwipeToPlayNextMath.applyResistance(100f, 150f, 300f), 0.01f)
        assertEquals(190f, SwipeToPlayNextMath.applyResistance(250f, 150f, 300f), 0.01f)
        assertEquals(300f, SwipeToPlayNextMath.applyResistance(5000f, 150f, 300f), 0.01f)
    }

    @Test
    fun `process text sanitizes multiline selections and caps top results at 5`() {
        assertEquals("", ProcessTextSearchSupport.sanitizeQuery(null))
        assertEquals("", ProcessTextSearchSupport.sanitizeQuery("   \n\t  "))
        assertEquals(
            "crystal castles kerosene",
            ProcessTextSearchSupport.sanitizeQuery("  crystal   castles\n\tkerosene  "),
        )
        val overlong = "a".repeat(250)
        assertEquals(160, ProcessTextSearchSupport.sanitizeQuery(overlong).length)

        val tracks = (1L..6L).map(::fakeTrack)
        val users = (10L..12L).map(::fakeUser)
        val playlists = (20L..22L).map(::fakePlaylist)

        val merged = ProcessTextSearchSupport.mergeTopResults(tracks, users, playlists)
        assertEquals(ProcessTextSearchSupport.MAX_INLINE_RESULTS, merged.size)
        assertEquals(3, merged.count { it is ProcessTextResult.TrackItem })
        assertEquals(1, merged.count { it is ProcessTextResult.ArtistItem })
        assertEquals(1, merged.count { it is ProcessTextResult.PlaylistItem })

        val trackOnly = ProcessTextSearchSupport.mergeTopResults(tracks, emptyList(), emptyList())
        assertEquals(5, trackOnly.size)
        assertTrue(trackOnly.all { it is ProcessTextResult.TrackItem })
    }

    @Test
    fun `launcher shortcuts bind to active app icon alias`() {
        val (prefs, _) = createPreferences()
        val fakeCtx = object : ContextWrapper(null) {
            override fun getPackageName() = "com.alananasss.kittytune"
            override fun getSharedPreferences(name: String?, mode: Int) =
                throw UnsupportedOperationException()
        }
        assertEquals(
            "com.alananasss.kittytune.${AppIconSwitcher.aliasName("default")}",
            LauncherShortcuts.activeLauncherClassName(fakeCtx, "default"),
        )
        assertEquals(
            "com.alananasss.kittytune.${AppIconSwitcher.aliasName("black")}",
            LauncherShortcuts.activeLauncherClassName(fakeCtx, "black"),
        )
        assertEquals(
            "com.alananasss.kittytune.LauncherIconKittyDjAlias",
            LauncherShortcuts.activeLauncherClassName(fakeCtx, "kitty_dj"),
        )
        // Also ensure prefs lookup resolves clean alias component when iconId omitted
        prefs.setAppIconId("black")
        assertEquals("LauncherIconBlackAlias", AppIconSwitcher.aliasName(prefs.getAppIconId()))
    }
}
