package com.alananasss.kittytune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class MissingMusicUrlTest {
    @Test
    fun theFormOpensWithTheArtistFilledIn() {
        val form = "https://docs.google.com/forms/d/10hZkkX5zqywd0raUz170fmMZSqXcFd8ifx17f3ALwoY/viewform"
        assertEquals("$form?entry.1872738834=7&entry.1740345600=FR&entry.1837262906=A+%26+B", missingMusicUrl(7L, "A & B", "FR"))
        assertEquals("$form?entry.1872738834=7&entry.1740345600=&entry.1837262906=", missingMusicUrl(7L, null, null))
    }
}
