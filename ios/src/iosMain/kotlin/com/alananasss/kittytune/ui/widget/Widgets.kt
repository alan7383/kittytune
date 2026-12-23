package com.alananasss.kittytune.ui.widget

import android.content.Context

/** Home screen widgets need an extension signed with the app, which sideloading tools drop: the pet lives in the app. */
object PetWidget {
    fun observeConnectIfPresent(context: Context) = Unit
    fun onPlaybackChanged(context: Context) = Unit
    fun refresh(context: Context, force: Boolean = true, reroll: Boolean = true) = Unit
}
object MusicWidget { fun update(context: Context) = Unit }
class PetWidgetReceiver
