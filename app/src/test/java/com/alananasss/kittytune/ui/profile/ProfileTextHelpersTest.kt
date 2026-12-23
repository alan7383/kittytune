package com.alananasss.kittytune.ui.profile

import com.alananasss.kittytune.ui.library.formatApiDate
import com.alananasss.kittytune.ui.library.parseTagList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ProfileTextHelpersTest {
    @Test
    fun decodeHtmlEntitiesHandlesNamedAndNumericEntities() {
        assertEquals(
            "Rock & Roll \"Live\" '99 — A<B>C",
            decodeHtmlEntities("Rock &amp; Roll &quot;Live&quot; &#39;99 — A&lt;B&gt;C"),
        )
        assertEquals("A♠B", decodeHtmlEntities("A&#x2660;B"))
    }

    @Test
    fun parseTagListHandlesQuotedTagsAndSkipsMachineTags() {
        val tags = parseTagList("ambient \"deep house\" sc:id=123 Ambient chill")
        assertEquals(listOf("ambient", "deep house", "Ambient", "chill"), tags)
    }

    @Test
    fun formatApiDateParsesIsoTimestamp() {
        val formatted = formatApiDate("2025-07-04T12:30:00Z", Locale.US)
        assertTrue(formatted.contains("2025"))
    }

    @Test
    fun nonBlankBioFiltersEmptyAndLiteralNull() {
        assertNull((null as String?).nonBlankBio())
        assertNull("".nonBlankBio())
        assertNull("   ".nonBlankBio())
        assertNull("null".nonBlankBio())
        assertNull(" NULL ".nonBlankBio())
        assertEquals("Synth producer from Lyon", "  Synth producer from Lyon  ".nonBlankBio())
    }
}
