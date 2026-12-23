package androidx.room

/** DAO calls made inside [block] join its transaction: Room finds the connection in the coroutine context. */
suspend fun <R> RoomDatabase.withTransaction(block: suspend () -> R): R =
    useWriterConnection { connection -> connection.immediateTransaction { block() } }
