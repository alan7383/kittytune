package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
        Thread.sleep(700) // The window of a dialog fades in on its own clock.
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

    @Test fun repostEmojiAndWhoLeftThem() {
        val fire = REACTION_EMOJIS[0]
        val now = RepostEmoji(mapOf(fire to 2, "\uD83D\uDC38" to 1), setOf(fire))
        val tapped = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val people = listOf(TrackReaction(5, "alan", null, 0, emoji = fire), TrackReaction(6, "someone", null, 0, emoji = "\uD83D\uDC38"))
        compose.setContent {
            MaterialTheme {
                Column {
                    RepostEmojiRow(now, onEmoji = { tapped += it }, onPeople = {})
                    RepostPeople(now, null, {}, people, 5L, onRemove = { removed += it }, onProfile = {})
                }
            }
        }
        shoot("reposts")
        val res = instrumentation.targetContext
        compose.onNodeWithContentDescription(res.getString(R.string.repost_react_with, REACTION_EMOJIS[1])).performClick()
        // The first is the emoji itself, whose tap takes it back; the second is in the list.
        val mine = compose.onAllNodesWithContentDescription(res.getString(R.string.player_delete_my_reaction))
        mine.onFirst().performClick()
        compose.onNodeWithText("someone").assertIsDisplayed()
        assertEquals(REACTION_EMOJIS[1], tapped.first())
        assertEquals(1, tapped.size - 1 + removed.size)
    }

    @Test fun onlyAnAmountTheArtistTakesCanBePaid() {
        val paid = mutableListOf<Int>()
        var emojiOnly = 0
        val offer = SupportOffer("EUR", listOf(500, 1000, 2500, 5000, 10000), 100, 10000)
        compose.setContent {
            MaterialTheme { SupportArtistDialog("Mitski", offer, opening = false, onPay = { paid += it }, onClose = {}, onEmojiOnly = { emojiOnly++ }) }
        }
        shoot("support")
        val res = instrumentation.targetContext
        val pay = compose.onNodeWithText(res.getString(R.string.support_pay))
        pay.performClick()
        compose.onNodeWithText(offer.written(2500)).performClick()
        pay.performClick()
        val other = compose.onNodeWithText(res.getString(R.string.support_other_amount))
        other.performTextInput("0,50")
        pay.assertIsNotEnabled()
        compose.onNodeWithText("0,50").performTextReplacement("7,30")
        pay.performClick()
        assertEquals(listOf(500, 2500, 730), paid)
        compose.onNodeWithText(res.getString(R.string.support_emoji_only)).performClick()
        assertEquals(1, emojiOnly)
    }
}
