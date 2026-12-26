package com.alananasss.kittytune.data

import android.content.Context
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/**
 * Whether this device can play SoundCloud's best protected rendition, `aac_256k`.
 *
 * Each protected rendition has its own keys, and a Widevine module may be granted a license whose keys it then
 * cannot use for this one. Every other way to play the song asked for the same rendition again (the download, its
 * renewed license, the stream), so the song was skipped. Once the rendition has failed twice on a song, the lower
 * ones are asked for first.
 */
internal object ProtectedRenditions {
    const val BEST = "aac_256k"

    private const val PREFS = "protected_renditions"
    private const val KEY_UNPLAYABLE_ON = "best_unplayable_on"

    /** Songs whose best rendition failed once. The first failure may only be a license that went bad. */
    private val failedOnce: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun isBest(url: String?): Boolean = url != null && "/$BEST/" in url

    /** Remembered for this system build only: an update can bring a Widevine module that copes. */
    fun canPlayBest(context: Context): Boolean =
        prefs(context).getString(KEY_UNPLAYABLE_ON, null) != Build.FINGERPRINT

    /** The player could not decrypt or decode the protected audio at [url]. */
    fun onFailure(context: Context, trackId: Long, url: String?) {
        if (isBest(url) && isRepeatedFailure(trackId)) {
            prefs(context).edit().putString(KEY_UNPLAYABLE_ON, Build.FINGERPRINT).apply()
        }
    }

    internal fun isRepeatedFailure(trackId: Long): Boolean = !failedOnce.add(trackId)

    /** Sound came out: whatever failed before was not the rendition. */
    fun onPlaying(trackId: Long) { failedOnce.remove(trackId) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
