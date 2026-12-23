package com.alananasss.kittytune.data.network

import android.content.Context
import android.content.SharedPreferences
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.Locale

/**
 * Persistent OkHttp cookie jar for SoundCloud's hosts, the Android counterpart of the desktop
 * `CookieStore`. The API is authenticated with the OAuth header, but writes additionally need the
 * `datadome` cookie: without it SoundCloud answers 403 (a DataDome challenge). Responses that set
 * the cookie (DataDome's SDK reply is saved through [putDataDome]) therefore have to survive to
 * the next request, and across app restarts.
 *
 * Like the desktop jar, a `datadome` cookie is scoped to the host that was given it; the cookie
 * DataDome's SDK endpoint issues is stored for the host it was requested for.
 *
 * Before this jar existed Android sent no cookies at all, so every comment was refused by
 * DataDome and the 403 was then mistaken for an unverified e-mail address.
 */
object SoundCloudCookieStore : CookieJar {

    private const val PREFS_NAME = "soundcloud_cookies"
    private const val KEY_VALUE_PREFIX = "datadome_value_"
    private const val KEY_EXPIRES_PREFIX = "datadome_expires_"
    private const val DATADOME = "datadome"

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    private fun preferences(): SharedPreferences {
        prefs?.let { return it }
        init(com.alananasss.kittytune.KittyTuneApp.instance)
        return prefs
            ?: throw IllegalStateException("SoundCloudCookieStore.init() was not called")
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val host = url.host.lowercase(Locale.US)
        cookies.forEach { cookie ->
            if (!cookie.name.equals(DATADOME, ignoreCase = true)) return@forEach
            if (!cookie.domain.trimStart('.').endsWith("soundcloud.com", ignoreCase = true)) return@forEach
            if (cookie.value.isBlank()) return@forEach
            val at = System.currentTimeMillis()
            val expires = if (cookie.expiresAt > at) cookie.expiresAt else at + 365L * 24 * 3600 * 1000
            preferences().edit()
                .putString(KEY_VALUE_PREFIX + host, cookie.value)
                .putLong(KEY_EXPIRES_PREFIX + host, expires)
                .apply()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val cookie = dataDomeCookie(url.host) ?: return emptyList()
        return listOf(cookie)
    }

    /** The unexpired `datadome` cookie saved for [host], as an OkHttp cookie. */
    fun dataDomeCookie(host: String): Cookie? {
        val normalizedHost = host.lowercase(Locale.US)
        val p = prefs ?: return null
        val value = p.getString(KEY_VALUE_PREFIX + normalizedHost, null) ?: return null
        val expiresAt = p.getLong(KEY_EXPIRES_PREFIX + normalizedHost, 0L)
        if (value.isBlank() || expiresAt <= System.currentTimeMillis()) return null
        return Cookie.Builder()
            .name(DATADOME)
            .value(value)
            .domain("soundcloud.com")
            .path("/")
            .expiresAt(expiresAt)
            .secure()
            .build()
    }

    /** Stores a cookie issued for [host] by DataDome's SDK endpoint. */
    fun putDataDome(host: String, value: String, expiresAt: Long) {
        val normalizedHost = host.lowercase(Locale.US)
        preferences().edit()
            .putString(KEY_VALUE_PREFIX + normalizedHost, value)
            .putLong(KEY_EXPIRES_PREFIX + normalizedHost, expiresAt)
            .apply()
    }
}
