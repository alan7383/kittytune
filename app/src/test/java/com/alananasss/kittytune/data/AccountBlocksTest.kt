package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.messages.ChatMessage
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.ui.messages.isFirstMessage
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class AccountBlocksTest {
    private val calls = mutableListOf<String>()
    private var accept = true

    /** Answers like SoundCloud does, without asking it anything. */
    private val api = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SoundCloudApi::class.java)) { _, method, args ->
        val id = args.orEmpty().firstOrNull()
        when (method.name) {
            "getBlockedUsers" -> { calls += "list"; if (!accept) throw java.io.IOException("offline"); listOf("soundcloud:users:7", "soundcloud:users:8", "nonsense") }
            "blockUser", "unblockUser" -> {
                calls += "${method.name} $id"
                if (accept) Response.success(Unit) else Response.error<Unit>(500, "".toResponseBody())
            }
            "postGraphQl" -> {
                calls += "look up"
                if (!accept) throw java.io.IOException("offline")
                com.google.gson.JsonParser.parseString("""{"data":{"u7":{"username":"Ann","avatarUrl":null},"u8":null}}""").asJsonObject
            }
            else -> error("Not expected: ${method.name}")
        }
    } as SoundCloudApi

    @After
    fun signOut() = runBlocking { AccountBlocks.loadNow(0L, api) }

    @Test
    fun theListIsReadOncePerAccountAndEmptiedOnSignOut() = runBlocking {
        AccountBlocks.loadNow(1L, api)
        AccountBlocks.loadNow(1L, api)
        assertEquals(setOf(7L, 8L), AccountBlocks.ids)
        assertEquals(listOf("list"), calls)
        AccountBlocks.loadNow(0L, api)
        assertTrue(AccountBlocks.ids.isEmpty())
    }

    @Test
    fun aFailedReadIsTriedAgain() = runBlocking {
        accept = false
        AccountBlocks.loadNow(1L, api)
        assertTrue(AccountBlocks.ids.isEmpty())
        accept = true
        AccountBlocks.loadNow(1L, api)
        assertTrue(AccountBlocks.isBlocked(7L))
    }

    @Test
    fun onlyWhatSoundCloudAcceptsIsShown() = runBlocking {
        AccountBlocks.loadNow(1L, api)
        assertTrue(AccountBlocks.change(9L, true, api))
        assertTrue(AccountBlocks.isBlocked(9L))
        assertTrue(AccountBlocks.change(7L, false, api))
        assertFalse(AccountBlocks.isBlocked(7L))
        accept = false
        assertFalse(AccountBlocks.change(10L, true, api))
        assertFalse(AccountBlocks.change(8L, false, api))
        assertEquals(setOf(8L, 9L), AccountBlocks.ids)
        assertFalse(AccountBlocks.isBlocked(null))
    }

    @Test
    fun aRefusedFollowSaysWhy() {
        assertEquals(FollowRefusal.Blocked, FollowRefusal.of("""{"error_key":"blocked"}"""))
        assertEquals(FollowRefusal.TooYoung(18), FollowRefusal.of("""{"error_key":"age_restricted","age":18}"""))
        assertEquals(FollowRefusal.AgeUnknown, FollowRefusal.of("""{"error_key":"age_unknown","age":null}"""))
        for (other in listOf(null, "", "<html>", "[]", "{}", """{"error_key":"else"}""")) assertNull(FollowRefusal.of(other))
    }

    @Test
    fun aFirstMessageIsOneNobodyAnswered() {
        fun from(sender: Long) = ChatMessage("m$sender", "hi", "1:2", sender, 1L)
        assertFalse(isFirstMessage(emptyList(), 1L))
        assertTrue(isFirstMessage(listOf(from(2L)), 1L))
        assertFalse(isFirstMessage(listOf(from(2L), from(1L)), 1L))
    }

    /** SoundCloud keeps deleted accounts in the list: they are not people anybody blocked today. */
    @Test
    fun deletedAccountsAreNotCounted() = runBlocking {
        AccountBlocks.loadNow(1L, api)
        accept = false
        AccountBlocks.lookUp(api)
        assertTrue(AccountBlocks.lookUpFailed)
        assertFalse("nothing is known yet", AccountBlocks.lookedUp)
        accept = true
        AccountBlocks.lookUp(api)
        AccountBlocks.lookUp(api)
        assertTrue(AccountBlocks.lookedUp)
        assertEquals(listOf(7L), AccountBlocks.existing)
        assertEquals("Ann", AccountBlocks.person(7L)?.username)
        assertTrue("still blocked all the same", AccountBlocks.isBlocked(8L))
        assertEquals("known accounts are not asked for twice", 2, calls.count { it == "look up" })
    }
}
