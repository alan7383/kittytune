package com.alananasss.kittytune.ui.player

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.ui.player.lyrics.InstrumentalGapIndicator
import com.alananasss.kittytune.ui.player.lyrics.InstrumentalIndicatorStyleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstrumentalNoteRenderTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun fillFollowsThePlayheadInsideTheNote() {
        val position = mutableLongStateOf(0L)
        compose.runOnUiThread {
            compose.activity.setContent {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(width = 160.dp, height = 80.dp).testTag("interlude"),
                        contentAlignment = Alignment.Center,
                    ) {
                        InstrumentalGapIndicator(
                            kind = InstrumentalIndicatorStyleKind.NOTE,
                            startMs = 1_000L,
                            endMs = 11_000L,
                            positionProvider = { position.longValue },
                            accentColor = Color.White,
                            contentColor = Color.Gray,
                        )
                    }
                }
            }
        }

        fun brightPixelsAt(positionMs: Long): Int {
            compose.runOnIdle { position.longValue = positionMs }
            val pixels = compose.onNodeWithTag("interlude").captureToImage().toPixelMap()
            var brightPixels = 0
            for (y in 0 until pixels.height) {
                for (x in 0 until pixels.width) {
                    if (pixels[x, y].red > 0.94f) {
                        assertTrue(x in pixels.width * 3 / 8 until pixels.width * 5 / 8)
                        brightPixels++
                    }
                }
            }
            return brightPixels
        }

        assertEquals(0, brightPixelsAt(0L))
        val halfway = brightPixelsAt(5_500L)
        // Before GapEnvelope's 450ms fade-out (9_550L) and 1000ms vocal lead (gone at 10_000L)
        val full = brightPixelsAt(9_400L)
        assertTrue(halfway in 1 until full)
        assertEquals(0, brightPixelsAt(10_100L))
        assertEquals(halfway, brightPixelsAt(5_500L))
    }
}
