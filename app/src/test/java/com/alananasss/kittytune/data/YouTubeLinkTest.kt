package com.alananasss.kittytune.data
import org.junit.Assert.*
import org.junit.Test
class YouTubeLinkTest {
 @Test fun watchAndShortLinksKeepTheirVideo() {
  for (url in listOf("https://youtube.com/watch?list=RDabc&v=abcdefghijk", "https://youtu.be/abcdefghijk?list=RDabc", "https://music.youtube.com/watch?v=abcdefghijk&list=RDabc")) {
   val link = YouTubeLink.parse(url)!!
   assertEquals("abcdefghijk", link.videoId); assertEquals("RDabc", link.playlistId)
  }
  assertEquals("abcdefghijk", YouTubeLink.parse("https://youtube.com/shorts/abcdefghijk/")?.videoId)
 }
 @Test fun playlistHasNoInventedVideo() {
  val link = YouTubeLink.parse("https://music.youtube.com/playlist?list=PLabc")!!
  assertNull(link.videoId); assertEquals("PLabc", link.playlistId)
 }
 @Test fun rejectsOtherHostsAndInvalidIds() {
  for (url in listOf("https://youtube.com.evil.test/watch?v=abcdefghijk", "https://youtu.be/invalid", "not a URL")) assertNull(YouTubeLink.parse(url))
 }
}
