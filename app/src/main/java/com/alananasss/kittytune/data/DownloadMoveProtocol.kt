package com.alananasss.kittytune.data

internal data class DownloadMove(
    val trackId: Long,
    val original: String,
    val destination: String,
    val expected: MediaFingerprint? = null,
)

/** Journal survives process death; only a verified, committed, published copy permits source deletion. */
internal suspend fun finishDownloadMove(
    move: DownloadMove,
    current: suspend () -> String?,
    commit: suspend () -> Boolean,
    verify: () -> Boolean,
    publish: () -> Unit,
    deleteOriginal: suspend () -> Unit,
    discardCopy: () -> Unit,
    clearJournal: () -> Unit,
) {
    check(move.expected != null) { "Unverified migration" }
    val path = current()
    if (path != move.original && path != move.destination) {
        discardCopy()
        clearJournal()
        return
    }
    check(verify()) { "Migrated audio no longer matches" }
    if (path == move.original && !commit()) {
        discardCopy()
        clearJournal()
        return
    }
    publish()
    // A concurrent delete/re-download must not cause us to delete a different original.
    if (current() == move.destination) deleteOriginal() else discardCopy()
    clearJournal()
}
