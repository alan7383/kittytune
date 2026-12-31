package com.alananasss.kittytune.data.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playlists made on one device, on the others: same account, other account, or none (issue #223). */
class PlaylistSyncTest {
    private var clock = 10_000L

    /** SoundCloud, as the account 42 sees it. */
    private val cloud = LinkedHashMap<Long, Pair<String, MutableList<SyncedSong>>>()
    private var cloudIsDown = false

    private inner class Device(val name: String, var account: Long? = 0) : PlaylistShelf, PlaylistJournal {
        val rows = LinkedHashMap<Long, ShelfPlaylist>()
        val refs = HashMap<Long, HashMap<Long, SyncedSong>>()
        val ids = HashMap<String, Set<Long>>()
        val log = LinkedHashMap<String, SyncEvent>()
        var paired = emptySet<String>()
        var seq = 0L
        override var device = name
        var sync = PlaylistSync(this, this) { ++clock }

        override fun account() = account
        override suspend fun playlists() = rows.values.toList()
        override suspend fun songs(id: Long) = refs[id].orEmpty().values.sortedBy { it.addedAt }
        override suspend fun create(playlist: ShelfPlaylist) { rows[playlist.id] = playlist }
        override suspend fun rename(id: Long, title: String) { rows[id] = rows.getValue(id).copy(title = title) }
        override suspend fun delete(id: Long) { rows.remove(id); refs.remove(id) }
        override suspend fun putSongs(id: Long, songs: List<SyncedSong>) = songs.forEach { refs.getOrPut(id) { HashMap() }[it.id] = it }
        override suspend fun takeSongs(id: Long, songIds: List<Long>) = songIds.forEach { refs[id]?.remove(it) }
        override fun changed() = Unit
        override suspend fun online(id: Long): OnlinePlaylist? {
            if (cloudIsDown) return null
            val held = cloud[id] ?: return null
            return OnlinePlaylist(held.first, held.second + songs(id).filterNot { it.isSoundCloud })
        }
        override suspend fun addOnline(id: Long, songs: List<SyncedSong>) { songs.forEach { s -> if (cloud[id]!!.second.none { it.id == s.id }) cloud[id]!!.second += s } }
        override suspend fun removeOnline(id: Long, songIds: List<Long>) { cloud[id]!!.second.removeAll { it.id in songIds } }
        override fun readIds(name: String) = ids[name].orEmpty()
        override fun writeIds(name: String, ids: Set<Long>) { this.ids[name] = ids }

        override fun peers() = paired
        override fun unread(known: Set<String>) = log.values.filter { it.id !in known }
        override fun append(kind: String, payloads: List<Any>) = payloads.forEach { SyncEvent(device, ++seq, ++clock, kind, com.google.gson.Gson().toJson(it)).also { e -> log[e.id] = e } }

        // What the app does around the engine.
        fun make(id: Long, title: String, vararg songs: SyncedSong) { rows[id] = ShelfPlaylist(id, title, ++clock); songs.forEach { put(id, it) } }
        fun put(id: Long, song: SyncedSong) { refs.getOrPut(id) { HashMap() }[song.id] = song.copy(addedAt = ++clock) }
        suspend fun add(id: Long, song: SyncedSong) { put(id, song); sync.added(id, listOf(song.id)) }
        suspend fun remove(id: Long, song: Long) { refs[id]?.remove(song); sync.removed(id, song) }
        suspend fun trash(id: Long) { rows.remove(id); refs.remove(id); sync.deleted(id) }
        fun restart() { sync = PlaylistSync(this, this) { ++clock } }
        suspend fun titles(id: Long) = songs(id).map { it.title }
    }

    private fun yt(id: Long) = SyncedSong(id, title = "yt$id", artist = "a", source = "youtube")
    private fun sc(id: Long) = SyncedSong(id, title = "sc$id", artist = "a")

    private suspend fun exchange(a: Device, b: Device, rounds: Int = 3) = repeat(rounds) {
        for (d in listOf(a, b)) d.sync.capture()
        val all = a.log + b.log
        for (d in listOf(a, b)) { all.forEach { (id, e) -> d.log.putIfAbsent(id, e) }; d.sync.project() }
        for (d in listOf(a, b)) d.sync.publish()
    }

    private fun pair(a: Device, b: Device) { a.paired += b.name; b.paired += a.name }

    private fun guests(): Pair<Device, Device> = (Device("pc") to Device("phone")).also { pair(it.first, it.second) }

    @Test fun aGuestPlaylistMadeBeforePairingArrivesWithItsSongsInOrder() = runBlocking {
        val (pc, phone) = guests()
        pc.make(-100, "Road trip", sc(3), yt(1), sc(2))
        exchange(pc, phone)
        assertEquals("Road trip", phone.rows[-100]?.title)
        assertEquals(listOf("sc3", "yt1", "sc2"), phone.titles(-100))
    }

    @Test fun editsOnBothSidesMeet() = runBlocking {
        val (pc, phone) = guests()
        pc.make(-100, "Mix", yt(1), yt(2), yt(3))
        exchange(pc, phone)
        pc.remove(-100, 1); phone.add(-100, yt(4)); phone.rows[-100] = phone.rows[-100]!!.copy(title = "Mix 2"); phone.sync.renamed(-100, "Mix 2")
        exchange(pc, phone)
        for (d in listOf(pc, phone)) { assertEquals(listOf("yt2", "yt3", "yt4"), d.titles(-100)); assertEquals("Mix 2", d.rows[-100]?.title) }
        pc.add(-100, yt(1))
        exchange(pc, phone)
        assertEquals("a song put back comes back", listOf("yt2", "yt3", "yt4", "yt1"), phone.titles(-100))
        val order = phone.refs[-100]!!; val first = order[2]!!; order[2] = first.copy(addedAt = ++clock); phone.sync.reordered(-100)
        exchange(pc, phone)
        assertEquals(listOf("yt3", "yt4", "yt1", "yt2"), pc.titles(-100))
        val size = pc.log.size
        pc.restart(); phone.restart(); exchange(pc, phone)
        assertEquals("nothing left to say", size, pc.log.size)
    }

    @Test fun aRemovalFromADeviceWhoseClockIsBehindStillHolds() = runBlocking {
        val (pc, phone) = guests()
        clock = 1_000_000
        pc.make(-100, "Mix", yt(1), yt(2))
        exchange(pc, phone)
        clock = 5_000
        phone.remove(-100, 1)
        exchange(pc, phone)
        assertEquals(listOf("yt2"), pc.titles(-100))
    }

    @Test fun aDeletedPlaylistGoesEverywhereButALostOneComesBack() = runBlocking {
        val (pc, phone) = guests()
        pc.make(-100, "Gone", yt(1)); pc.make(-200, "Lost", yt(2))
        exchange(pc, phone)
        pc.trash(-100)
        // A restored backup, a table emptied: nobody asked for that.
        pc.rows.remove(-200); pc.refs.remove(-200)
        exchange(pc, phone)
        assertNull(phone.rows[-100])
        assertEquals(listOf("yt2"), phone.titles(-200))
        assertEquals(listOf("yt2"), pc.titles(-200))
    }

    @Test fun onTheSameAccountOnlyTheSongsSoundCloudDoesNotHoldTravel() = runBlocking {
        val pc = Device("pc", 42); val phone = Device("phone", 42); pair(pc, phone)
        cloud[7] = "Mine" to mutableListOf(sc(1))
        pc.make(7, "Mine", sc(1), yt(2)); phone.make(7, "Mine")
        exchange(pc, phone)
        assertEquals(listOf("yt2"), phone.titles(7))
        assertNull("no second copy of a playlist the account shows", phone.rows[-7])
        phone.remove(7, 2)
        exchange(pc, phone)
        assertEquals(listOf("sc1"), pc.titles(7))
        assertEquals(1, cloud[7]!!.second.size)
    }

    private suspend fun signedInAndGuest(): Pair<Device, Device> {
        val pc = Device("pc", 42); val phone = Device("phone", 0); pair(pc, phone)
        cloud[7] = "Mine" to mutableListOf(sc(1), sc(2), sc(3))
        pc.make(7, "Mine", yt(9))
        exchange(pc, phone)
        return pc to phone
    }

    @Test fun aDeviceWithoutTheAccountGetsACopy() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        assertEquals("Mine", phone.rows[-7]?.title)
        assertEquals(listOf("sc1", "sc2", "sc3", "yt9"), phone.titles(-7))
        assertTrue(phone.sync.isCopy(-7))
        assertFalse("not sent back as another playlist", -7L in pc.rows)
    }

    @Test fun songsChangedInTheCopyAreChangedOnSoundCloud() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        phone.add(-7, sc(5)); phone.remove(-7, 2); phone.add(-7, yt(8))
        exchange(pc, phone)
        assertEquals(listOf(1L, 3L, 5L), cloud[7]!!.second.map { it.id })
        exchange(pc, phone)
        assertEquals(setOf("sc1", "sc3", "yt9", "sc5", "yt8"), phone.titles(-7).toSet())
        assertTrue("yt8" in pc.titles(7))
        // The website, then: taken out there, put back there.
        cloud[7]!!.second.removeAll { it.id == 1L }; clock += 3_600_000
        exchange(pc, phone)
        assertFalse("sc1" in phone.titles(-7))
        cloud[7]!!.second += sc(2); clock += 3_600_000
        exchange(pc, phone)
        assertTrue("sc2" in phone.titles(-7))
        assertEquals(listOf(3L, 5L, 2L), cloud[7]!!.second.map { it.id })
    }

    @Test fun withoutSoundCloudTheCopyKeepsItsEditsUntilTheyCanBeMade() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        cloudIsDown = true
        phone.add(-7, sc(5)); phone.remove(-7, 2)
        exchange(pc, phone)
        assertTrue("sc5" in phone.titles(-7)); assertFalse("sc2" in phone.titles(-7))
        assertEquals(3, cloud[7]!!.second.size)
        assertTrue("to be tried again", pc.sync.hasMoreToPublish()); assertFalse(phone.sync.hasMoreToPublish())
        cloudIsDown = false
        exchange(pc, phone)
        assertEquals(listOf(1L, 3L, 5L), cloud[7]!!.second.map { it.id })
        assertFalse(pc.sync.hasMoreToPublish())
    }

    @Test fun aPlaylistThatCouldNotBeReadYetIsStillToBeSent() = runBlocking {
        val pc = Device("pc", 42); val phone = Device("phone", 0); pair(pc, phone)
        cloud[7] = "New" to mutableListOf(sc(1)); pc.make(7, "New")
        cloudIsDown = true
        exchange(pc, phone)
        assertNull(phone.rows[-7]); assertTrue(pc.sync.hasMoreToPublish())
        cloudIsDown = false
        exchange(pc, phone)
        assertEquals(listOf("sc1"), phone.titles(-7)); assertFalse(pc.sync.hasMoreToPublish())
    }

    @Test fun deletingACopyLeavesTheAccountAlone() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        phone.trash(-7)
        exchange(pc, phone)
        assertTrue(7L in cloud); assertTrue(7L in pc.rows)
        assertNull("and it stays away", phone.rows[-7])
    }

    @Test fun deletingThePlaylistDeletesItsCopies() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        cloud.remove(7); pc.trash(7)
        exchange(pc, phone)
        assertNull(phone.rows[-7])
    }

    @Test fun signingInToTheAccountReplacesTheCopy() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        phone.account = null
        exchange(pc, phone)
        assertTrue("an account not known yet decides nothing", -7L in phone.rows)
        phone.account = 42; phone.make(7, "Mine")
        exchange(pc, phone)
        assertNull(phone.rows[-7])
        assertEquals(listOf("yt9"), phone.titles(7))
    }

    @Test fun aCopyThatOutlivesThePairingIsNotSentAsAPlaylistOfItsOwn() = runBlocking {
        val (pc, phone) = signedInAndGuest()
        phone.log.clear(); phone.device = "phone-2"; phone.seq = 0
        phone.sync.capture()
        assertTrue(phone.log.values.none { it.kind == SyncKinds.PLAYLIST })
        assertTrue(-7L in phone.rows)
        assertTrue(7L in pc.rows)
    }

    @Test fun aGuestPlaylistMovedToTheAccountLeavesTheOtherDevicesOnlyOnce() = runBlocking {
        val (pc, phone) = guests()
        pc.make(-100, "Mix", sc(1))
        exchange(pc, phone)
        pc.account = 42
        cloud[8] = "Mix" to mutableListOf(sc(1)); pc.make(8, "Mix", sc(1)); pc.rows.remove(-100); pc.refs.remove(-100)
        pc.sync.moved(-100, 8)
        exchange(pc, phone)
        assertEquals(setOf(-8L), phone.rows.keys)
        assertEquals(listOf("sc1"), phone.titles(-8))
        assertEquals(setOf(8L), pc.rows.keys)
    }

    @Test fun nothingIsWrittenBeforePairing() = runBlocking {
        val pc = Device("pc")
        pc.make(-100, "Mix"); pc.sync.capture(); pc.add(-100, yt(1)); pc.trash(-100)
        assertTrue(pc.log.isEmpty())
    }

    @Test fun aLongPlaylistIsSentInSmallParts() = runBlocking {
        val (pc, phone) = guests()
        pc.make(-100, "Long", *Array(500) { yt(it + 1L) })
        exchange(pc, phone)
        assertEquals(500, phone.titles(-100).size)
        assertTrue(pc.log.values.all { it.payload.length < 20_000 })
    }
}
