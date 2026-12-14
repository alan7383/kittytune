package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncPlaylistInfoTest {
 @Test fun descriptorSurvivesWireRoundTrip() {
  val value=SyncPlaylistInfo("Collection","Artist","https://img.test/cover","https://open.spotify.com/playlist/abc",20,false)
  val gson=com.google.gson.Gson()
  assertEquals(value,gson.fromJson(gson.toJson(value),SyncPlaylistInfo::class.java)); assertTrue(value.usable())
 }
 @Test fun deviceLocalPathsAreNotPortablePlaylistRoutes() {
  assertFalse(SyncPlaylistInfo("Collection","","","content://phone/tree/1",0,false).usable())
 }
}
