package com.alananasss.kittytune.data.translation

import android.content.Context
import android.util.AtomicFile
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.network.ProxyManager
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import java.io.File

/** What the translation layer needs from the app around it. The only file of this package that differs on desktop. */
internal object TranslationPlatform {

    private val context: Context get() = KittyTuneApp.instance

    /** With the player's settings, so the choice of service comes back with a backup. */
    private val prefs by lazy { context.getSharedPreferences("player_state", Context.MODE_PRIVATE) }

    /**
     * Not in the preferences: those go into the app's backups and into Android's own, and an API key can cost its owner
     * money. This folder is the one Android never backs up.
     */
    private val secretsFile by lazy { AtomicFile(File(context.noBackupFilesDir, "translation_keys.json")) }
    private val secrets: JsonObject by lazy {
        runCatching { JsonParser.parseString(secretsFile.readFully().toString(Charsets.UTF_8)).asJsonObject }.getOrDefault(JsonObject())
    }

    val cacheDir: File get() = File(context.cacheDir, "translations")

    /** Whether an address without TLS can be reached. Android refuses it to this app. */
    const val ALLOWS_HTTP = false

    /** The app's own client, so its proxy settings apply here too. */
    fun httpClient(): OkHttpClient = ProxyManager.getOkHttpClient()

    fun read(key: String): String? = prefs.getString(key, null)
    fun write(key: String, value: String?) = prefs.edit().putString(key, value).apply()

    @Synchronized
    fun readSecret(key: String): String? = secrets.get(key)?.asString

    @Synchronized
    fun writeSecret(key: String, value: String?) {
        if (value == null) secrets.remove(key) else secrets.addProperty(key, value)
        val stream = secretsFile.startWrite()
        try {
            stream.write(secrets.toString().toByteArray())
            secretsFile.finishWrite(stream)
        } catch (error: java.io.IOException) {
            secretsFile.failWrite(stream)
        }
    }
}
