package android.app.usage

/** iOS measures no app for itself: the screen adds its own folders up instead. */
class StorageStats private constructor() { val appBytes = 0L; val dataBytes = 0L; val cacheBytes = 0L }
class StorageStatsManager private constructor() { fun queryStatsForPackage(uuid: java.util.UUID, name: String, user: Any?): StorageStats = error("Never made") }
