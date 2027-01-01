package com.alananasss.kittytune.ui.profile

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.data.local.AppThemeMode
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.customize.ThemeColorsScreen
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The nine Material 3 styles on the real page, each a disc of the colours it makes. */
@RunWith(AndroidJUnit4::class)
class ThemeStylesDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val prefs = PlayerPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
    private val before = prefs.getTrackDynamicTheme() to prefs.getDynamicTheme()

    @After fun restore() {
        prefs.setTrackDynamicTheme(before.first)
        prefs.setDynamicTheme(before.second)
    }

    @Test fun everyStyleIsShown() {
        // The styles are hidden while the system's own colours are in use, which is the default.
        prefs.setTrackDynamicTheme(false)
        prefs.setDynamicTheme(false)
        compose.setContent {
            SoundTuneTheme(AppThemeMode.DARK, dynamicColor = false, keyColor = 0xFFFFB300.toInt(), colorStyle = "TonalSpot") {
                Surface(Modifier.fillMaxSize()) { ThemeColorsScreen(onBackClick = {}) }
            }
        }
        listOf("Tonal Spot", "Neutral", "Vibrant", "Expressive", "Rainbow", "Fruit Salad", "Monochrome", "Fidelity", "Content").forEach {
            compose.onNodeWithContentDescription(it).performScrollTo().assertExists()
        }
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        File(instrumentation.targetContext.getExternalFilesDir(null), "theme-styles.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
