package com.alananasss.kittytune

import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.TopResult
import com.alananasss.kittytune.domain.TopResultKind
import com.alananasss.kittytune.domain.TopResultRanker
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.TrackPublisherMetadata
import com.alananasss.kittytune.domain.User
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/**
 * Comprehensive verification for the multi-entity Top Result ("Meilleur résultat") ranking engine on Android.
 */
class TopResultRankerTest {

    private val smallerFirst = User(id = 1L, username = "Kai Angel", avatarUrl = null, followersCount = 39_000, trackCount = 180)
    private val biggerSecond = User(id = 2L, username = "Kai Angel", avatarUrl = null, followersCount = 95_000, trackCount = 40)

    private val daftPunk = User(id = 10L, username = "Daft Punk", avatarUrl = null, followersCount = 12_000_000, trackCount = 120, verified = true)
    private val theWeeknd = User(id = 11L, username = "The Weeknd", avatarUrl = null, followersCount = 85_000_000, trackCount = 240, verified = true)
    private val queen = User(id = 12L, username = "Queen", avatarUrl = null, followersCount = 50_000_000, trackCount = 300, verified = true)
    private val pnl = User(id = 13L, username = "PNL", avatarUrl = null, followersCount = 6_000_000, trackCount = 70, verified = true)
    private val asapRocky = User(id = 14L, username = "A\$AP Rocky", avatarUrl = null, followersCount = 18_000_000, trackCount = 90, verified = true)
    private val lpArtist = User(id = 15L, username = "LP", avatarUrl = null, followersCount = 3_500_000, trackCount = 80, verified = true)

    private fun track(
        id: Long,
        title: String,
        artist: User,
        albumTitle: String? = null,
        plays: Int = 0,
        likes: Int = 0,
        durationMs: Long = 210_000L,
        permalink: String? = null,
    ) = Track(
        id = id,
        title = title,
        artworkUrl = null,
        durationMs = durationMs,
        user = artist,
        playbackCount = plays,
        likesCount = likes,
        permalink = permalink,
        publisherMetadata = TrackPublisherMetadata(
            artist = artist.username,
            albumTitle = albumTitle,
        ),
    )

    private fun album(
        id: Long,
        title: String,
        artist: User,
        trackCount: Int = 12,
        likes: Int = 0,
        setType: String = "album",
        urn: String? = null,
    ) = Playlist(
        id = id,
        title = title,
        artworkUrl = null,
        calculatedArtworkUrl = null,
        trackCount = trackCount,
        user = artist,
        isAlbum = true,
        setType = setType,
        likesCount = likes,
        urn = urn,
    )

    private fun playlist(
        id: Long,
        title: String,
        creator: User,
        trackCount: Int = 50,
        likes: Int = 0,
        urn: String? = null,
    ) = Playlist(
        id = id,
        title = title,
        artworkUrl = null,
        calculatedArtworkUrl = null,
        trackCount = trackCount,
        user = creator,
        isAlbum = false,
        likesCount = likes,
        urn = urn,
    )

    @Test
    fun `the bigger audience wins over the account listed first with more uploads`() {
        val top = TopResultRanker.findTopArtist(listOf(smallerFirst, biggerSecond), "kai angel")
        assertEquals(biggerSecond.id, top?.id)
    }

    @Test
    fun `an account the listener keeps picking for the query comes first`() {
        val top = TopResultRanker.findTopArtist(listOf(smallerFirst, biggerSecond), "kai angel") { user ->
            if (user.id == smallerFirst.id) 2 else 0
        }
        assertEquals(smallerFirst.id, top?.id)
    }

