package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.State
import androidx.core.view.WindowInsetsControllerCompat.Companion.overDark
import androidx.compose.runtime.mutableStateOf
import com.alananasss.kittytune.KittyTuneApp
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val covered = mutableStateOf(false)
private var watching = false

/** Whether the open player hides all that is under it: it has finished sliding in and nobody is pulling it down. */
internal fun coversEverything(): State<Boolean> {
    if (!watching) {
        watching = true
        CoroutineScope(Dispatchers.Main).launch {
            val player = KittyTuneApp.instance.playerViewModel
            snapshotFlow { Triple(player.isPlayerExpanded, (PlayerCover.pulled?.value ?: 0f) == 0f, player.fullPlayerBgStyle in DARK) }.collectLatest { (open, still, dark) ->
                if (!open || !still) { covered.value = false; overDark = false; return@collectLatest }
                // The player's own pictures are dark even in the light theme, and the clock over them must be seen:
                // once the player is under it, and no longer when the page shows there again.
                if (!covered.value) delay(ARRIVES_MS)
                overDark = dark
                if (!covered.value) delay(SLIDE_MS - ARRIVES_MS)
                covered.value = true
            }
        }
    }
    return covered
}

private val DARK = setOf(com.alananasss.kittytune.data.local.FullPlayerBgStyle.BLUR, com.alananasss.kittytune.data.local.FullPlayerBgStyle.APPLE_MUSIC, com.alananasss.kittytune.data.local.FullPlayerBgStyle.PURE_BLACK)

/** The player's entrance takes 400 ms. */
private const val SLIDE_MS = 600L

/** By then it has all but reached the top. */
private const val ARRIVES_MS = 300L
