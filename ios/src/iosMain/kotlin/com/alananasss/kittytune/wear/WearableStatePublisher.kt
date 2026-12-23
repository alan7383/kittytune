package com.alananasss.kittytune.wear

import android.content.Context

/** The watch app is for Wear OS, which does not talk to iPhones this way. */
object WearableStatePublisher { fun publishCurrentState(context: Context, immediate: Boolean = true) = Unit; fun publishStoppedState(context: Context) = Unit }
