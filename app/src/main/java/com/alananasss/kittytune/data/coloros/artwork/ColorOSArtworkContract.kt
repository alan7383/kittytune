package com.alananasss.kittytune.data.coloros.artwork

import android.os.Bundle
import android.os.Parcel
import java.net.URI
import kotlin.math.abs

/**
 * Wire contract v1.1 for ColorOS Live Lyrics Bridge Dynamic Artwork providers.
 *
 * Mirrors `io.github.andrealtb.artwork.contract` strict validation rules:
 * - Framework primitive Bundle values only (String, Int, Long, Boolean)
 * - Max 48 keys, max 64-char keys, no FDs/nested Bundles, max 16 KiB Parcel
 * - Square MP4 (H.264/HEVC) <= 1280px, <= 20 MiB, <= 120s, 60s lease TTL
 */
object ColorOSArtworkContract {
    const val ACTION_BIND = "io.github.andrealtb.artwork.action.BIND_PROVIDER"
    const val META_PROTOCOL_MAJOR = "io.github.andrealtb.artwork.PROTOCOL_MAJOR"
    const val MAJOR = 1
    const val MINOR = 1
    const val MIME = "video/mp4"
    const val ORIENTATION = "square"
    const val MAX_TEXT = 512
    const val MAX_URL = 2048
    const val MAX_BUNDLE_BYTES = 16 * 1024
    const val MAX_RESOLUTION = 1280
    const val MAX_FILE_BYTES = 20L * 1024 * 1024
    const val MAX_VIDEO_DURATION_MS = 120_000L
    const val LEASE_MS = 60_000L
    const val MAX_DURATION_QUERY_MS = 7L * 24 * 60 * 60 * 1000
    const val MAX_RETRY_AFTER_MS = 24L * 60 * 60 * 1000

    private val OPAQUE_ID_REGEX = Regex("[A-Za-z0-9_-]{1,96}")
    private val REASON_REGEX = Regex("[a-z0-9_]*")
    private val APPLE_MUSIC_PATH_REGEX = Regex("/[a-zA-Z]{2}/(album|song)/.+")

    fun text(value: String?, limit: Int, required: Boolean): String {
        val result = value?.trim().orEmpty()
        if (result.length > limit || (required && result.isEmpty())) {
            throw IllegalArgumentException("invalid_text")
        }
        return result
    }

    fun opaqueId(value: String?): String {
        if (value == null || !OPAQUE_ID_REGEX.matches(value)) {
            throw IllegalArgumentException("invalid_id")
        }
        return value
    }

    fun supports(major: Int, mime: String?, orientation: String?): Boolean =
        major == MAJOR && MIME == mime && ORIENTATION == orientation

    fun isSquareWithinTolerance(width: Int, height: Int): Boolean {
        if (width < 1 || height < 1) return false
        return abs(width.toLong() - height.toLong()) * 100L <= maxOf(width, height).toLong() * 2L
    }