    @Test
    fun `searching an artist name picks the artist over tracks, albums and fan playlists`() {
        val randomUser = User(id = 99L, username = "RandomListener", avatarUrl = null, followersCount = 40)
        val pentatonix = User(id = 98L, username = "Pentatonix", avatarUrl = null, followersCount = 1_500_000, verified = true)

        val result = TopResultRanker.findTopResult(
            query = "daft punk",
            artists = listOf(daftPunk),
            tracks = listOf(
                track(101L, "Get Lucky", daftPunk, albumTitle = "Random Access Memories", plays = 900_000_000),
                track(102L, "One More Time", daftPunk, albumTitle = "Discovery", plays = 700_000_000),
                track(103L, "Daft Punk", pentatonix, plays = 40_000_000),
                track(104L, "Instant Crush", daftPunk, albumTitle = "Random Access Memories", plays = 600_000_000),
            ),
            albums = listOf(album(201L, "Discovery", daftPunk, trackCount = 14)),
            playlists = listOf(playlist(301L, "Daft Punk", randomUser, trackCount = 25, likes = 120)),
        )

        val artistMatch = assertIs<TopResult.Artist>(result)
        assertEquals(daftPunk.id, artistMatch.user.id)
    }

    @Test
    fun `searching an artist works even on providers with zero follower or play counts`() {
        val daftNoStats = User(id = 10L, username = "Daft Punk", avatarUrl = null, followersCount = 0, trackCount = 0, verified = false)
        val randomCreator = User(id = 99L, username = "SomeUser", avatarUrl = null)

        val result = TopResultRanker.findTopResult(
            query = "Daft Punk",
            artists = listOf(daftNoStats),
            tracks = listOf(
                track(101L, "Get Lucky", daftNoStats, albumTitle = "Random Access Memories"),
                track(102L, "One More Time", daftNoStats, albumTitle = "Discovery"),
                track(103L, "Around the World", daftNoStats, albumTitle = "Homework"),
                track(104L, "Harder Better Faster Stronger", daftNoStats, albumTitle = "Discovery"),
            ),
            albums = listOf(album(201L, "Discovery", daftNoStats, trackCount = 14)),
            playlists = listOf(playlist(301L, "Daft Punk", randomCreator, trackCount = 20)),
        )

        val artistMatch = assertIs<TopResult.Artist>(result)
        assertEquals(daftNoStats.id, artistMatch.user.id)
    }

    @Test
    fun `stylized artist names and short names like LP and ASAP Rocky match accurately`() {
        val asapResult = TopResultRanker.findTopResult(
            query = "asap rocky",
            artists = listOf(asapRocky),
            tracks = listOf(track(1L, "Praise The Lord", asapRocky, plays = 800_000_000)),
        )
        assertIs<TopResult.Artist>(asapResult)
        assertEquals(asapRocky.id, asapResult.user.id)

        val lpResult = TopResultRanker.findTopResult(
            query = "LP",
            artists = listOf(lpArtist),
            tracks = listOf(track(2L, "Lost on You", lpArtist, plays = 600_000_000)),
            albums = listOf(album(3L, "Lost on You", lpArtist, trackCount = 10)),
        )
        assertIs<TopResult.Artist>(lpResult)
        assertEquals(lpArtist.id, lpResult.user.id)
    }

    @Test
    fun `reupload or archive artist account loses to the real artist`() {
        val archiveAccount = User(id = 50L, username = "Kai Angel Archive", avatarUrl = null, followersCount = 120_000, trackCount = 300)
        val realArtist = User(id = 51L, username = "Kai Angel", avatarUrl = null, followersCount = 95_000, trackCount = 40)

        val result = TopResultRanker.findTopResult(
            query = "kai angel",
            artists = listOf(archiveAccount, realArtist),
        )
        val artistMatch = assertIs<TopResult.Artist>(result)
        assertEquals(realArtist.id, artistMatch.user.id)
    }

