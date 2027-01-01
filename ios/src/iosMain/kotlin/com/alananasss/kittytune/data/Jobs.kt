package com.alananasss.kittytune.data

import android.content.Context

/** Android wakes the app up for these; on iOS they run while it is open or playing. */
object AutoDownloadJob { fun arrange(context: Context, on: Boolean, unfinished: Boolean) = Unit }
