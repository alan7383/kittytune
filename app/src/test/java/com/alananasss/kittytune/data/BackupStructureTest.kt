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

    /** What a 3.3 release build wrote on Android: every field but the version, as a letter. */
    @Test fun renamedFieldsGetTheirNamesBack() {
        val names = listOf("timestamp", "localTracks", "localPlaylists", "playlistRefs", "savedArtists", "history", "likedTracks", "achievements", "playerPrefs", "listeningStats", "preferenceTypes", "folders", "itemMetas", "trims", "lyricsOffsets", "likedPlaylistIds")
        val maps = setOf("achievements", "playerPrefs", "preferenceTypes", "lyricsOffsets")
        fun file(count: Int) = com.google.gson.JsonObject().apply {
            names.take(count).forEachIndexed { i, name ->
                val letter = ('a' + i).toString()
                when (name) {
                    "timestamp" -> addProperty(letter, 5)
                    in maps -> add(letter, com.google.gson.JsonObject().apply { addProperty("from", name) })
                    else -> add(letter, com.google.gson.JsonArray())
                }
            }
        }
        for ((count, version) in listOf(16 to 2, 10 to 1)) {
            val named = withFieldNames(file(count))
            validateBackupStructure(named)
            org.junit.Assert.assertEquals(names.take(count).toSet() + "version", named.keySet())
            org.junit.Assert.assertEquals(version, named.get("version").asInt)
            for (name in maps.intersect(names.take(count).toSet())) org.junit.Assert.assertEquals(name, named.getAsJsonObject(name).get("from").asString)
        }
    }

    @Test fun otherFilesAreLeftAlone() {
        org.junit.Assert.assertEquals(root(), withFieldNames(root()))
        val unrelated = JsonParser.parseString("""{"a":1,"hello":[]}""").asJsonObject
        org.junit.Assert.assertSame(unrelated, withFieldNames(unrelated))
    }
}
