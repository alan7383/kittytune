package com.alananasss.kittytune.ui.profile.integrations

import android.content.Context

/** Google hands native tokens to its own Android service only. The screen then signs in through the web page. */
object QobuzGoogleSignIn {
    const val DEFAULT_SERVER_CLIENT_ID = "1054464321085-nheojooso91dk1v8qkpjkcca61doe7s9.apps.googleusercontent.com"
    fun serverClientId(configured: String): String = configured.trim().ifBlank { DEFAULT_SERVER_CLIENT_ID }
    fun isReauthFailure(message: String?): Boolean = message != null
    fun signIn(context: Context, clientId: String, onToken: (String) -> Unit, onError: (String) -> Unit) = onError("reauth failed")
}
