package com.alananasss.kittytune.ui.upload

import android.content.Context

/** iOS has no service to keep an upload going once the app is left. */
object UploadService { fun start(context: Context) = Unit }
