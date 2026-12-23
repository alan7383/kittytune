package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.together.TogetherReaction
import com.alananasss.kittytune.ui.common.EmojiImage
import com.alananasss.kittytune.ui.common.EmojiText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The pop-ups of a comment with made-up data: pressing them for real would act on somebody's account. */
@RunWith(AndroidJUnit4::class)
class CommentPopupsDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun shoot(name: String) {
        compose.waitForIdle()
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png")
        file.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun deletingAsksFirst() {
        var deleted = 0
        var closed = 0
        compose.setContent { MaterialTheme { DeleteCommentDialog(onConfirm = { deleted++ }, onClose = { closed++ }) } }
        shoot("comment-delete")
        compose.onNodeWithText(instrumentation.targetContext.getString(R.string.btn_cancel)).performClick()
        assertEquals(0 to 1, deleted to closed)
        compose.onNodeWithText(instrumentation.targetContext.getString(R.string.btn_delete)).performClick()
        assertEquals(1 to 2, deleted to closed)
    }

    @Test fun everyReactionHasItsPicture() {
        compose.setContent {
            MaterialTheme {
                Column {
                    (TogetherReaction.entries.map { it.emoji } + listOf("👏", "🥹")).chunked(5).forEach { row ->
                        Row { row.forEach { EmojiImage(it, 48.dp) } }
                    }
                    EmojiText("Aucune réaction 🥹 pour ce titre", "🥹", MaterialTheme.typography.bodyLarge, MaterialTheme.colorScheme.primary)
                }
            }
        }
        shoot("reactions")
    }
}
