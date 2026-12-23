package com.alananasss.kittytune.data

import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.Deferred

/**
 * The playlist the last track went to, so the next one goes there without asking again.
 *
 * Meant for filling one playlist in a row, not as a lasting default: it is only held in memory, and lapses
 * [KEEP_MS] after the last track added. Another account never inherits it.
 */
class QuickAddPlaylist(private val now: () -> Long = System::currentTimeMillis) {
    data class Target(val id: Long, val title: String)

    private var target: Target? = null
    private var account = 0L
    private var usedAt = 0L

    fun remember(id: Long, title: String, account: Long) {
        target = Target(id, title)
        this.account = account
        usedAt = now()
    }

    fun current(account: Long): Target? =
        target?.takeIf { account == this.account && now() - usedAt in 0 until KEEP_MS }

    fun forget(id: Long) {
        if (target?.id == id) target = null
    }

    companion object {
        const val KEEP_MS = 15 * 60_000L
    }
}

/** "Added [track] to [playlistTitle]", with a way to send it elsewhere. */
data class PlaylistAddNotice(
    val track: Track,
    val playlistId: Long,
    val playlistTitle: String,
    val alreadyThere: Boolean,
    /** Tells two notices apart when the same track is added twice. */
    val number: Int,
    /** The ids the add really put in the playlist: only those may be taken out again. */
    val added: Deferred<Set<Long>>,
) {
    companion object {
        /** Long names are cut one by one, so that a long title never pushes the playlist's name out of the bar. */
        fun shorten(name: String, max: Int): String =
            if (name.length <= max) name else name.take(max - 1).trimEnd() + "…"
    }
}
