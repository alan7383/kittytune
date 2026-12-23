package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.LocalPlaylistCopy
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Liking someone's playlist neither copies it to this device nor makes it the user's own. */
class LikedPlaylistStaysOnlineTest {
    private val id = 987_001L

    private fun playlist(tracks: Int?, userId: Long = 55L) = Playlist(
        id, "Someone's list", null, null, tracks, user = User(userId, "Someone", null),
        permalinkUrl = "https://soundcloud.com/someone/sets/list",
    )

    private fun copy(own: Boolean = false, downloaded: Boolean = false, cover: String? = null, link: String? = null, rowId: Long = id) =
        LocalPlaylist(rowId, "Copy", "Someone", "", 0, own, cover, link, isDownloaded = downloaded)

    private fun created(vararg items: LibraryItem) = selectLibraryItems(
        items.toList(), emptyMap(), setOf(id), emptyList(),
        LibraryQuery(ownershipFilter = OwnershipFilter.CREATED, userId = 7L),
    )

    @Test
    fun onlyWhatSoundCloudCannotGiveBackIsKept() {
        assertTrue(LocalPlaylistCopy.isNeedless(copy(), isGuest = false))
        assertTrue(LocalPlaylistCopy.isNeedlessForLike(playlist(null), existing = null, isGuest = false))
        assertFalse("a guest has no account to hold it", LocalPlaylistCopy.isNeedlessForLike(playlist(null), null, isGuest = true))
        val kept = listOf(
            copy(own = true), copy(downloaded = true), copy(cover = "c.jpg"), copy(rowId = -3),
            copy(link = "yt_radio:abc"), copy(link = "https://open.spotify.com/playlist/x"), copy(link = "vk_playlist:1"),
        )
        kept.forEach { assertFalse(it.toString(), LocalPlaylistCopy.isNeedless(it, isGuest = false)) }
    }

    @Test
    fun whatSoundCloudSaysWinsOverACopy() {
        val stale = LibraryItem.PlaylistItem(playlist(0, userId = 0L).copy(artworkUrl = "cover.jpg"), 1L)
        val online = LibraryItem.PlaylistItem(playlist(333), 9L)
        fun build(local: LibraryItem) =
            buildLibraryItems(listOf(online), listOf(local), emptyList(), emptyList(), emptyMap(), emptySet())
                .single() as LibraryItem.PlaylistItem

        val shown = build(stale)
        assertEquals(333, shown.playlist.trackCount)
        assertEquals("cover.jpg", shown.playlist.artworkUrl)
        assertTrue("liked is not created", created(shown, stale).isEmpty())
        assertEquals(1, created(build(stale.copy(isOwn = true))).size)
    }

    @Test
    fun aRecentLikeShowsUntilTheAccountListsIt() {
        val recent = LibraryItem.PlaylistItem(playlist(null), 9L)
        assertEquals(listOf(recent), withRecentLikes(emptyList(), listOf(recent)))
        val online = LibraryItem.PlaylistItem(playlist(333), 8L)
        assertEquals(listOf(online), withRecentLikes(listOf(online), listOf(recent)))
    }
}
