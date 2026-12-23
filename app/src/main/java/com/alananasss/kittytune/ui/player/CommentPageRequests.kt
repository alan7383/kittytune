package com.alananasss.kittytune.ui.player

/** Tracks the only comment request allowed to update the visible list, cursor and spinner. */
internal class CommentPageRequests {
    private var sequence = 0L
    private var active: Long? = null

    fun start(refresh: Boolean): Long? {
        if (!refresh && active != null) return null
        return (++sequence).also { active = it }
    }

    fun isCurrent(request: Long): Boolean = request == active

    fun finish(request: Long): Boolean {
        if (!isCurrent(request)) return false
        active = null
        return true
    }
}
