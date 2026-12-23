package com.alananasss.kittytune.utils

import android.content.Context

object AppUtils {
    val gson = com.google.gson.Gson()
    fun getAppVersion(context: Context): String = com.alananasss.kittytune.BuildConfig.VERSION_NAME
}
