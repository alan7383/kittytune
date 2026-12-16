package com.alananasss.kittytune.ui.library

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Both SoundCloud library endpoints return timestamps ending in a literal UTC Z. */
internal fun libraryUtcParser() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}