    @Test
    fun `searching a track title alone picks the track over a fake fan account and single release`() {
        val fakeUser = User(id = 500L, username = "Blinding Lights", avatarUrl = null, followersCount = 35, trackCount = 2)
        val blindingTrack = track(1L, "Blinding Lights", theWeeknd, albumTitle = "After Hours", plays = 1_500_000_000)
        val blindingRemix = track(2L, "Blinding Lights (Remix)", theWeeknd, plays = 50_000_000)
        val blindingSingle = album(3L, "Blinding Lights", theWeeknd, trackCount = 1, setType = "single")
        val fanPlaylist = playlist(4L, "Blinding Lights", fakeUser, trackCount = 15, likes = 8)

        val result = TopResultRanker.findTopResult(
            query = "blinding lights",
            artists = listOf(fakeUser, theWeeknd),
            tracks = listOf(blindingTrack, blindingRemix),
            albums = listOf(blindingSingle),
            playlists = listOf(fanPlaylist),
        )

        val trackMatch = assertIs<TopResult.TrackMatch>(result)
        assertEquals(blindingTrack.id, trackMatch.track.id)
    }

    @Test
    fun `searching artist plus track title picks that track instead of the artist`() {
        val getLucky = track(101L, "Get Lucky (feat. Pharrell Williams)", daftPunk, albumTitle = "Random Access Memories", plays = 900_000_000)
        val oneMoreTime = track(102L, "One More Time", daftPunk, albumTitle = "Discovery", plays = 700_000_000)

        val result = TopResultRanker.findTopResult(
            query = "daft punk get lucky",
            artists = listOf(daftPunk),
            tracks = listOf(oneMoreTime, getLucky),
            albums = listOf(album(201L, "Random Access Memories", daftPunk, trackCount = 13)),
        )

        val trackMatch = assertIs<TopResult.TrackMatch>(result)
        assertEquals(getLucky.id, trackMatch.track.id)
    }

    @Test
    fun `searching track title plus artist in reversed order picks the track`() {
        val auDd = track(105L, "Au DD", pnl, albumTitle = "Deux Frères", plays = 350_000_000)

        val result = TopResultRanker.findTopResult(
            query = "au dd pnl",
            artists = listOf(pnl),
            tracks = listOf(auDd),
            albums = listOf(album(205L, "Deux Frères", pnl, trackCount = 16)),
        )

        val trackMatch = assertIs<TopResult.TrackMatch>(result)
        assertEquals(auDd.id, trackMatch.track.id)
    }

    @Test
    fun `soundcloud artist dash title track matches title search without stealing artist search`() {
        val uploader = User(id = 400L, username = "repost_channel", avatarUrl = null, followersCount = 10_000)
        val scTrack = track(401L, "Daft Punk - Instant Crush (Official Audio)", uploader, plays = 5_000_000)

        val trackSearch = TopResultRanker.findTopResult(
            query = "instant crush",
            artists = listOf(daftPunk),
            tracks = listOf(scTrack),
        )
        assertEquals(scTrack.id, assertIs<TopResult.TrackMatch>(trackSearch).track.id)

        val artistSearch = TopResultRanker.findTopResult(
            query = "daft punk",
            artists = listOf(daftPunk),
            tracks = listOf(scTrack),
        )
        assertEquals(daftPunk.id, assertIs<TopResult.Artist>(artistSearch).user.id)
    }

    @Test
    fun `original track beats unrequested slowed or sped up version, unless user asks for it`() {
        val original = track(1L, "Blinding Lights", theWeeknd, plays = 200_000)
        val slowed = track(2L, "Blinding Lights (Slowed + Reverb)", theWeeknd, plays = 500_000)

        val normalSearch = TopResultRanker.findTopResult(
            query = "blinding lights",
            tracks = listOf(slowed, original),
        )
        assertEquals(original.id, assertIs<TopResult.TrackMatch>(normalSearch).track.id)

        val slowedSearch = TopResultRanker.findTopResult(
            query = "blinding lights slowed",
            tracks = listOf(original, slowed),
        )
        assertEquals(slowed.id, assertIs<TopResult.TrackMatch>(slowedSearch).track.id)
    }

