package com.alananasss.kittytune.data.network

import android.content.Context
import com.alananasss.kittytune.BuildConfig
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.utils.Config
import com.google.gson.GsonBuilder
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {
    private var okHttpClient: OkHttpClient? = null

    // Retrofit resolves every annotation by reflection when an interface implementation is created;
    // doing that per call — including per track resolution — was pure startup cost.
    @Volatile
    private var soundCloudApi: SoundCloudApi? = null

    fun resetClient() {
        okHttpClient = null
        soundCloudApi = null
    }

    fun create(context: Context = com.alananasss.kittytune.KittyTuneApp.instance): SoundCloudApi {
        soundCloudApi?.let { return it }
        synchronized(this) {
            soundCloudApi?.let { return it }
            val gson = GsonBuilder()
                .setStrictness(com.google.gson.Strictness.LENIENT)
                .create()
            val api = Retrofit.Builder()
                .baseUrl(Config.BASE_URL)
                .client(getOkHttpClient(context))
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(SoundCloudApi::class.java)
            soundCloudApi = api
            return api
        }
    }

    fun getOkHttpClient(context: Context = com.alananasss.kittytune.KittyTuneApp.instance): OkHttpClient {
        if (okHttpClient == null) {
            val appContext = context.applicationContext
            val tokenManager = TokenManager(appContext)
            SoundCloudPlaylistRepository.init(appContext.cacheDir)

            val authInterceptor = Interceptor { chain ->
                val originalRequest = chain.request()
                val preferTokenManager = originalRequest.url.host == "graph.soundcloud.com" ||
                    originalRequest.url.host == "api-mobile.soundcloud.com"
                var token = if (preferTokenManager) {
                    tokenManager.getAccessToken() ?: SessionManager.harvestStoredSession(appContext)
                } else {
                    SessionManager.harvestStoredSession(appContext) ?: tokenManager.getAccessToken()
                }

                if (!token.isNullOrEmpty() && !tokenManager.isGuestMode() && tokenManager.shouldRefreshAccessToken()) {
                    token = SessionManager.refreshSessionBlocking(
                        context = appContext,
                        staleToken = token,
                        timeoutMs = 6_000L
                    ) ?: token
                }

                val targetClientId = resolveClientIdForHost(originalRequest.url.host, !token.isNullOrEmpty())

                val newUrl = originalRequest.url.newBuilder()
                    .setQueryParameter("client_id", targetClientId)
                    .build()

                val deviceId = Config.getOrCreateSoundCloudDeviceId(appContext)
                val buildVersion = "2026.12.04-beta"
                val androidRelease = android.os.Build.VERSION.RELEASE ?: "14"
                val deviceModel = android.os.Build.MODEL ?: "Pixel 8"
                val acceptLanguage = com.alananasss.kittytune.utils.LocaleUtils.getAcceptLanguage(appContext)

                val requestBuilder = originalRequest.newBuilder()
                    .url(newUrl)
                    .header("User-Agent", "SoundCloud/$buildVersion (Android $androidRelease; $deviceModel)")
                    .header("Accept", "application/json")
                    .header("Accept-Language", acceptLanguage)
                    .header("App-Version", "384071")
                    .header("UDID", deviceId)

                if (!token.isNullOrEmpty()) {
                    requestBuilder.header("Authorization", "OAuth $token")
                } else {
                    requestBuilder.removeHeader("Authorization")
                }

                chain.proceed(requestBuilder.build())
            }

            val sessionRecoveryInterceptor = Interceptor { chain ->
                val request = chain.request()
                val response = chain.proceed(request)

                if (!isAuthFailure(response.code) || tokenManager.isGuestMode()) {
                    response
                } else {
                    val sentToken = request.header("Authorization")
                        ?.removePrefix("OAuth ")
                        ?.takeIf { it.isNotBlank() }
                    val currentToken = tokenManager.getAccessToken()

                    if (sentToken.isNullOrEmpty() && currentToken.isNullOrEmpty()) {
                        response
                    } else {
                        try {
                            val refreshedToken = SessionManager.refreshSessionBlocking(
                                context = appContext,
                                staleToken = sentToken ?: currentToken,
                                timeoutMs = 12_000L
                            )

                            if (refreshedToken.isNullOrEmpty() || refreshedToken == sentToken) {
                                if (!sentToken.isNullOrEmpty() && canRetryWithoutAuth(request)) {
                                    response.close()
                                    val guestUrl = request.url.newBuilder()
                                        .setQueryParameter("client_id", resolveClientIdForHost(request.url.host, hasToken = false))
                                        .build()
                                    val retryAsGuest = request.newBuilder()
                                        .url(guestUrl)
                                        .removeHeader("Authorization")
                                        .build()
                                    chain.proceed(retryAsGuest)
                                } else {
                                    response
                                }
                            } else {
                                response.close()
                                val retryRequest = request.newBuilder()
                                    .header("Authorization", "OAuth $refreshedToken")
                                    .build()
                                chain.proceed(retryRequest)
                            }
                        } catch (t: Throwable) {
                            response.close()
                            throw t
                        }
                    }
                }
            }

            val loggingLevel = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }

            val builder = OkHttpClient.Builder()
                .addInterceptor(authInterceptor)
                .addInterceptor(sessionRecoveryInterceptor)
                // BODY-level logging serializes every request/response body to logcat on every
                // API call (stream resolution, lyrics, waveforms...) during playback. Keep the
                // wire visible in debug builds only.
                .addInterceptor(HttpLoggingInterceptor().apply { level = loggingLevel })
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)

            okHttpClient = ProxyManager.configureOkHttpClient(builder, appContext).build()
        }
        return okHttpClient!!
    }

    private fun isAuthFailure(code: Int): Boolean = code == 401 || code == 403

    private fun canRetryWithoutAuth(request: Request): Boolean =
        canRetryWithoutAuth(request.method, request.url.host, request.url.encodedPath)

    /**
     * Matches the official SoundCloud APK (`ApiUrlFactory`): `api-mobile.soundcloud.com` always
     * requires `client_id` set to the mobile app's `OFFICIAL_CLIENT_ID` (even in guest mode; web
     * client IDs receive 401 on `api-mobile`).
     */
    internal fun resolveClientIdForHost(host: String, hasToken: Boolean): String =
        if (host.equals("api-mobile.soundcloud.com", ignoreCase = true) || hasToken) {
            Config.OFFICIAL_CLIENT_ID
        } else {
            Config.CLIENT_ID
        }

    internal fun canRetryWithoutAuth(method: String, host: String, encodedPath: String): Boolean {
        if (method != "GET") return false
        if (host.equals("api-mobile.soundcloud.com", ignoreCase = true)) {
            return (encodedPath.startsWith("/playlists/") && encodedPath.endsWith("/info")) ||
                encodedPath == "/resolve" ||
                encodedPath.startsWith("/media/") ||
                (encodedPath.startsWith("/tracks/soundcloud:tracks:") &&
                    !encodedPath.endsWith("/editable") &&
                    !encodedPath.endsWith("/metadata")) ||
                encodedPath == "/search/playlists_without_albums" ||
                encodedPath == "/search/albums" ||
                encodedPath.endsWith("/playlists/posted") ||
                encodedPath.endsWith("/albums/posted")
        }
        return encodedPath != "/me" &&
            !encodedPath.startsWith("/me/") &&
            !encodedPath.startsWith("/you/") &&
            !encodedPath.contains("/track_likes") &&
            !encodedPath.contains("/playlist_likes") &&
            !encodedPath.contains("/track_reposts") &&
            !encodedPath.contains("/conversations")
    }
}
