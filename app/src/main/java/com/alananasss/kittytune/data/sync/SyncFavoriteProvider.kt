package com.alananasss.kittytune.data.sync

internal fun canonicalSyncProvider(source: String?): String? = source?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
    when (it) { "ytmusic", "youtube_music", "ytm" -> "youtube"; "sc" -> "soundcloud"; else -> it }
}
internal fun syncProviderMatches(local: String?, remote: String?): Boolean =
    canonicalSyncProvider(local) == canonicalSyncProvider(remote)
