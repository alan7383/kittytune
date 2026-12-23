package com.alananasss.kittytune.data.network

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.google.gson.JsonParser
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * The `datadome` cookie SoundCloud's mobile API demands on writes (comments, playlists, ...).
 *
 * This is the HTTP half of the official app's DataDome SDK 3.0.14 (SoundCloud
 * 2026.12.04-beta): after an ordinary response, `DataDomeSDK.Builder.k()` posts the app's legacy
 * device signals to `api-sdk.datadome.co/sdk/` and stores the `datadome=...` cookie from the
 * JSON reply. That flow needs no WebView, and a fresh install uses it to get its first cookie;
 * the interactive challenge is only DataDome's fallback when this call is refused.
 *
 * KittyTune mirrors that call: same endpoint, public client key, form fields and signal names
 * ([legacySignalsFrom]). Everything is plain OkHttp, so it works on desktop and Android alike.
 */
object DataDomeCookie {
    internal const val SDK_URL = "https://api-sdk.datadome.co/sdk/"
    internal const val CLIENT_KEY = "7FC6D561817844F25B65CDD97F28A1"
    internal const val SDK_VERSION = "3.0.14"
    internal const val INTEGRATION = "android-java-okhttp"

    private const val FALLBACK_MAX_AGE_SECONDS = 365L * 24 * 3600
    private const val REFRESH_MARGIN_MS = 24L * 3600 * 1000
    private const val SDK_TIMEOUT_SECONDS = 10L

    /** The cookie from one SDK reply plus the lifetime its attributes ask for. */
    data class IssuedCookie(val value: String, val maxAgeSeconds: Long)

    /** The device fields of DataDome's LegacySignalProvider, detached from Android for tests. */
    internal data class DeviceSignals(
        val osRelease: String,
        val osName: String,
        val osVersion: Int,
        val screenWidth: Int,
        val screenHeight: Int,
        val density: String,
        val model: String,
        val product: String,
        val manufacturer: String,
        val device: String,
        val hardware: String,
        val fingerprint: String,
        val tags: String,
        val androidId: String,
    )

    @Volatile
    private var appContext: Context? = null

    private val lock = Any()

