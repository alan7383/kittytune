package com.alananasss.kittytune.ui.theme

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicThemeTransitionTest {

    private fun uiFile(relativePath: String): File {
        val candidates = listOf(
            File("src/main/java/com/alananasss/kittytune/$relativePath"),
            File("app/src/main/java/com/alananasss/kittytune/$relativePath"),
        )
        return candidates.first { it.isFile }
    }

    private fun nonImportAnimateColorCalls(source: String): List<String> =
        source.lineSequence()
            .filter { line ->
                val trimmed = line.trimStart()
                !trimmed.startsWith("import ") &&
                    !trimmed.startsWith("//") &&
                    !trimmed.startsWith("*") &&
                    trimmed.contains("animateColorAsState(")
            }
            .toList()

    @Test
    fun chromeControlsUseAnimatePaletteColorInsteadOfDoubleAnimation() {
        val controlFiles = listOf(
            "ui/common/ExpressiveConnectedButtonGroup.kt",
            "ui/navigation/KittyNavigationRail.kt",
            "ui/navigation/KittyUnifiedBottomBar.kt",
            "ui/home/HomeScreen.kt",
            "ui/home/SongChart.kt",
            "ui/track/TrackDetailScreen.kt",
            "ui/player/AudioFxExplorer.kt",
            "ui/player/AudioFxExportSheet.kt",
            "ui/player/AudioFxPresetControls.kt",
            "ui/player/ExpandedQueueScreen.kt",
            "ui/player/lyrics/LyricsScreen.kt",
            "ui/player/lyrics/LyricsSearchPanel.kt",
            "ui/player/pixel/BottomToggleRow.kt",
            "ui/profile/AppearanceSettingsScreen.kt",
            "ui/profile/BlockedContentSettingsScreen.kt",
            "ui/profile/ProfileScreen.kt",
            "ui/profile/ProxySettingsScreen.kt",
            "ui/profile/QrScanSheet.kt",
            "ui/login/WelcomeScreen.kt",
            "ui/upload/TrackArtworkCropDialog.kt",
            "ui/recognition/RecognitionScreen.kt",
            "ui/together/TogetherExpressiveComponents.kt",
            "ui/together/TogetherScreens.kt",
        )

        for (filePath in controlFiles) {
            val content = uiFile(filePath).readText()
            val nestedCalls = nonImportAnimateColorCalls(content)
            assertTrue(
                "$filePath still calls animateColorAsState($nestedCalls) which double-animates theme transitions",
                nestedCalls.isEmpty(),
            )
        }

        assertTrue(uiFile("ui/navigation/KittyNavigationRail.kt").readText().contains("animatePaletteColor"))
        assertTrue(uiFile("ui/navigation/KittyUnifiedBottomBar.kt").readText().contains("animatePaletteColor"))
        assertTrue(uiFile("ui/player/pixel/PixelPlayerScreen.kt").readText().contains("animatePaletteColor"))
        assertTrue(uiFile("ui/player/PlayerScreen.kt").readText().contains("animatePaletteColor"))
    }

    @Test
    fun themeAndCoverSeedSupportImmediateEasedTransitions() {
        val themeSource = uiFile("ui/theme/Theme.kt").readText()
        assertFalse(
            "Dynamic system scheme branch must flow through easedInto instead of snapping",
            Regex("return\\s+platformScheme\\b(?!\\.)").containsMatchIn(themeSource),
        )
        assertTrue(themeSource.contains("target.easedInto("))
        assertTrue(themeSource.contains("fun animatePaletteColor("))
        assertNull(CoverSeed.cachedColors("https://example.invalid/uncached.jpg"))
    }
}
