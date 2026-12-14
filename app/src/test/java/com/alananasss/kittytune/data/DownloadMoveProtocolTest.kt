package com.alananasss.kittytune.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DownloadMoveProtocolTest {
    private val move=DownloadMove(42,"old","public",MediaFingerprint(8,"hash"))
    private class State(var path:String?="old") {
        val events=mutableListOf<String>()
        var valid=true
        var refuseCommit=false
        var failPublish=false
        var failDelete=false
        suspend fun finish(move:DownloadMove) = finishDownloadMove(move,
            current={path}, commit={events.add("commit");if(refuseCommit) false else {path="public";true}},
            verify={events.add("verify");valid}, publish={events.add("publish");check(!failPublish)},
            deleteOriginal={events.add("delete original");check(!failDelete)},
            discardCopy={events.add("discard copy")},clearJournal={events.add("clear journal")},
        )
    }
    @Test fun commitsAndPublishesBeforeDeletingOriginal() = runBlocking {
        val s=State();s.finish(move);assertEquals(listOf("verify","commit","publish","delete original","clear journal"),s.events)
    }
    @Test fun resumesAfterDbCommitWithoutCopyingOrReinsertingTrack() = runBlocking {
        val s=State("public");s.finish(move);assertEquals(listOf("verify","publish","delete original","clear journal"),s.events)
    }
    @Test fun deletedTrackIsNeverResurrected() = runBlocking {
        val s=State(null);s.finish(move);assertEquals(listOf("discard copy","clear journal"),s.events);assertNull(s.path)
    }
    @Test fun compareAndSetFailurePreservesSource() = runBlocking {
        val s=State();s.refuseCommit=true;s.finish(move);assertEquals(listOf("verify","commit","discard copy","clear journal"),s.events)
    }
    @Test fun corruptCopyNeverCommitsOrRemovesOriginal() = runBlocking {
        val s=State();s.valid=false
        try{s.finish(move);fail("must reject")}catch(_:IllegalStateException){assertEquals(listOf("verify"),s.events)}
    }
    @Test fun interruptedPublicationKeepsOriginalAndJournalForRetry() = runBlocking {
        val s=State();s.failPublish=true
        try{s.finish(move);fail("must reject")}catch(_:IllegalStateException){assertEquals("public",s.path);assertFalse(s.events.contains("delete original"));assertFalse(s.events.contains("clear journal"))}
        s.events.clear();s.failPublish=false;s.finish(move);assertEquals(listOf("verify","publish","delete original","clear journal"),s.events)
    }
    @Test fun busyOrFailedSourceDeletionKeepsJournalForNextLaunch() = runBlocking {
        val s=State();s.failDelete=true
        try{s.finish(move);fail("must defer")}catch(_:IllegalStateException){assertFalse(s.events.contains("clear journal"))}
    }
    @Test fun concurrentRemovalAfterPublicationDoesNotLeaveOurCopyBehind() = runBlocking {
        var path:String?="old";val events=mutableListOf<String>()
        finishDownloadMove(move,current={path},commit={path="public";true},verify={true},publish={path=null},
            deleteOriginal={fail("must preserve original")},discardCopy={events.add("discard")},clearJournal={events.add("clear")})
        assertEquals(listOf("discard","clear"),events)
    }
    @Test fun unverifiedJournalCannotChangeLibraryOrDeleteOriginal() = runBlocking {
        val s=State();try{s.finish(move.copy(expected=null));fail("must reject")}catch(_:IllegalStateException){assertTrue(s.events.isEmpty())}
    }
}
