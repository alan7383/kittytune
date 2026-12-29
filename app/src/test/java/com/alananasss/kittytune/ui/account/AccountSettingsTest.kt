package com.alananasss.kittytune.ui.account

import com.alananasss.kittytune.data.account.AccountSwitch
import com.alananasss.kittytune.data.account.activitiesShown
import com.alananasss.kittytune.data.account.shown
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSettingsTest {
    private fun json(text: String) = JsonParser.parseString(text).asJsonObject

    /** The answers SoundCloud gives today. "Opted out" is the opposite of what the switch says. */
    @Test
    fun soundCloudsAnswersAreRead() {
        val fan = json("""{"data":{"featuredFansFanOptOutStatus":{"optedOut":true}}}""")
        assertEquals(false, fan.shown("featuredFansFanOptOutStatus"))
        assertEquals(true, json("""{"data":{"featuredFansFanOptOutStatus":{"optedOut":null}}}""").shown("featuredFansFanOptOutStatus"))
        assertNull(json("""{"data":{"featuredFansFanOptOutStatus":null}}""").shown("featuredFansFanOptOutStatus"))
        assertEquals(true, json("""{"data":{"me":{"userSettings":{"userPrivacy":[{},{"__typename":"BooleanSetting","name":"liked_by_playlist","booleanValue":true}]}}}}""").activitiesShown())
        assertNull(json("""{"data":{"me":null}}""").activitiesShown())
    }

    private var refusals = 0
    private fun state(read: suspend () -> Map<AccountSwitch, Boolean>, write: suspend (AccountSwitch, Boolean) -> Boolean?) =
        AccountSettingsState(CoroutineScope(Dispatchers.Unconfined), read, write) { refusals++ }

    @Test
    fun aRefusedChangeGoesBack() {
        val answer = CompletableDeferred<Boolean?>()
        val state = state({ mapOf(AccountSwitch.FAN to true) }) { _, _ -> answer.await() }
        state.load()
        state.set(AccountSwitch.FAN, false)
        assertEquals(false, state.values[AccountSwitch.FAN])
        answer.complete(null)
        assertEquals(true, state.values[AccountSwitch.FAN])
        assertEquals(1, refusals)
    }

    /** Moving a switch before its value is known would send a guess. */
    @Test
    fun anUnknownSwitchIsNotSent() {
        var sent = 0
        val state = state({ emptyMap() }) { _, on -> sent++; on }
        state.load()
        state.set(AccountSwitch.ACTIVITIES, false)
        assertEquals(0, sent)
        assertTrue(state.incomplete)
    }

    @Test
    fun aLateAnswerDoesNotUndoAChange() {
        val late = CompletableDeferred<Map<AccountSwitch, Boolean>>()
        var first = true
        val state = state({ if (first) { first = false; AccountSwitch.entries.associateWith { true } } else late.await() }) { _, on -> on }
        state.load()
        assertFalse(state.incomplete)
        state.load()
        state.set(AccountSwitch.FAN, false)
        late.complete(AccountSwitch.entries.associateWith { true })
        assertEquals(false, state.values[AccountSwitch.FAN])
        assertEquals(0, refusals)
    }

    /** Tapped again before SoundCloud answered: the last tap wins, one request at a time, and nothing jumps meanwhile. */
    @Test
    fun quickTapsEndOnTheLastOne() {
        val answers = List(2) { CompletableDeferred<Unit>() }
        val sent = mutableListOf<Boolean>()
        val state = state({ mapOf(AccountSwitch.FAN to true) }) { _, on -> sent += on; answers[sent.size - 1].await(); on }
        state.load()
        listOf(false, true, false, true).forEach { state.set(AccountSwitch.FAN, it); assertEquals(it, state.values[AccountSwitch.FAN]) }
        assertEquals(listOf(false), sent)
        answers[0].complete(Unit)
        assertEquals("SoundCloud still has the first one", listOf(false, true), sent)
        answers[1].complete(Unit)
        assertEquals(true, state.values[AccountSwitch.FAN])
        assertEquals(0, refusals)
    }

    @Test
    fun leavingThePageKeepsTheChange() {
        val answer = CompletableDeferred<Boolean?>()
        val page = CoroutineScope(Dispatchers.Unconfined + kotlinx.coroutines.Job())
        var told = false
        val state = AccountSettingsState(page, { mapOf(AccountSwitch.FAN to true) }, { _, _ -> answer.await().also { told = true } }) { refusals++ }
        state.load()
        state.set(AccountSwitch.FAN, false)
        page.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
        answer.complete(false)
        assertTrue(told)
        assertEquals(0, refusals)
    }

    @Test
    fun aPageOpenedAgainStartsFromWhatWasKnown() {
        state({ mapOf(AccountSwitch.FAN to true) }) { _, on -> on }.apply { open(41L); set(AccountSwitch.FAN, false) }
        val never = CompletableDeferred<Map<AccountSwitch, Boolean>>()
        assertEquals(mapOf(AccountSwitch.FAN to false), state({ never.await() }) { _, on -> on }.apply { open(41L) }.values)
        assertTrue("another account's", state({ never.await() }) { _, on -> on }.apply { open(42L) }.values.isEmpty())
    }

    private fun deletion(delete: () -> retrofit2.Response<Unit>, users: () -> String) = kotlinx.coroutines.runBlocking {
        val api = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.alananasss.kittytune.data.network.SoundCloudApi::class.java)) { _, method, _ ->
            if (method.name == "deleteAccount") delete() else json(users())
        } as com.alananasss.kittytune.data.network.SoundCloudApi
        com.alananasss.kittytune.data.account.AccountSettingsSource(api).deleteAccount(7L)
    }

    /** A lost answer must neither leave a dead account signed in, nor sign out of one that still exists. */
    @Test
    fun aDeletionIsOnlyBelievedWhenTheAccountIsGone() {
        val offline = { throw java.io.IOException("offline") }
        val refused = { retrofit2.Response.error<Unit>(500, okhttp3.ResponseBody.create(null, "")) }
        val gone = { """{"data":{"u7":null}}""" }
        val there = { """{"data":{"u7":{"username":"Ann","avatarUrl":null}}}""" }
        val yes = com.alananasss.kittytune.data.account.AccountDeletion.DELETED
        val no = com.alananasss.kittytune.data.account.AccountDeletion.REFUSED
        assertEquals(yes, deletion({ retrofit2.Response.success(Unit) }, offline))
        assertEquals(yes, deletion(offline, gone))
        assertEquals(no, deletion(offline, there))
        assertEquals(no, deletion(refused, there))
        assertEquals(no, deletion(refused, offline))
        assertEquals(com.alananasss.kittytune.data.account.AccountDeletion.UNKNOWN, deletion(offline, offline))
        assertEquals("an error is not a missing account", no, deletion(refused) { """{"errors":[{}],"data":{"u7":null}}""" })
    }
}