    @Volatile
    private var sdkClient: OkHttpClient? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            SoundCloudCookieStore.init(context)
        }
    }

    private fun context(): Context = appContext
        ?: com.alananasss.kittytune.KittyTuneApp.instance.applicationContext.also { init(it) }

    internal fun parseIssuedCookie(raw: String?): IssuedCookie? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val parts = text.split(';')
        val first = parts.first().trim()
        val value = if (first.startsWith("datadome=", ignoreCase = true)) {
            first.substringAfter('=').trim()
        } else {
            first
        }
        if (value.isEmpty()) return null
        val maxAge = parts.drop(1).firstNotNullOfOrNull { part ->
            val key = part.substringBefore('=', "").trim()
            if (!key.equals("Max-Age", ignoreCase = true)) null
            else part.substringAfter('=', "").trim().toLongOrNull()
        }?.coerceAtLeast(0L) ?: FALLBACK_MAX_AGE_SECONDS
        return IssuedCookie(value, maxAge)
    }

    internal fun parseSdkResponse(body: String): IssuedCookie? = runCatching {
        val root = JsonParser.parseString(body).asJsonObject
        val raw = root.get("cookie")?.takeIf { !it.isJsonNull }?.asString
        parseIssuedCookie(raw)
    }.getOrNull()

    /** The legacy signals exactly as the SDK's LegacySignalProvider sends them. */
    internal fun legacySignalsFrom(signals: DeviceSignals): LinkedHashMap<String, String> = linkedMapOf(
        "ddv" to SDK_VERSION,
        "ddvc" to RetrofitClient.SOUNDCLOUD_APP_VERSION,
        "os" to "Android",
        "osr" to signals.osRelease,
        "osn" to signals.osName,
        "osv" to signals.osVersion.toString(),
        "screen_x" to signals.screenWidth.toString(),
        "screen_y" to signals.screenHeight.toString(),
        "screen_d" to signals.density,
        "camera" to "{\"auth\":\"false\", \"info\":\"{}\"}",
        "mdl" to signals.model,
        "prd" to signals.product,
        "mnf" to signals.manufacturer,
        "dev" to signals.device,
        "hrd" to signals.hardware,
        "fgp" to signals.fingerprint,
        "tgs" to signals.tags,
        "d_ifv" to signals.androidId,
    )

    @Suppress("DEPRECATION")
    private fun readDeviceSignals(context: Context): DeviceSignals {
        val metrics = context.resources.displayMetrics
        val osName = runCatching {
            Build.VERSION_CODES::class.java.fields.getOrNull(Build.VERSION.SDK_INT)?.name
        }.getOrNull() ?: Build.VERSION.RELEASE.orEmpty()
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return DeviceSignals(
            osRelease = Build.VERSION.RELEASE ?: "14",
            osName = osName,
            osVersion = Build.VERSION.SDK_INT,
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
            density = metrics.density.toString(),
            model = Build.MODEL ?: "Pixel 8",
            product = Build.PRODUCT ?: "",
            manufacturer = Build.MANUFACTURER ?: "",
            device = Build.DEVICE ?: "",
            hardware = Build.HARDWARE ?: "",
            fingerprint = Build.FINGERPRINT ?: "",
            tags = Build.TAGS ?: "",
            androidId = androidId,
        )
    }

    internal fun soundCloudUserAgent(): String {
        val release = Build.VERSION.RELEASE ?: "14"
        val model = Build.MODEL ?: "Pixel 8"
        return "SoundCloud/${RetrofitClient.SOUNDCLOUD_APP_VERSION} (Android $release; $model)"
    }

    internal fun formFields(
        host: String,
        cookieValue: String?,
        signals: Map<String, String>,
        userAgent: String = soundCloudUserAgent(),
    ): LinkedHashMap<String, String> {
        val fields = linkedMapOf(
            "cid" to cookieValue.orEmpty(),
            "ddk" to CLIENT_KEY,
            "request" to host.lowercase(Locale.US),
            "ua" to userAgent,
            "events" to "[]",
            "inte" to INTEGRATION,
        )
        fields.putAll(signals)
        return fields
    }

    /**
     * True for a DataDome refusal, not for SoundCloud's own 403 answers (a closed comment
     * section, a restricted account, ...). Only DataDome sets `X-DD-B` / `X-DataDome-Cid` or
     * sends a captcha-delivery.com link; that distinction is what keeps a blocked write from
     * being reported as "verify your e-mail address".
     */
    internal fun isChallenge(code: Int, xDdB: String?, xDatadomeCid: String?, body: String): Boolean {
        // The official SDK treats any response carrying X-DD-B / X-SF-CC-X-dd-b as a challenge,
        // whatever its status; only a plain body has to be an actual 403 captcha answer.
        if (!xDdB.isNullOrBlank() || !xDatadomeCid.isNullOrBlank()) return true
        return code == 403 && body.contains("captcha-delivery.com")
    }

    private fun client(): OkHttpClient = sdkClient ?: synchronized(this) {
        sdkClient ?: ProxyManager.configureOkHttpClient(
            OkHttpClient.Builder()
                .connectTimeout(SDK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(SDK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(SDK_TIMEOUT_SECONDS, TimeUnit.SECONDS),
            context()
        ).build().also { sdkClient = it }
    }

    /** Calls the SDK endpoint once. Returns the freshly issued cookie, or null on any failure. */
    internal fun requestCookie(host: String, cookieValue: String?): IssuedCookie? {
        val context = context()
        val builder = FormBody.Builder()
        formFields(
            host = host,
            cookieValue = cookieValue,
            signals = legacySignalsFrom(readDeviceSignals(context)),
            userAgent = soundCloudUserAgent(),
        ).forEach { (name, value) -> builder.add(name, value) }
        val request = Request.Builder().url(SDK_URL).post(builder.build()).build()
        return runCatching {
            client().newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string()
                parseSdkResponse(body)
            }
        }.getOrNull()
    }

    /**
     * Makes sure [host] has a usable `datadome` cookie, asking DataDome's SDK endpoint when it has
     * none, its lifetime is nearly over, or [force] is set after a refused write.
     *
     * @param staleValue the cookie that was just refused (or the challenge cookie DataDome sent
     * with that refusal). If another request already replaced it, the retry should use the newer
     * cookie rather than asking for yet another one.
     */
    fun ensureCookie(host: String, force: Boolean = false, staleValue: String? = null): Boolean {
        init(context())
        val normalizedHost = host.lowercase(Locale.US)
        val now = System.currentTimeMillis()
        val existing = SoundCloudCookieStore.dataDomeCookie(normalizedHost)
        if (!force && existing != null && existing.expiresAt - now > REFRESH_MARGIN_MS) return true

        synchronized(lock) {
            val current = SoundCloudCookieStore.dataDomeCookie(normalizedHost)
            val at = System.currentTimeMillis()
            if (!force && current != null && current.expiresAt - at > REFRESH_MARGIN_MS) return true
            if (force && current != null && staleValue != null && current.value != staleValue) return true

            val issued = requestCookie(normalizedHost, current?.value ?: staleValue) ?: return current != null
            SoundCloudCookieStore.putDataDome(normalizedHost, issued.value, at + issued.maxAgeSeconds * 1000L)
            return true
        }
    }
}
