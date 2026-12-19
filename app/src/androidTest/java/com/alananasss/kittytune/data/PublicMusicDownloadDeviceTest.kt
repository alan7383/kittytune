package com.alananasss.kittytune.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlaylistTrackCrossRef
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class PublicMusicDownloadDeviceTest {
    private fun wave(context:Context):File {
        val b=ByteBuffer.allocate(204).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(196).put("WAVEfmt ".toByteArray()).putInt(16)
        b.putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(160)
        while(b.hasRemaining()) b.putShort(0)
        return File.createTempFile("migration-test-", ".wav", context.filesDir).apply { writeBytes(b.array()) }
    }

    @Test fun publicAudioRemainsInDownloadsAfterMetadataUpdates() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT>=29)
        val context=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(context,AppDatabase::class.java).build()
        val source=wave(context);var destination:String?=null
        try {
            destination=PublicMusicDownloads.store(context,source,"KittyTune migration test ${System.nanoTime()}.wav","audio/wav",null)
            assertEquals(fingerprint(source.inputStream()),fingerprint(PublicMusicDownloads.input(context,destination)))
            context.contentResolver.query(Uri.parse(destination),arrayOf(MediaStore.Audio.Media.RELATIVE_PATH,MediaStore.Audio.Media.IS_PENDING),null,null,null)!!.use {
                assertTrue(it.moveToFirst());assertEquals("Music/KittyTune/",it.getString(0));assertEquals(0,it.getInt(1))
            }
            val dao=db.downloadDao()
            dao.insertTrack(LocalTrack(42,"Song","Artist","cover",10,source.path,"",source="youtube"))
            assertEquals(1,dao.moveDownloadedAudioPath(42,source.path,destination))
            dao.updateTrackArtwork(42,"new cover");dao.updateTrackLoudness(42,-14f,-1f)
            dao.updateTrackDuration(42,20);dao.updateTrackMetadata(42,"New song","New artist",30,"last cover")
            val downloaded=dao.getAllTracksList().single()
            assertEquals(42L,downloaded.id);assertEquals("youtube",downloaded.source);assertEquals(destination,downloaded.localAudioPath)
            assertEquals(0,dao.moveDownloadedAudioPath(42,source.path,"stale"))
        } finally { destination?.let { PublicMusicDownloads.discard(context,it) };source.delete();db.close() }
    }

    @Test fun interruptedPublicationResumesWithoutLosingOriginalOrPlaylistMembership() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT>=29)
        val context=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(context,AppDatabase::class.java).build()
        val source=wave(context)
        val destination=PublicMusicDownloads.stage(context,"KittyTune resume test ${System.nanoTime()}.wav","audio/wav")
        try {
            val dao=db.downloadDao()
            dao.insertTrack(LocalTrack(84,"Song","Artist","cover",10,source.path,"",source="soundcloud"))
            dao.insertPlaylist(LocalPlaylist(-42,"Playlist","Artist","cover",1,isDownloaded=true))
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(-42,84))
            val expected=copyMediaVerified(source,{PublicMusicDownloads.output(context,destination)},{PublicMusicDownloads.input(context,destination)})
            val saved=Gson().toJson(DownloadMove(84,source.path,destination,expected))
            var clear=false
            suspend fun complete(failPublish:Boolean) = finishDownloadMove(Gson().fromJson(saved,DownloadMove::class.java),
                current={dao.getTrack(84)?.localAudioPath},commit={dao.moveDownloadedAudioPath(84,source.path,destination)==1},
                verify={fingerprint(PublicMusicDownloads.input(context,destination))==expected},
                publish={if(failPublish) error("simulated process death");PublicMusicDownloads.publish(context,destination)},
                deleteOriginal={assertTrue(source.delete())},discardCopy={PublicMusicDownloads.discard(context,destination)},clearJournal={clear=true},
            )
            try { complete(true);fail("must interrupt") } catch(_:IllegalStateException) {}
            assertTrue(source.exists());assertFalse(clear);assertEquals(destination,dao.getTrack(84)!!.localAudioPath)
            complete(false)
            assertFalse(source.exists());assertTrue(clear)
            assertEquals(84L,dao.getTracksForPlaylistSync(-42).single().id)
            assertEquals(expected,fingerprint(PublicMusicDownloads.input(context,destination)))
        } finally { PublicMusicDownloads.discard(context,destination);source.delete();db.close() }
    }

    @Test fun staleMaintenanceCannotClearMigratedFilesOrReplaceNewCovers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.downloadDao()
            val old = LocalTrack(42, "Song", "Artist", "", 10, "/old.mp3", "", downloadedAt = 123L)
            dao.insertTrack(old)
            val destination = "content://media/external/audio/media/456"
            assertEquals(1, dao.moveDownloadedAudioPath(42, old.localAudioPath, destination))
            dao.updateTrackArtwork(42, "https://example.com/new")
            assertEquals(0, dao.clearMissingDownload(42, old.localAudioPath, 123L, ""))
            assertEquals(0, dao.repairArtwork(42, "", "", "https://example.com/old"))
            assertEquals(destination, dao.getTrack(42)?.localAudioPath)
            assertEquals("https://example.com/new", dao.getTrack(42)?.artworkUrl)
            dao.insertTrack(old.copy(id = 43))
            assertEquals(1, dao.clearMissingDownload(43, old.localAudioPath, 123L, ""))
            assertEquals("", dao.getTrack(43)?.localAudioPath)
        } finally {
            db.close()
        }
    }
}
