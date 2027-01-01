package com.alananasss.kittytune.ui.messages

import com.alananasss.kittytune.data.messages.Conversation
import com.alananasss.kittytune.data.messages.MessageUser
import com.alananasss.kittytune.data.messages.SendResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesFollowupTest {
    @Test
    fun mixedSendDoesNotSuppressRefusalsOrOrdinaryFailures() {
        val outcome = summarizeRecipientOutcomes(
            listOf("Alex" to SendResult.Sent("urn:1"), "Blair" to SendResult.NotAllowed, "Casey" to SendResult.Failed)
        )
        assertEquals(listOf("Alex"), outcome.sent)
        assertEquals(listOf("Blair"), outcome.refused)
        assertEquals(listOf("Casey"), outcome.failed)
    }

    @Test
    fun existingContactMatchesPermalinkEvenIfDisplayNameDiffers() {
        val contact = MessageUser(17, "The Display Name", null, "exact-profile", false, 0)
        assertTrue(matchesRecipient(contact, "EXACT-profile"))
        assertTrue(matchesRecipient(contact, "Display"))
        assertFalse(matchesRecipient(contact, "someone else"))
    }

    @Test
    fun inboxQuietRefreshKeepsOlderConversationsAndUpdatesFreshRows() {
        val old = Conversation("1:2", null, null, false)
        val two = Conversation("1:3", null, null, true)
        val older = Conversation("1:4", null, null, false)
        val changed = old.copy(read = true)
        assertEquals(listOf(changed, two, older), mergeInboxRefresh(listOf(changed, two), listOf(old, two, older)))
    }
}
