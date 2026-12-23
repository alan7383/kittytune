package com.alananasss.kittytune.data.messages

import org.junit.Assert.assertEquals
import org.junit.Test

class MessagesPartsTest {
    @Test
    fun partsSplitsWordsAndSoundCloudUrlsCleanly() {
        val parts = MessagesRepository.parts("Listen to https://soundcloud.com/artist/track-name, super good!")
        assertEquals(
            listOf(
                MessagePart.Words("Listen to"),
                MessagePart.SoundCloudLink("https://soundcloud.com/artist/track-name"),
                MessagePart.Words(", super good!"),
            ),
            parts,
        )
    }

    @Test
    fun partsHandlesShortLinksAndBareUrls() {
        val parts = MessagesRepository.parts("https://on.soundcloud.com/AbCdEf123")
        assertEquals(
            listOf(MessagePart.SoundCloudLink("https://on.soundcloud.com/AbCdEf123")),
            parts,
        )
    }
}
