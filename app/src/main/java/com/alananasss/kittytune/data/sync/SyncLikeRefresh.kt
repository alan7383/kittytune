package com.alananasss.kittytune.data.sync

internal fun syncLikeNeedsRefresh(present: Boolean, localAt: Long?, winnerAt: Long): Boolean =
    !present || (winnerAt > 0L && localAt != winnerAt)
