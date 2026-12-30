package com.alananasss.kittytune.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RepostOutcomeTest {
    @Test
    fun aRepostCanBeKeptWithoutItsWords() {
        val refused = """{"target_urn":"soundcloud:tracks:1","caption":null,"caption_failure":"email_not_confirmed"}"""
        assertEquals(RepostOutcome.CAPTION_REFUSED, repostOutcome(true, "hello", refused))
        assertEquals(RepostOutcome.DONE, repostOutcome(true, null, refused))
        assertEquals(RepostOutcome.DONE, repostOutcome(true, "hello", """{"caption":"hello","caption_failure":null}"""))
        assertEquals(RepostOutcome.DONE, repostOutcome(true, "hello", ""))
        assertEquals(RepostOutcome.FAILED, repostOutcome(false, "hello", null))
    }
}
