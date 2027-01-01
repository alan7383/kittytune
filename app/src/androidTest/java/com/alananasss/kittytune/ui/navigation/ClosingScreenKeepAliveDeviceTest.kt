package com.alananasss.kittytune.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import org.junit.Rule
import org.junit.Test

/** A leaving screen must stay composed while it slides away, and be disposed afterwards. */
class ClosingScreenKeepAliveDeviceTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var nav: NavHostController

    private fun show() {
        rule.setContent {
            nav = rememberNavController()
            val enter = fadeIn(tween(AYU_BACK_KEEP_ALIVE_MS), initialAlpha = 1f)
            val exit = fadeOut(tween(AYU_BACK_KEEP_ALIVE_MS), targetAlpha = 1f)
            NavHost(
                nav, startDestination = "below",
                enterTransition = { enter }, exitTransition = { exit },
                popEnterTransition = { enter }, popExitTransition = { exit }
            ) {
                clippedComposable("below") { Text("below") }
                clippedComposable("above") { Text("above") }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun theCoveredScreenStaysDuringAnOpen() {
        show()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { nav.navigate("above") }
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText("below").assertExists()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("below").assertDoesNotExist()
    }

    @Test
    fun theDismissedScreenStaysDuringAClose() {
        show()
        rule.runOnUiThread { nav.navigate("above") }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { nav.popBackStack() }
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText("above").assertExists()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("above").assertDoesNotExist()
    }
}
