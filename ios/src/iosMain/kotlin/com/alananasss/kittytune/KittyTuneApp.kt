package com.alananasss.kittytune

import android.app.Application

/** The process-wide object the shared code reaches for when it has no context at hand. */
class KittyTuneApp private constructor() : Application() {
    companion object { val instance: KittyTuneApp by lazy { KittyTuneApp() } }
}
