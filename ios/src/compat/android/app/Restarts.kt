package android.app

import androidx.compose.runtime.mutableIntStateOf

/** How often the app asked to be opened again (a new language): every screen is then built anew. */
object Restarts { val count = mutableIntStateOf(0) }