    fun validateAppleMusicUrl(input: String?): String {
        val value = text(input, MAX_URL, required = false)
        if (value.isEmpty()) return value
        try {
            val uri = URI(value)
            if (!"https".equals(uri.scheme, ignoreCase = true) ||
                !"music.apple.com".equals(uri.host, ignoreCase = true) ||
                uri.rawUserInfo != null ||
                uri.port != -1 ||
                uri.rawFragment != null ||
                uri.path == null ||
                !APPLE_MUSIC_PATH_REGEX.matches(uri.path)
            ) {
                throw IllegalArgumentException("invalid_apple_url")
            }
            return value
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (_: Exception) {
            throw IllegalArgumentException("invalid_apple_url")
        }
    }

    data class ArtworkQuery(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val appleMusicUrl: String,
        val displayWidthPx: Int,
        val displayHeightPx: Int,
        val maxWidth: Int,
        val maxHeight: Int,
        val maxFileBytes: Long,
    ) {
        init {
            text(title, MAX_TEXT, required = true)
            text(artist, MAX_TEXT, required = false)
            text(album, MAX_TEXT, required = false)
            validateAppleMusicUrl(appleMusicUrl)
            if (durationMs < 0L || durationMs > MAX_DURATION_QUERY_MS ||
                displayWidthPx !in 1..8192 ||
                displayHeightPx !in 1..8192 ||
                maxWidth !in 1..MAX_RESOLUTION ||
                maxHeight !in 1..MAX_RESOLUTION ||
                maxFileBytes !in 1L..MAX_FILE_BYTES
            ) {
                throw IllegalArgumentException("invalid_limits")
            }
        }
    }

    data class ArtworkAsset(
        val assetId: String,
        val version: String,
        val codec: String,
        val width: Int,
        val height: Int,
        val durationMs: Long,
        val fileBytes: Long,
        val validForMs: Long,
    ) {
        init {
            opaqueId(assetId)
            text(version, 96, required = true)
            text(codec, 64, required = true)
            if ((codec != "video/avc" && codec != "video/hevc") ||
                width !in 1..MAX_RESOLUTION ||
                height !in 1..MAX_RESOLUTION ||
                !isSquareWithinTolerance(width, height) ||
                durationMs !in 1L..MAX_VIDEO_DURATION_MS ||
                fileBytes !in 1L..MAX_FILE_BYTES ||
                validForMs !in 1L..LEASE_MS
            ) {
                throw IllegalArgumentException("invalid_asset")
            }
        }

        fun fits(query: ArtworkQuery): Boolean =
            width <= query.maxWidth && height <= query.maxHeight && fileBytes <= query.maxFileBytes
    }

    data class ArtworkResult(
        val status: Status,
        val asset: ArtworkAsset?,
        val retryAfterMs: Long,
        val reason: String,
    ) {
        enum class Status {
            READY, NO_MATCH, NO_MOTION, AMBIGUOUS, RETRY_LATER, NETWORK_BLOCKED, UNSUPPORTED, ERROR
        }

        init {
            if ((status == Status.READY) != (asset != null) ||
                retryAfterMs !in 0L..MAX_RETRY_AFTER_MS ||
                (retryAfterMs != 0L && status != Status.RETRY_LATER)
            ) {
                throw IllegalArgumentException("invalid_result")
            }
            val cleanReason = text(reason, 64, required = false)
            if (!REASON_REGEX.matches(cleanReason)) {
                throw IllegalArgumentException("invalid_reason")
            }
        }

        companion object {
            fun ready(asset: ArtworkAsset, reason: String): ArtworkResult =
                ArtworkResult(Status.READY, asset, 0L, reason)

            fun failure(status: Status, reason: String): ArtworkResult =
                ArtworkResult(status, null, 0L, reason)

            fun retryLater(retryAfterMs: Long, reason: String): ArtworkResult =
                ArtworkResult(Status.RETRY_LATER, null, retryAfterMs, reason)
        }
    }

    object BundleCodec {
        fun capabilities(localTestOnly: Boolean = false): Bundle = base().apply {
            putString("acceptedMime", MIME)
            putString("orientation", ORIENTATION)
            putBoolean("localTestOnly", localTestOnly)
        }

        fun decodeQuery(bundle: Bundle?): ArtworkQuery {
            validate(bundle)
            val safe = bundle!!
            if (!supports(integer(safe, "protocolMajor"), string(safe, "acceptedMime"), string(safe, "orientation"))) {
                throw IllegalArgumentException("unsupported_protocol")
            }
            return ArtworkQuery(
                title = text(string(safe, "title"), MAX_TEXT, required = true),
                artist = text(string(safe, "artist"), MAX_TEXT, required = false),
                album = text(string(safe, "album"), MAX_TEXT, required = false),
                durationMs = number(safe, "durationMs"),
                appleMusicUrl = validateAppleMusicUrl(string(safe, "appleMusicUrl")),
                displayWidthPx = integer(safe, "displayWidthPx"),
                displayHeightPx = integer(safe, "displayHeightPx"),
                maxWidth = integer(safe, "maxWidth"),
                maxHeight = integer(safe, "maxHeight"),
                maxFileBytes = number(safe, "maxFileBytes"),
            )
        }

        fun encodeResult(result: ArtworkResult): Bundle = base().apply {
            putString("status", result.status.name)
            putString("reason", result.reason)
            putLong("retryAfterMs", result.retryAfterMs)
            result.asset?.let { asset ->
                putString("assetId", asset.assetId)
                putString("resourceVersion", asset.version)
                putString("mime", MIME)
                putString("codec", asset.codec)
                putInt("width", asset.width)
                putInt("height", asset.height)
                putLong("videoDurationMs", asset.durationMs)
                putLong("fileBytes", asset.fileBytes)
                putLong("validForMs", asset.validForMs)
            }
            validate(this)
        }

        private fun base(): Bundle = Bundle().apply {
            putInt("protocolMajor", MAJOR)
            putInt("protocolMinor", MINOR)
        }

        fun validate(value: Bundle?) {
            if (value == null) throw IllegalArgumentException("missing_bundle")
            value.classLoader = null
            if (value.size() > 48 || value.hasFileDescriptors()) {
                throw IllegalArgumentException("invalid_bundle")
            }
            for (key in value.keySet()) {
                @Suppress("DEPRECATION")
                val field = value.get(key)
                if (key.length > 64 ||
                    (field !is String && field !is Int && field !is Long && field !is Boolean) ||
                    (field is String && field.length > MAX_URL)
                ) {
                    throw IllegalArgumentException("invalid_field")
                }
            }
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(value)
                if (parcel.dataSize() > MAX_BUNDLE_BYTES) {
                    throw IllegalArgumentException("bundle_too_large")
                }
            } finally {
                parcel.recycle()
            }
            if (integer(value, "protocolMinor") < 0) {
                throw IllegalArgumentException("invalid_minor")
            }
        }

        private fun string(value: Bundle, key: String): String {
            @Suppress("DEPRECATION")
            val field = value.get(key)
            if (field !is String) throw IllegalArgumentException("invalid_string")
            return field
        }

        private fun integer(value: Bundle, key: String): Int {
            @Suppress("DEPRECATION")
            val field = value.get(key)
            if (field !is Int) throw IllegalArgumentException("invalid_integer")
            return field
        }

        private fun number(value: Bundle, key: String): Long {
            @Suppress("DEPRECATION")
            val field = value.get(key)
            if (field !is Long) throw IllegalArgumentException("invalid_long")
            return field
        }
    }
}