    @Test
    fun `track search tolerates spelling typos`() {
        val bohemian = track(1L, "Bohemian Rhapsody - Remastered 2011", queen, plays = 2_000_000_000)

        val result = TopResultRanker.findTopResult(
            query = "bohemian rapsody",
            artists = listOf(queen),
            tracks = listOf(bohemian),
        )
        assertEquals(bohemian.id, assertIs<TopResult.TrackMatch>(result).track.id)
    }

    @Test
    fun `searching an album title picks the album over tracks from that album`() {
        val ram = album(201L, "Random Access Memories", daftPunk, trackCount = 13, likes = 250_000)
        val tracksFromAlbum = listOf(
            track(1L, "Give Life Back to Music", daftPunk, albumTitle = "Random Access Memories", plays = 300_000_000),
            track(2L, "Get Lucky", daftPunk, albumTitle = "Random Access Memories", plays = 900_000_000),
            track(3L, "Instant Crush", daftPunk, albumTitle = "Random Access Memories", plays = 600_000_000),
            track(4L, "Lose Yourself to Dance", daftPunk, albumTitle = "Random Access Memories", plays = 400_000_000),
        )

        val result = TopResultRanker.findTopResult(
            query = "random access memories",
            artists = listOf(daftPunk),
            tracks = tracksFromAlbum,
            albums = listOf(ram),
        )

        val albumMatch = assertIs<TopResult.Album>(result)
        assertEquals(ram.id, albumMatch.playlist.id)
    }

    @Test
    fun `searching artist plus album picks the album even on Spotify where Playlist user carries year subtitle`() {
        val spotifySubtitleUser = User(id = 10L, username = "2001 • Album", avatarUrl = null)
        val discovery = Playlist(
            id = 202L,
            title = "Discovery",
            artworkUrl = null,
            calculatedArtworkUrl = null,
            trackCount = 14,
            user = spotifySubtitleUser,
            isAlbum = true,
            urn = "spotify:album:2noRn2Aes5aoNVsU6iWThc",
        )

        val result = TopResultRanker.findTopResult(
            query = "daft punk discovery",
            artists = listOf(daftPunk),
            tracks = listOf(
                track(1L, "One More Time", daftPunk, albumTitle = "Discovery", plays = 700_000_000),
                track(2L, "Aerodynamic", daftPunk, albumTitle = "Discovery", plays = 200_000_000),
            ),
            albums = listOf(discovery),
            albumArtistResolver = { if (it.id == discovery.id) "Daft Punk" else it.user?.username },
        )

        val albumMatch = assertIs<TopResult.Album>(result)
        assertEquals(discovery.id, albumMatch.playlist.id)
        assertEquals("Daft Punk", albumMatch.artistName)
    }

    @Test
    fun `explicit album keyword overrides title-track ambiguity in French and English`() {
        val starboyTrack = track(1L, "Starboy", theWeeknd, albumTitle = "Starboy", plays = 2_000_000_000)
        val starboyAlbum = album(2L, "Starboy", theWeeknd, trackCount = 18, likes = 300_000)

        val albumQuery = TopResultRanker.findTopResult(
            query = "starboy album",
            artists = listOf(theWeeknd),
            tracks = listOf(starboyTrack),
            albums = listOf(starboyAlbum),
        )
        assertEquals(TopResultKind.ALBUM, albumQuery?.kind)
        assertEquals(starboyAlbum.id, assertIs<TopResult.Album>(albumQuery).playlist.id)

        val songQuery = TopResultRanker.findTopResult(
            query = "chanson starboy",
            artists = listOf(theWeeknd),
            tracks = listOf(starboyTrack),
            albums = listOf(starboyAlbum),
        )
        assertEquals(TopResultKind.TRACK, songQuery?.kind)
        assertEquals(starboyTrack.id, assertIs<TopResult.TrackMatch>(songQuery).track.id)
    }

