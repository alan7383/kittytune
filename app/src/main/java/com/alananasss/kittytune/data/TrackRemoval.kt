package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.local.PlaylistTrackCrossRef
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job

/** A track taken out of a playlist, with what it takes to put it back exactly where it was. */
class TrackRemoval internal constructor(val playlistId: Long, val trackId: Long) {
    /** This device's own entry for the track, null when it kept none; known as soon as the track is out here. */
    internal val localRef = CompletableDeferred<PlaylistTrackCrossRef?>()

    /** This device's order before the removal. */
    @Volatile internal var localOrder: List<Long> = emptyList()

    /** The SoundCloud playlist the track was in, itself or one of its parts, and its order then; 0 when none was changed. */
    @Volatile internal var remoteId = 0L
    @Volatile internal var remoteOrder: List<Long> = emptyList()

    /** The whole removal, SoundCloud's side included. */
    internal lateinit var job: Job
}

/** [track] is in [playlistId] again; [order] is the playlist as it was before the removal. */
class TrackPutBack(val playlistId: Long, val track: Track, val order: List<Long>)

/** "[track] removed", with a way to undo it. */
class TrackRemovalNotice(val track: Track, val removal: TrackRemoval, /** Tells two notices apart. */ val number: Int)
