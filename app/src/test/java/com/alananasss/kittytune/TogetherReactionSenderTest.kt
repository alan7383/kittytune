package com.alananasss.kittytune

import com.alananasss.kittytune.data.together.TogetherMessage
import com.alananasss.kittytune.data.together.reactionNickname
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TogetherReactionSenderTest {
    @Test fun nicknameTravelsOnTheExistingReactionMessage() {
        val sent = TogetherMessage.Reaction("member", 123, "fire", "Élodie")
        assertEquals("Élodie", sent.toJson().get("byName").asString)
        val old = TogetherMessage.Reaction("member", 123, "fire")
        assertNull(old.byName)
    }

    @Test fun nicknamesStayOnOneLineAndDoNotSplitEmoji() {
        assertEquals("A B", reactionNickname(" A\n\tB "))
        val name = "a".repeat(95)
        assertEquals(name, reactionNickname(name + "😺"))
        assertNull(reactionNickname("\n"))
    }
}