    @Test
    fun `soundcloud album returned inside playlists list is classified as Album`() {
        val deuxFreres = album(300L, "Deux Frères", pnl, trackCount = 16, likes = 180_000)

        val result = TopResultRanker.findTopResult(
            query = "deux freres",
            artists = listOf(pnl),
            tracks = listOf(track(1L, "Au DD", pnl, albumTitle = "Deux Frères", plays = 100_000_000)),
            playlists = listOf(deuxFreres),
        )

        val albumMatch = assertIs<TopResult.Album>(result)
        assertEquals(deuxFreres.id, albumMatch.playlist.id)
    }

    @Test
    fun `searching an editorial playlist like Top 50 France picks the playlist`() {
        val spotifyCurator = User(id = 777L, username = "Spotify", avatarUrl = null, verified = true)
        val top50 = playlist(
            id = 601L,
            title = "Top 50 - France",
            creator = spotifyCurator,
            trackCount = 50,
            likes = 2_400_000,
            urn = "spotify:playlist:37i9dQZEVXbIPW4FssbupI",
        )

        val result = TopResultRanker.findTopResult(
            query = "top 50 france",
            artists = listOf(User(id = 700L, username = "France", avatarUrl = null, followersCount = 1_000)),
            tracks = listOf(track(701L, "France Anthem", User(700L, "France", null), plays = 10_000)),
            playlists = listOf(top50),
        )

        val plMatch = assertIs<TopResult.PlaylistMatch>(result)
        assertEquals(top50.id, plMatch.playlist.id)
    }

    @Test
    fun `explicit playlist keyword picks an artist playlist over the artist`() {
        val spotifyCurator = User(id = 777L, username = "Spotify", avatarUrl = null, verified = true)
        val thisIsDaftPunk = playlist(
            id = 602L,
            title = "This Is Daft Punk",
            creator = spotifyCurator,
            trackCount = 45,
            likes = 1_200_000,
            urn = "spotify:playlist:37i9dQZF1DZ06evO2iBPiw",
        )

        val result = TopResultRanker.findTopResult(
            query = "daft punk playlist",
            artists = listOf(daftPunk),
            tracks = listOf(track(1L, "Get Lucky", daftPunk, plays = 900_000_000)),
            playlists = listOf(thisIsDaftPunk),
        )

        val plMatch = assertIs<TopResult.PlaylistMatch>(result)
        assertEquals(thisIsDaftPunk.id, plMatch.playlist.id)
    }

    @Test
    fun `mood and activity queries like lofi chill study pick playlists`() {
        val curator = User(id = 778L, username = "Lofi Girl", avatarUrl = null, verified = true, followersCount = 8_000_000)
        val studyPlaylist = playlist(
            id = 603L,
            title = "Lofi Chill Study Beats",
            creator = curator,
            trackCount = 120,
            likes = 950_000,
        )
        val singleTrack = track(702L, "Chill Study", curator, plays = 50_000)

        val result = TopResultRanker.findTopResult(
            query = "lofi chill study",
            artists = listOf(curator),
            tracks = listOf(singleTrack),
            playlists = listOf(studyPlaylist),
        )

        val plMatch = assertIs<TopResult.PlaylistMatch>(result)
        assertEquals(studyPlaylist.id, plMatch.playlist.id)
    }

    @Test
    fun `listener picks work for albums and tracks as well as artists`() {
        val starboyTrack = track(1L, "Starboy", theWeeknd, albumTitle = "Starboy", plays = 500_000_000)
        val starboyAlbum = album(2L, "Starboy", theWeeknd, trackCount = 18, likes = 150_000)
        val albumPickKey = TopResultRanker.pickKeyForPlaylist(starboyAlbum, isAlbum = true)

        val result = TopResultRanker.findTopResult(
            query = "starboy",
            artists = listOf(theWeeknd),
            tracks = listOf(starboyTrack),
            albums = listOf(starboyAlbum),
            timesPicked = { key -> if (key == albumPickKey) 2 else 0 },
        )

        val albumMatch = assertIs<TopResult.Album>(result)
        assertEquals(starboyAlbum.id, albumMatch.playlist.id)
    }

