package com.alananasss.kittytune.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The people this SoundCloud account has blocked, kept on SoundCloud and the same in every app: they can no longer
 * follow or write to the account. Not to be confused with [BlockManager], which only hides an artist's music here.
 */
object AccountBlocks {
    /** Compose state: whatever shows a blocked person changes as soon as this does. */
    var ids by mutableStateOf<Set<Long>>(emptySet())
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val turn = Mutex()
    private var owner = 0L

    fun isBlocked(userId: Long?): Boolean = userId != null && userId in ids

    /** Reads the list once per account; [me] is 0 when signed out, which empties it. A failure is tried again next time. */
    fun load(me: Long) {
        scope.launch { loadNow(me) }
    }

    internal suspend fun loadNow(me: Long, api: SoundCloudApi = RetrofitClient.create()) = turn.withLock {
        if (owner == me) return@withLock
        ids = emptySet()
        owner = 0L
        if (me == 0L) return@withLock
        try {
            ids = api.getBlockedUsers().mapNotNullTo(HashSet()) { urn -> parseSoundCloudUrnId(urn).takeIf { it > 0L } }
            owner = me
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** Blocks or unblocks and says how it went; it finishes even if the page is left. */
    fun set(userId: Long, blocked: Boolean) {
        if (userId <= 0L) return
        scope.launch {
            if (!change(userId, blocked)) Toaster.show(str("block_failed"))
            else Toaster.show(str(if (blocked) "comment_user_blocked" else "comment_user_unblocked"))
        }
    }

    internal suspend fun change(userId: Long, blocked: Boolean, api: SoundCloudApi = RetrofitClient.create()): Boolean = turn.withLock {
        try {
            val answer = if (blocked) api.blockUser(userId) else api.unblockUser(userId)
            if (!answer.isSuccessful) return@withLock false
            ids = if (blocked) ids + userId else ids - userId
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withLock false
        }
        if (blocked) stopFollowing(userId, api)
        true
    }

    /** A blocked person is not followed either: neither on SoundCloud nor in the library. */
    private suspend fun stopFollowing(userId: Long, api: SoundCloudApi) {
        try {
            if (!DownloadManager.isArtistSaved(userId)) return
            api.unfollowUser(userId)
            DownloadManager.deleteArtist(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}
