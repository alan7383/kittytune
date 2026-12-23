package com.alananasss.kittytune.data.messages

import com.alananasss.kittytune.ui.messages.visibleInboxConversations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class MessagesDeduplicationTest {

    @Test
    fun mapConversationsPageDeduplicatesRepeatedConversationIdAndKeepsFreshestUnreadState() {
        val me = 416152074L
        val other = ApiMessageUser(urn = "soundcloud:users:193", username = "LegacyUser", permalink = "legacy")
        val olderMsg = ApiMessage(
            urn = "soundcloud:messages:1",
            content = "Old message",
            conversationId = "416152074:193",
            sender = other,
            sentAt = "2026-12-01T10:00:00Z",
        )
        val newerMsg = ApiMessage(
            urn = "soundcloud:messages:2",
            content = "Newest message",
            conversationId = "416152074:193",
            sender = other,
            sentAt = "2026-12-20T15:30:00Z",
        )
        val otherConv = ApiConversation(
            id = "416152074:999",
            lastMessage = ApiMessage(urn = "soundcloud:messages:3", content = "Hi", sentAt = "2026-12-19T12:00:00Z"),
            read = true,
            between = listOf(ApiMessageUser(urn = "soundcloud:users:999", username = "Friend")),
        )

        val apiPage = ApiConversationPage(
            collection = listOf(
                ApiConversation(id = "416152074:193", lastMessage = olderMsg, read = false, between = listOf(other)),
                otherConv,
                ApiConversation(id = "416152074:193", lastMessage = newerMsg, read = true, between = listOf(other)),
                ApiConversation(id = "   ", lastMessage = newerMsg, read = true, between = listOf(other)),
            ),
            links = ApiLinks(next = ApiHref("https://api-mobile.soundcloud.com/conversations?cursor=2")),
        )

        val mapped = MessagesRepository.mapConversationsPage(apiPage, myId = me)
        assertEquals(2, mapped.items.size)
        assertEquals(listOf("416152074:193", "416152074:999"), mapped.items.map { it.id })
        assertEquals("Newest message", mapped.items[0].lastMessage?.text)
        assertFalse("Unread state on duplicate row must be preserved", mapped.items[0].read)
    }

    @Test
    fun mapMessagesPageDeduplicatesRepeatedMessageUrns() {
        val page = ApiMessagePage(
            collection = listOf(
                ApiMessage(urn = "soundcloud:messages:10", content = "First", sentAt = "2026-12-20T10:00:00Z"),
                ApiMessage(urn = "soundcloud:messages:10", content = "First duplicate", sentAt = "2026-12-20T10:00:00Z"),
                ApiMessage(urn = "soundcloud:messages:9", content = "Second", sentAt = "2026-12-19T10:00:00Z"),
            ),
        )

        val mapped = MessagesRepository.mapMessagesPage(page)
        assertEquals(2, mapped.items.size)
        assertEquals(listOf("soundcloud:messages:10", "soundcloud:messages:9"), mapped.items.map { it.urn })
        assertNull(mapped.next)
    }

    @Test
    fun visibleInboxConversationsDeduplicatesRepeatedIdsAndFiltersCleanly() {
        val dupUser = MessageUser(193L, "EarlyAccount", null, "early", false, 12)
        val raw = listOf(
            Conversation("416152074:193", dupUser, ChatMessage("urn:1", "Hello", "416152074:193", 193L, Instant.parse("2026-12-20T12:00:00Z").toEpochMilli()), false),
            Conversation("416152074:193", dupUser, ChatMessage("urn:1", "Hello", "416152074:193", 193L, Instant.parse("2026-12-20T12:00:00Z").toEpochMilli()), true),
            Conversation("header", MessageUser(2L, "ReservedNameHolder", null, "r", false, 0), null, true),
        )

        val all = visibleInboxConversations(raw, unreadOnly = false, query = "")
        assertEquals(listOf("416152074:193", "header"), all.map { it.id })

        val unreadOnly = visibleInboxConversations(raw, unreadOnly = true, query = "")
        assertEquals(listOf("416152074:193"), unreadOnly.map { it.id })
    }
}
