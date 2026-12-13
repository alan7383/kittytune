package com.alananasss.kittytune.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.ui.home.rememberFilteredTracks

/**
 * The number of liked tracks to show for the listener's own account: the length of the synced likes
 * library (what Liked Tracks lists), not SoundCloud's counter.
 *
 * SoundCloud's `likes_count` counts every track ever liked, deleted ones included: it is never
 * lowered when a liked track is removed or taken down. `track_likes` only returns tracks that still
 * exist. On a real account `likes_count` read 5 152 while the library held 4 776, and the 376 ids in
 * between (from `me/track_likes/ids`) no longer resolve through `/tracks` at all. The profile's own
 * list stops after a few pages, so its size is not the answer either.
 *
 * The counter stays the fallback while the library is empty (first sync, not loaded yet), and on
 * somebody else's profile, where nobody walks their likes.
 */
internal fun ownLikesCount(libraryCount: Int, apiCount: Int): Int =
    if (libraryCount > 0) libraryCount else apiCount

@Composable
internal fun rememberOwnLikesCount(apiCount: Int): Int {
    val liked by LikeRepository.likedTracks.collectAsState()
    return ownLikesCount(libraryCount = rememberFilteredTracks(liked).size, apiCount = apiCount)
}
