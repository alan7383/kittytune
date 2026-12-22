package com.alananasss.kittytune.ui.player

/** The queue once every copy of a song that no longer exists is taken out. */
internal data class QueueRemoval(
    /** Positions to remove, last first, so that removing one does not move the others. */
    val removed: List<Int>,
    /** Where the playing song is afterwards, or the one to play next when it was removed. -1 for an empty queue. */
    val currentIndex: Int,
    val currentRemoved: Boolean,
) {
    companion object {
        fun of(ids: List<Long>, currentIndex: Int, removedId: Long): QueueRemoval {
            val removed = ids.indices.filter { ids[it] == removedId }
            val left = ids.size - removed.size
            return QueueRemoval(
                removed = removed.asReversed(),
                currentIndex = (currentIndex - removed.count { it < currentIndex }).coerceIn(-1, left - 1)
                    .let { if (it < 0 && left > 0) 0 else it },
                currentRemoved = currentIndex in removed,
            )
        }
    }
}
