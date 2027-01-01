package com.alananasss.kittytune.wear.playback

import com.alananasss.kittytune.wear.common.WearPlayRequest
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.data.WearPlaybackController

/** The player on the watch itself, which has to be given what to play. */
interface WatchTarget : WearPlaybackController {
    /** Carries on with what another device was playing. */
    suspend fun playQueue(queue: WearQueue, play: Boolean): Result<Unit>
    fun release()
}
