package com.alananasss.kittytune.data

import android.util.Log
import com.alananasss.kittytune.data.discord.DiscordPresenceActivity
import com.my.kizzy.rpc.KizzyRPC
import com.my.kizzy.rpc.RpcImage
import kotlinx.coroutines.CancellationException

class DiscordRPC(token: String) : KizzyRPC(token) {

    private val applicationId = "1473071817693331540"
    private val logoAssetId = "1473370878195794073"

    internal suspend fun updatePresence(activity: DiscordPresenceActivity) {
        try {
            setActivity(
                applicationId = applicationId,
                name = activity.name,
                details = activity.details,
                state = activity.state,
                largeImage = activity.artworkUrl?.let { RpcImage.ExternalImage(it) } ?: RpcImage.DiscordImage(logoAssetId),
                largeText = activity.artworkDescription,
                smallImage = null,
                buttons = activity.buttons.takeIf { it.isNotEmpty() },
                type = Type.LISTENING,
                statusDisplayType = activity.statusDisplayType,
                startTime = activity.startMs,
                endTime = activity.endMs,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("DiscordRPC", "Presence update failed", error)
        }
    }
}
