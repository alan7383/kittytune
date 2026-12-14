package com.alananasss.kittytune.data
import com.google.gson.JsonParser
import org.junit.Test
class BackupStructureTest {
    private fun root() = JsonParser.parseString("""{"version":1,"localTracks":[],"localPlaylists":[],"playlistRefs":[],"savedArtists":[],"history":[],"likedTracks":[],"achievements":{},"playerPrefs":{}}""").asJsonObject
    @Test fun acceptsEmptyLegacyBackup() { validateBackupStructure(root()) }
    @Test fun acceptsVersion2Backup() { val r=root();r.addProperty("version",2);validateBackupStructure(r) }
    @Test(expected=IllegalArgumentException::class) fun rejectsNullLateCollectionBeforeRestore() { val r=root();r.add("likedTracks",com.google.gson.JsonNull.INSTANCE);validateBackupStructure(r) }
    @Test(expected=IllegalArgumentException::class) fun rejectsMalformedRows() { val r=root();r.getAsJsonArray("playlistRefs").add(42);validateBackupStructure(r) }
    @Test(expected=IllegalArgumentException::class) fun rejectsUnknownVersion() { val r=root();r.addProperty("version",99);validateBackupStructure(r) }
}
