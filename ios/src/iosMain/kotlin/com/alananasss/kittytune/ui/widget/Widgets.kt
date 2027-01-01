package com.alananasss.kittytune.ui.widget

import android.content.Context

/** Home screen widgets need an extension signed with the app, which sideloading tools drop: the pet lives in the app. */
object PetWidget {
    fun observeConnectIfPresent(context: Context) = Unit
    fun onPlaybackChanged(context: Context) = Unit
    fun refresh(context: Context, force: Boolean = true, reroll: Boolean = true) = Unit
}
object MusicWidget {
    fun update(context: Context, force: Boolean = false) = Unit
    fun ensureArtwork(context: Context, track: com.alananasss.kittytune.domain.Track) = Unit
}
object LikesWidget {
    fun refresh(context: Context) = Unit
    fun onLikesChanged(context: Context) = Unit
}
object CommunityWidget { fun refresh(context: Context, force: Boolean = true) = Unit }
object CommunityWidgetRepo { fun clear(context: Context) = Unit }
class WidgetConfigActivity : android.app.Activity()
class PetWidgetReceiver
