package com.alananasss.kittytune.data.messages

import android.content.Context
import androidx.core.content.edit
import com.alananasss.kittytune.KittyTuneApp

/**
 * What was being written in a conversation, found again on coming back to it. One text per person and per account;
 * it goes once sent, and with the account when signing out.
 */
object MessageDrafts {
    private val prefs by lazy { KittyTuneApp.instance.getSharedPreferences("message_drafts", Context.MODE_PRIVATE) }

    private fun key(accountId: Long, with: String) = "$accountId:$with"

    fun read(accountId: Long, with: String): String = prefs.getString(key(accountId, with), null).orEmpty()

    fun keep(accountId: Long, with: String, text: String) {
        if (text == read(accountId, with)) return
        prefs.edit { if (text.isBlank()) remove(key(accountId, with)) else putString(key(accountId, with), text) }
    }

    fun clear() = prefs.edit { clear() }
}
