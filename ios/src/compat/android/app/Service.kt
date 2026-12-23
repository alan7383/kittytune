package android.app

import android.content.Context
import android.content.Intent

/** The app stays alive as long as it plays, so a service is only an object with a start. */
abstract class Service : Context() {
    open fun onCreate() = Unit
    open fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = 0
    open fun onDestroy() = Unit
}
