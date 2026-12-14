package com.alananasss.kittytune.ui.profile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class MessageUpdatesTest {
    @Test fun catchesBurstAcrossSeveralPagesInNewestFirstOrder() = runBlocking {
        val all=(70 downTo 1).map(Int::toString);val offsets=mutableListOf<Int>()
        val result=collectMessageUpdates(setOf("5"),{it}) { offset -> offsets.add(offset);all.drop(offset).take(20) }
        assertEquals(all.takeWhile { it != "5" },result);assertEquals(listOf(0,20,40,60),offsets)
    }
    @Test fun stopsWhenServerRepeatsPage() = runBlocking {
        var calls=0
        val result=collectMessageUpdates(emptySet(),{s:String->s}) { calls++;listOf("a","b") }
        assertEquals(listOf("a","b"),result);assertEquals(2,calls)
    }
    @Test fun noNewMessagesNeedsOnePage() = runBlocking {
        var calls=0;collectMessageUpdates(setOf("a"),{s:String->s}) { calls++;listOf("a") };assertEquals(1,calls)
    }
}