    @Test
    fun `provider top result URI breaks close ties cleanly`() {
        val trackA = track(1L, "Mirage", User(1L, "Alpha", null), permalink = "spTrack1")
        val albumA = album(2L, "Mirage", User(2L, "Beta", null), trackCount = 10, urn = "spotify:album:spAlbum2")

        val result = TopResultRanker.findTopResult(
            query = "mirage",
            tracks = listOf(trackA),
            albums = listOf(albumA),
            providerTopUris = listOf("spotify:album:spAlbum2"),
        )

        assertNotNull(result)
        assertEquals(TopResultKind.ALBUM, result.kind)
    }

    @Test
    fun `selectSearchAlbums excludes playlists and prioritizes searched artist albums`() {
        val otherArtist = User(id = 99L, username = "Tribute Band", avatarUrl = null)
        val tributeAlbum = album(100L, "Daft Punk Tribute", otherArtist, trackCount = 10)
        val discovery = album(101L, "Discovery", daftPunk, trackCount = 14)
        val singleOnly = album(102L, "One More Time", daftPunk, trackCount = 1, setType = "single")
        val fanPlaylist = Playlist(
            id = 103L,
            title = "Best of Daft Punk",
            artworkUrl = null,
            calculatedArtworkUrl = null,
            trackCount = 30,
            user = otherArtist,
            isAlbum = false,
        )

        val selected = TopResultRanker.selectSearchAlbums(
            albums = listOf(tributeAlbum, discovery, singleOnly),
            extraPlaylists = listOf(fanPlaylist),
            preferFullAlbums = true,
            artistHint = daftPunk,
        )

        assertEquals(listOf(101L, 100L), selected.map { it.id })

        val nonAlbums = TopResultRanker.filterNonAlbumPlaylists(
            playlists = listOf(fanPlaylist, discovery),
            excludedAlbums = selected,
        )
        assertEquals(listOf(103L), nonAlbums.map { it.id })
    }

    @Test
    fun `filterArtistSearchTracks excludes album tracks when searching an artist but keeps standalone tracks`() {
        val embeddedTrack = track(201L, "Aerodynamic", daftPunk)
        val discovery = album(300L, "Discovery", daftPunk, trackCount = 14, urn = "spotify:album:disc300")
            .copy(tracks = listOf(embeddedTrack))

        val byEmbeddedId = track(201L, "Aerodynamic", daftPunk)
        val byAlbumId = Track(
            id = 202L,
            title = "One More Time",
            artworkUrl = null,
            durationMs = 320_000L,
            user = daftPunk,
            publisherMetadata = TrackPublisherMetadata(artist = "Daft Punk", albumId = "disc300"),
        )
        val byAlbumTitle = track(203L, "Harder, Better, Faster, Stronger", daftPunk, albumTitle = "Discovery")
        val byOtherAlbumTitle = track(204L, "Around the World", daftPunk, albumTitle = "Homework")
        val selfTitledSingle = track(205L, "Horizon", daftPunk, albumTitle = "Horizon")
        val looseTrack = track(206L, "Unreleased Demo", daftPunk, albumTitle = null)

        val allTracks = listOf(byEmbeddedId, byAlbumId, byAlbumTitle, byOtherAlbumTitle, selfTitledSingle, looseTrack)

        val filteredForArtist = TopResultRanker.filterArtistSearchTracks(
            tracks = allTracks,
            albums = listOf(discovery),
            isArtistSearch = true,
        )
        assertEquals(listOf(205L, 206L), filteredForArtist.map { it.id })

        val untouchedForTrackSearch = TopResultRanker.filterArtistSearchTracks(
            tracks = allTracks,
            albums = listOf(discovery),
            isArtistSearch = false,
        )
        assertEquals(allTracks.map { it.id }, untouchedForTrackSearch.map { it.id })
    }
}
