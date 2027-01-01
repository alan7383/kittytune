package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.KittyTuneApp
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * The device's own append-only log, on disk (issue #33).
 *
 * The same file format and the same rules as the desktop's copy, deliberately: the two exchange
 * these lines verbatim, so anything that differs here is a bug on one side or the other. One JSON
 * object per line, appended and never rewritten, and a line that will not parse is skipped rather
 * than fatal — a log that refuses to load would take the whole listening history with it.
 */
object SyncLog {

    private val gson = Gson()

    private val prefs by lazy {
        KittyTuneApp.instance.getSharedPreferences("sync_state", android.content.Context.MODE_PRIVATE)
    }

    private val file: File by lazy { File(KittyTuneApp.instance.filesDir, "sync_log.jsonl") }

    /** Payloads stay in the journal; only metadata is retained for the process lifetime. */
    private val sequenceFloor by lazy { SyncSequenceFloor(File(file.parentFile, file.name + ".sequence")) }
    private val journal by lazy { SyncJournal(file, gson) }
    private val maxSeqByDevice = HashMap<String, Long>()
    private var receivedMarks = emptyMap<String, Long>()
    private var loaded = false

    /**
     * This install's identity, generated once.
     *
     * Not derived from anything the system reports: an identity that changes makes every past event
     * look like it came from a device we have never met, and Android identifiers are exactly the kind
     * of thing that changes on a reinstall or a restore.
     */
    @Volatile private var cachedDeviceId: String? = null

    /** Every playback update asks for it from the main thread, so a merge holding this lock must not make it wait. */
    val deviceId: String get() = cachedDeviceId ?: resolveDeviceId()

