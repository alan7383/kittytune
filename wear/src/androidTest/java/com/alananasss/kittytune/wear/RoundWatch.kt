package com.alananasss.kittytune.wear

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Locale

internal const val WATCH_TAG = "watch"

/**
 * Shows [content] on a round watch of [sizeDp], whatever device the test runs on: same size, density, shape and
 * language as the watch would report.
 */
@Composable
internal fun RoundWatch(sizeDp: Int, fontScale: Float = 1f, language: String = "en", content: @Composable () -> Unit) {
    val base = LocalConfiguration.current
    val configuration = Configuration(base).apply {
        screenWidthDp = sizeDp
        screenHeightDp = sizeDp
        smallestScreenWidthDp = sizeDp
        densityDpi = 320
        this.fontScale = fontScale
        screenLayout = (base.screenLayout and Configuration.SCREENLAYOUT_ROUND_MASK.inv()) or
            Configuration.SCREENLAYOUT_ROUND_YES
        setLocale(Locale.forLanguageTag(language))
    }
    val context = LocalContext.current.createConfigurationContext(configuration)
    CompositionLocalProvider(
        LocalConfiguration provides configuration,
        LocalDensity provides Density(2f, fontScale),
        androidx.compose.ui.platform.LocalResources provides context.resources,
    ) {
        Box(Modifier.requiredSize(sizeDp.dp).testTag(WATCH_TAG).clip(CircleShape).background(Color.Black)) { content() }
    }
}

/** Saves the watch face to the app's files, when the run asks for pictures with `-e wearScreenshots true`. */
internal fun ComposeContentTestRule.saveWatch(name: String) {
    if (InstrumentationRegistry.getArguments().getString("wearScreenshots") != "true") return
    val directory = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
    File(directory, "$name.png").outputStream().use {
        onNodeWithTag(WATCH_TAG).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}
