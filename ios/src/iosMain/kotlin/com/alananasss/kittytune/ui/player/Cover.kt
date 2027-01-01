package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.State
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
        // The player's own pictures are dark even in the light theme, and the clock over them must be seen.
        CoroutineScope(Dispatchers.Main).launch {
            snapshotFlow { KittyTuneApp.instance.playerViewModel.let { it.isPlayerExpanded && it.fullPlayerBgStyle in DARK } }.collect { androidx.core.view.WindowInsetsControllerCompat.overDark = it }
        }
        CoroutineScope(Dispatchers.Main).launch {
            snapshotFlow { KittyTuneApp.instance.playerViewModel.isPlayerExpanded to ((PlayerCover.pulled?.value ?: 0f) == 0f) }.collectLatest { (open, still) ->
                if (!open || !still) { covered.value = false; return@collectLatest }
                delay(SLIDE_MS)
                covered.value = true
            }
        }
    }
    return covered
}

private val DARK = setOf(com.alananasss.kittytune.data.local.FullPlayerBgStyle.BLUR, com.alananasss.kittytune.data.local.FullPlayerBgStyle.APPLE_MUSIC, com.alananasss.kittytune.data.local.FullPlayerBgStyle.PURE_BLACK)

/** The player's entrance takes 400 ms. */
private const val SLIDE_MS = 600L