    @Synchronized
    private fun resolveDeviceId(): String {
        cachedDeviceId?.let { return it }
        val resolved = sessionFile.read()?.deviceId ?: prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY_DEVICE_ID, it).apply() }
        cachedDeviceId = resolved
        return resolved
    }

    /** A name for the pairing screen, so two devices are told apart by something readable. */
    var deviceName: String
        get() = prefs.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() }
            ?: defaultDeviceName()
        set(value) {
            prefs.edit().putString(KEY_DEVICE_NAME, value.trim().take(64)).apply()
        }

    @Volatile private var pauseRequested = false
    private val sessionFile by lazy { SyncSessionFile(File(file.parentFile, file.name + ".session")) }
    val sessionPaused: Boolean get() = pauseRequested || (sessionFile.read()?.paused ?: prefs.getBoolean("session_paused", false))

    /** Whether [endAccountSession] ran to its end since the app started, and so has nothing left to finish. */
    private var sessionEnded = false

    @Synchronized fun endAccountSession() {
        pauseRequested = true
        sessionEnded = false
        SyncLikes.discardPendingLikes()
        SyncScheduler.stop()
        SyncService.stop()
        SyncService.regeneratePairingSecret()
        sessionFile.write(SyncSessionState(deviceId, true))
        check(prefs.edit().putBoolean("session_paused", true).commit()) { "Cannot suspend sync" }
        SyncScheduler.stop()
        SyncService.stop()
        SyncPeers.forgetAll()
        archiveSyncJournal(file)
        // The archive remains available; reset only the live journal's in-memory index.
        journal.clear()
        java.nio.file.Files.deleteIfExists(File(file.parentFile, file.name + ".sequence").toPath())
        sequenceFloor.reset()
        maxSeqByDevice.clear()
        receivedMarks = emptyMap()
        val nextDeviceId = UUID.randomUUID().toString()
        cachedDeviceId = nextDeviceId
        val editor = prefs.edit().putString(KEY_DEVICE_ID, nextDeviceId).remove(KEY_MARKS).remove("cleared_local_seq").remove(KEY_SUSPENDED_ACCOUNT)
        prefs.all.keys
            .filter { it.startsWith("peer_marks_") || it.startsWith("peer_ranges_") }
            .forEach { editor.remove(it) }
        check(editor.commit()) { "Cannot rotate sync session" }
        sessionFile.write(SyncSessionState(nextDeviceId, true))
        loaded = true
        sessionEnded = true
    }

    /**
     * The session of [account] ended by itself. Nothing is exchanged while nobody is signed in, but the devices, the
     * log and the pairing secret stay for [resumeAccountSession]: nobody asked to lose them (issue #223).
     */
    @Synchronized fun suspendAccountSession(account: Long) {
        if (account == 0L) return endAccountSession()
        if (sessionPaused) return
        pauseRequested = true
        sessionEnded = false
        SyncLikes.discardPendingLikes()
        check(prefs.edit().putString(KEY_SUSPENDED_ACCOUNT, account.toString()).putBoolean("session_paused", true).commit()) { "Cannot suspend sync" }
        sessionFile.write(SyncSessionState(deviceId, true))
        SyncScheduler.stop()
        SyncService.stop()
    }

    /** [account] just signed in: its suspended session goes on, and another account's is ended for good. */
    @Synchronized fun resumeAccountSession(account: Long) {
        val suspended = prefs.getString(KEY_SUSPENDED_ACCOUNT, null)?.toLongOrNull() ?: return
        if (account == 0L) return
        if (account != suspended) return endAccountSession()
        prefs.edit().remove(KEY_SUSPENDED_ACCOUNT).commit()
        check(prefs.edit().putBoolean("session_paused", false).commit()) { "Cannot resume sync" }
        sessionFile.write(SyncSessionState(deviceId, false))
        pauseRequested = false
        if (SyncPeers.isEmpty()) return
        SyncScheduler.start()
        SyncService.startIfWanted()
    }

    /**
     * Finishes an interrupted logout before a pairing code is shown. Doing it once the other device calls would
     * close the connection it waits on, and replace the secret and the device id its code was made of.
     */
    @Synchronized fun prepareForPairing() {
        if (sessionPaused && !sessionEnded) endAccountSession()
    }

    @Synchronized fun beginPairedSession() {
        if (!sessionPaused) return
        // Retry an interrupted logout before allowing explicit pairing to send anything.
        prepareForPairing()
        check(prefs.edit().putBoolean("session_paused", false).commit()) { "Cannot resume sync" }
        sessionFile.write(SyncSessionState(deviceId, false))
        pauseRequested = false
    }

    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_SUSPENDED_ACCOUNT = "suspended_account"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_MARKS = "marks"

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        journal.load()
        maxSeqByDevice.clear()
        maxSeqByDevice.putAll(journal.maxSequences())
        // An older build could acknowledge a write that failed. Ask the peer again for any
        // acknowledged tail that is missing from the copy on disk.
        receivedMarks = readMarks(KEY_MARKS)
            .mapValues { (origin, mark) -> minOf(mark, maxSeqByDevice[origin] ?: 0L) }
            .filterValues { it > 0L }
        loaded = true
    }

    /** Everything the log holds, ours and every peer's. A copy: callers iterate while we append. */
    @Synchronized
    fun all(): List<SyncEvent> {
        ensureLoaded()
        return journal.all()
    }

    @Synchronized
    fun size(): Int {
        ensureLoaded()
        return journal.size()
    }

    @Synchronized
    internal fun listenIds(): List<String> { ensureLoaded(); return journal.listenIds() }

    @Synchronized
    internal fun listens(ids: List<String>): List<SyncEvent> { ensureLoaded(); return journal.listens(ids) }

    @Synchronized
    fun ofKind(kind: String): List<SyncEvent> { ensureLoaded(); return journal.ofKind(kind) }

    @Synchronized
    internal fun ofKindExcept(kind: String, known: Set<String>): List<SyncEvent> { ensureLoaded(); return journal.ofKindExcept(kind, known) }

    @Synchronized
    fun countKinds(kinds: Set<String>): Int { ensureLoaded(); return journal.countKinds(kinds) }

    @Synchronized
    fun eventsToSend(marks: Map<String, Long>, peerDeviceId: String? = null, ranges: Map<String, List<SyncSeqRange>> = emptyMap()): List<SyncEvent> {
        ensureLoaded()
        // Filter before paging: a page of held-back likes must not crowd out listening history.
        return journal.eventsToSend(marks, peerDeviceId, peerRanges = ranges,
            includeFavorites = com.alananasss.kittytune.data.local.PlayerPreferences().getSyncLikesEnabled(),
            includePlaylists = com.alananasss.kittytune.data.local.PlayerPreferences().getSyncPlaylistsEnabled())
    }

    /**
     * Records something that happened here.
     *
     * @return the event as written, with the sequence number it was given.
     */
    @Synchronized
    fun append(kind: String, payload: Any, timestampMs: Long = System.currentTimeMillis()): SyncEvent {
        check(!sessionPaused) { "Sync is paused until explicit pairing" }
        ensureLoaded()
        val event = SyncEvent(
            deviceId = deviceId,
            seq = nextSyncSequence((maxSeqByDevice[deviceId] ?: 0L), sequenceFloor.read()),
            timestampMs = timestampMs,
            kind = kind,
            payload = gson.toJson(payload),
        )
        write(listOf(event))
        return event
    }

    data class BatchItem(val kind: String, val payload: Any, val timestampMs: Long = System.currentTimeMillis())

    @Synchronized
    fun appendBatch(items: List<BatchItem>): List<SyncEvent> {
        // Removed while signed out by SoundCloud: said once the account is back, or the song would come back too.
        check(!sessionPaused || items.all { it.kind == SyncKinds.PLAYLIST } && prefs.getString(KEY_SUSPENDED_ACCOUNT, null) != null) { "Sync is paused until explicit pairing" }
        if (items.isEmpty()) return emptyList()
        ensureLoaded()
        var currentSeq = nextSyncSequence((maxSeqByDevice[deviceId] ?: 0L), sequenceFloor.read())
        val created = ArrayList<SyncEvent>(items.size)
        for (item in items) {
            created.add(
                SyncEvent(
                    deviceId = deviceId,
                    seq = currentSeq++,
                    timestampMs = item.timestampMs,
                    kind = item.kind,
                    payload = gson.toJson(item.payload),
                )
            )
        }
        write(created)
        return created
    }

    /**
     * Records events that came from a peer. Already-known ones are skipped, so calling this twice
     * with the same batch is not the same as playing it twice.
     *
     * @return exactly the events that were new, for whoever has to apply them.
     */
    @Synchronized
    fun merge(incoming: List<SyncEvent>): List<SyncEvent> {
        ensureLoaded()
        val candidates = SyncMerge.selectNew(incoming, receivedMarks, deviceId)
        val fresh = candidates.filterNot { journal.contains(it.id) }
        if (fresh.isNotEmpty()) write(fresh)
        val next = SyncMerge.advance(receivedMarks, candidates)
        if (next != receivedMarks) {
            prefs.edit().putString(KEY_MARKS, gson.toJson(next)).apply()
            receivedMarks = next
        }
        return fresh
    }

    private fun write(batch: List<SyncEvent>) {
        try {
            journal.append(batch)
        } catch (failure: Exception) {
            // Re-read durable metadata before allocating another local sequence after any failure.
            loaded = false
            throw failure
        }
        maxSeqByDevice.clear()
        maxSeqByDevice.putAll(journal.maxSequences())
    }

    /** How far we have got with each device we have heard from. */
    @Synchronized
    fun marks(): Map<String, Long> {
        ensureLoaded()
        return receivedMarks
    }

    /**
     * What a peer last told us it holds, so the next exchange sends only what is new. Empty for a
     * device we have never talked to, which means "send everything" — correct, because the peer drops
     * what it already has.
     */
    @Synchronized
    fun peerMarks(peerDeviceId: String): Map<String, Long> = readMarks(keyPeerMarks(peerDeviceId))

    @Synchronized
    fun setPeerMarks(peerDeviceId: String, marks: Map<String, Long>) {
        if (peerDeviceId.isBlank()) return
        prefs.edit().putString(keyPeerMarks(peerDeviceId), gson.toJson(marks)).apply()
    }

    private fun readMarks(key: String): Map<String, Long> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            @Suppress("UNCHECKED_CAST")
            (gson.fromJson(raw, Map::class.java) as Map<String, Double>)
                .mapValues { it.value.toLong() }
        }.getOrDefault(emptyMap())
    }

    @Synchronized fun ranges(): Map<String, List<SyncSeqRange>> { ensureLoaded(); return journal.ranges() }

    @Synchronized
    fun peerRanges(id: String): Map<String, List<SyncSeqRange>> {
        val raw = prefs.getString("peer_ranges_$id", null) ?: return emptyMap()
        val type = object : com.google.gson.reflect.TypeToken<Map<String, List<SyncSeqRange>>>() {}.type
        return runCatching { gson.fromJson<Map<String, List<SyncSeqRange>>>(raw, type) }.getOrNull().orEmpty()
    }

    @Synchronized
    fun setPeerRanges(id: String, ranges: Map<String, List<SyncSeqRange>>?) {
        if (id.isBlank()) return
        prefs.edit().putString("peer_ranges_$id", gson.toJson(ranges.orEmpty())).apply()
    }

    private fun keyPeerMarks(peerDeviceId: String) = "peer_marks_$peerDeviceId"

    @Synchronized
    internal fun clearListens() {
        ensureLoaded()
        journal.clearListens(deviceId)
    }

    /**
     * Wipes the log and everything remembered about peers.
     *
     * The device's own id and name survive on purpose. An id that changed here would make every
     * event this device recorded afterwards look like it came from a stranger, and the peers would
     * count the same listens twice under two identities.
     */
    @Synchronized
    fun clear() {
        ensureLoaded()
        val floor = maxOf((maxSeqByDevice[deviceId] ?: 0L), sequenceFloor.read())
        sequenceFloor.save(floor)
        journal.clear()
        maxSeqByDevice.clear()
        receivedMarks = emptyMap()
        loaded = true
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it == KEY_MARKS || it.startsWith("peer_marks_") || it.startsWith("peer_ranges_") }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    private fun defaultDeviceName(): String =
        listOfNotNull(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "Phone" }
}
