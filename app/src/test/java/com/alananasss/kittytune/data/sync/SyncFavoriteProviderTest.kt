package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncFavoriteProviderTest {
 @Test fun collidingNumericIdsCannotAuthorizeAnotherProvider() {
  assertFalse(syncProviderMatches("youtube","soundcloud")); assertFalse(syncProviderMatches("spotify",null))
 }
 @Test fun supportedAliasesMatch() { assertTrue(syncProviderMatches("ytmusic","youtube")); assertTrue(syncProviderMatches("soundcloud","sc")) }

}
