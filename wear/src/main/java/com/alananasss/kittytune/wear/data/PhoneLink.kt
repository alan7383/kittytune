package com.alananasss.kittytune.wear.data

import android.content.Context
import com.alananasss.kittytune.wear.common.WearConstants
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Questions to the KittyTune of the paired phone, and its answers. */
interface PhoneLink {
    /** The phone that would answer, or null when none is within reach. */
    suspend fun phone(): String?

    suspend fun request(path: String, payload: ByteArray = ByteArray(0), timeoutMs: Long = COMMAND_TIMEOUT_MS): ByteArray

    companion object {
        const val COMMAND_TIMEOUT_MS = 15_000L

        /** For what the phone has to ask the internet for first. */
        const val SLOW_TIMEOUT_MS = 40_000L
    }
}

class NoPhoneException : Exception("No phone connected")

/** [PhoneLink] over the Wearable Data Layer. */
class DataLayerPhoneLink(context: Context) : PhoneLink {
    private val messages by lazy { Wearable.getMessageClient(context.applicationContext) }
    private val capabilities by lazy { Wearable.getCapabilityClient(context.applicationContext) }

    override suspend fun phone(): String? = runInterruptible(Dispatchers.IO) {
        val capability = capabilities.getCapability(WearConstants.CAPABILITY_PHONE_APP, CapabilityClient.FILTER_REACHABLE)
        Tasks.await(capability, 8, TimeUnit.SECONDS).nodes
            .sortedWith(compareByDescending<Node> { it.isNearby }.thenBy { it.id })
            .firstOrNull()?.id
    }

    // A request has exactly one recipient. Trying a toggle again on another phone could execute it twice, so a
    // timeout is reported without an automatic retry.
    override suspend fun request(path: String, payload: ByteArray, timeoutMs: Long): ByteArray {
        val node = phone() ?: throw NoPhoneException()
        return runInterruptible(Dispatchers.IO) {
            Tasks.await(messages.sendRequest(node, path, payload), timeoutMs, TimeUnit.MILLISECONDS)
        }
    }
}
