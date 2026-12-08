package com.alananasss.kittytune.domain

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Entity type selected as the "Top Result" ("Meilleur résultat") for a search query.
 */
enum class TopResultKind {
    ARTIST,
    TRACK,
    ALBUM,
    PLAYLIST,
}

/**
 * The winning Top Match across all searchable entity types.
 */
sealed interface TopResult {
    val kind: TopResultKind
    val score: Double
    val pickKey: String

    data class Artist(
        val user: User,
        override val score: Double,
    ) : TopResult {
        override val kind: TopResultKind = TopResultKind.ARTIST
        override val pickKey: String get() = TopResultRanker.pickKeyForArtist(user)
    }

    data class TrackMatch(
        val track: Track,
        override val score: Double,
    ) : TopResult {
        override val kind: TopResultKind = TopResultKind.TRACK
        override val pickKey: String get() = TopResultRanker.pickKeyForTrack(track)
    }

    data class Album(
        val playlist: Playlist,
        override val score: Double,
        val artistName: String? = null,
    ) : TopResult {
        override val kind: TopResultKind = TopResultKind.ALBUM
        override val pickKey: String get() = TopResultRanker.pickKeyForPlaylist(playlist, isAlbum = true)
    }

    data class PlaylistMatch(
        val playlist: Playlist,
        override val score: Double,
    ) : TopResult {
        override val kind: TopResultKind = TopResultKind.PLAYLIST
        override val pickKey: String get() = TopResultRanker.pickKeyForPlaylist(playlist, isAlbum = false)
    }
}

/**
 * Multi-entity, intent-aware ranking engine for selecting the Top Result ("Meilleur résultat")
 * across artists, tracks, albums, and playlists.
 *
 * Key signals combined on a unified score scale:
 * 1. Query intent analysis (explicit EN/FR/international cues like "album", "playlist", "song",
 *    "remix", "slowed", mood/activity phrases, plus cleaned core query).
 * 2. Linguistic & musical text matching (accent folding, stylized artist normalization such as
 *    A$AP / P!nk / contractions, SoundCloud "Artist - Title" parsing, parenthetical decoration
 *    stripping, compound "Artist + Title" / "Artist + Album" joint coverage, and typo-tolerant
 *    Damerau-Levenshtein fuzzy similarity).
 * 3. Cross-result corpus consensus (do most returned tracks belong to this artist? Do multiple
 *    tracks belong to this album? Do multiple versions share this track title?). This disambiguates
 *    accurately even on providers without follower/play counts (Tidal, Qobuz, Spotify search).
 * 4. Single-vs-track & self-titled disambiguation, official/editorial curator detection, and
 *    filtering of unrequested fan/reupload/cover/sped-up/type-beat derivatives.
 * 5. Authenticity, audience popularity (logarithmic), and listener pick memory across all kinds.
 */
object TopResultRanker {

    private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{Nd}]+")
    private val MULTI_SPACE = Regex("\\s+")
    private val DASH_SPLIT = Regex("\\s+[-–—|]\\s+")
    private val BRACKET_GROUP = Regex("[(\\[{]([^()\\[\\]{}]*)[)\\]}]")
    private val INLINE_FEAT = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|featuring|with)\\s+.+$")
    private val TRAILING_EDITION = Regex(
        "(?i)\\s*[-–—]\\s*(?:\\d{4}\\s+)?(?:remaster(?:ed)?|official\\s+(?:audio|video|music\\s+video|lyric\\s+video|visualizer)|radio\\s+edit|single\\s+version|album\\s+version|original\\s+mix|explicit|clean|bonus\\s+track.*|from\\s+.+)$"
    )

    private val STOP_TOKENS = setOf(
        "the", "a", "an", "of", "and", "or", "in", "on", "to", "for", "by",
        "le", "la", "les", "un", "une", "des", "du", "de", "d", "et", "ou", "au", "aux", "en", "pour", "par",
        "feat", "ft", "featuring", "with", "avec", "x", "vs",
    )

    private val DECORATION_NOISE_WORDS = setOf(
        "official", "audio", "video", "music", "lyric", "lyrics", "paroles", "visualizer",
        "hq", "hd", "4k", "explicit", "clean", "remaster", "remastered", "anniversary",
        "edition", "expanded", "bonus", "mono", "stereo", "feat", "ft", "featuring",
        "prod", "radio", "single", "album", "version", "original", "clip", "officiel",
        "officielle", "complete", "full",
    )

    private val ALBUM_META_WORDS = setOf(
        "album", "albums", "mixtape", "soundtrack", "discography", "discographie", "альбом",
    )
    private val ALBUM_SHORT_META_WORDS = setOf("lp", "ep", "ost")
    private val ALBUM_PHRASES = listOf("full album", "bande originale", "album complet", "deluxe edition")

    private val PLAYLIST_META_WORDS = setOf("playlist", "playlists", "плейлист")
    private val PLAYLIST_STRONG_WORDS = setOf(
        "mix", "megamix", "compilation", "radio", "essentials",
    )
    private val PLAYLIST_STRONG_PHRASES = listOf(
        "best of", "this is", "top 50", "top 100", "top 40", "top 20", "top 10",
        "top hits", "today s top hits", "todays top hits", "dj set", "all out",
    )
    private val PLAYLIST_MOOD_WORDS = setOf(
        "workout", "gym", "fitness", "running", "sport", "study", "focus", "concentration",
        "sleep", "dormir", "chill", "lofi", "vibes", "gaming", "party", "soiree",
        "driving", "voiture", "relax", "detente", "ambiance", "motivation", "meditation",
        "yoga", "throwback", "classics", "beats", "phonk",
    )
    private val PLAYLIST_MOOD_PHRASES = listOf(
        "road trip", "night drive", "lo fi", "sad songs", "happy hits", "summer hits",
        "rap fr", "french rap", "musique pour", "chill beats", "study beats", "hits 202",
    )

    private val TRACK_META_WORDS = setOf(
        "song", "songs", "track", "tracks", "titre", "titres", "chanson", "chansons",
        "morceau", "morceaux", "lyrics", "paroles", "audio", "mp3", "песня", "трек",
    )

    private val ARTIST_META_WORDS = setOf(
        "artist", "artiste", "singer", "chanteur", "chanteuse", "rapper", "rappeur",
        "rappeuse", "band", "groupe", "producer", "producteur", "артист", "исполнитель",
    )

    private val SEVERE_VARIANT_TOKENS = setOf(
        "slowed", "nightcore", "reverb", "karaoke", "tribute", "ringtone", "8d",
        "snippet", "teaser", "reaction", "loop", "parody",
    )
    private val SEVERE_VARIANT_PHRASES = listOf(
        "sped up", "speed up", "type beat", "1 hour", "10 hours", "slowed reverb", "bass boosted",
    )
    private val MILD_VARIANT_TOKENS = setOf(
        "remix", "rmx", "instrumental", "acoustic", "acoustique", "live", "unplugged",
        "cover", "freestyle", "bootleg", "mashup", "demo", "edit", "vip", "dub", "deluxe",
    )

    private val ARTIST_SPAM_TOKENS = setOf(
        "archive", "archives", "reupload", "reuploads", "fanpage", "lyrics",
        "daily", "updates", "leaks", "unreleased", "tribute", "karaoke", "beats", "covers",
    )
    private val ARTIST_SPAM_PHRASES = listOf("type beat", "fan page", "fan account", "slowed reverb")

    private val OFFICIAL_CURATORS = setOf(
        "spotify", "deezer", "tidal", "qobuz", "soundcloud", "apple music",
        "youtube music", "editorial", "deezer editorial", "tidal editorial",
    )

    private const val PICK_BONUS = 240.0
    private const val MAX_COUNTED_PICKS = 3

    fun pickKeyForArtist(user: User): String {
        val stable = user.urn?.takeIf { it.isNotBlank() } ?: user.id.toString()
        return "artist:$stable"
    }

    fun pickKeyForTrack(track: Track): String {
        val stable = track.permalink?.takeIf { it.isNotBlank() } ?: track.id.toString()
        return "track:$stable"
    }

    fun pickKeyForPlaylist(playlist: Playlist, isAlbum: Boolean = playlist.isRealAlbum): String {
        val prefix = if (isAlbum) "album" else "playlist"
        val stable = playlist.urn?.takeIf { it.isNotBlank() } ?: playlist.id.toString()
        return "$prefix:$stable"
    }

    /**
     * Finds the single best Top Result across artists, tracks, albums, and playlists.
     *
     * SoundCloud returns both albums and playlists in a single list; any entry in [playlists]
     * with `isRealAlbum == true` is automatically classified and scored as a [TopResult.Album].
     */
    fun findTopResult(
        query: String,
        artists: List<User> = emptyList(),
        tracks: List<Track> = emptyList(),
        albums: List<Playlist> = emptyList(),
        playlists: List<Playlist> = emptyList(),
        albumArtistResolver: (Playlist) -> String? = { it.user?.username },
        providerTopUris: List<String> = emptyList(),
        timesPicked: (String) -> Int = { 0 },
    ): TopResult? {
        val q = analyzeQuery(query)
        if (q.normalized.isEmpty()) return null

        val combinedAlbums = ArrayList<Playlist>(albums.size + 4)
        val combinedPlaylists = ArrayList<Playlist>(playlists.size)
        val seenAlbumKeys = HashSet<String>()
        val seenPlaylistKeys = HashSet<String>()

        fun dedupKey(p: Playlist): String =
            p.urn?.takeIf { it.isNotBlank() }
                ?: p.permalinkUrl?.takeIf { it.isNotBlank() }
                ?: "${p.id}:${p.title.orEmpty()}"

        albums.forEach { album ->
            if (seenAlbumKeys.add(dedupKey(album))) combinedAlbums.add(album)
        }
        playlists.forEach { pl ->
            if (pl.isRealAlbum) {
                if (seenAlbumKeys.add(dedupKey(pl))) combinedAlbums.add(pl)
            } else {
                if (seenPlaylistKeys.add(dedupKey(pl))) combinedPlaylists.add(pl)
            }
        }

        if (artists.isEmpty() && tracks.isEmpty() && combinedAlbums.isEmpty() && combinedPlaylists.isEmpty()) {
            return null
        }

        val providerTopIndex = HashMap<String, Int>()
        providerTopUris.forEachIndexed { idx, uri ->
            val normUri = uri.trim().lowercase()
            if (normUri.isNotEmpty() && normUri !in providerTopIndex) {
                providerTopIndex[normUri] = idx
            }
        }

        val corpus = buildCorpusContext(
            artists = artists,
            tracks = tracks,
            albums = combinedAlbums,
            albumArtistResolver = albumArtistResolver,
        )

        var best: TopResult? = null

        artists.take(25).forEachIndexed { index, user ->
            val picks = max(
                timesPicked(pickKeyForArtist(user)),
                if (user.id != 0L) timesPicked(user.id.toString()) else 0,
            )
            val providerRank = lookupProviderRank(providerTopIndex, user.urn, user.permalinkUrl)
            val score = scoreArtistInternal(
                user = user,
                q = q,
                index = index,
                timesPicked = picks,
                corpus = corpus,
                providerRank = providerRank,
            )
            if (score > 0.0 && (best == null || score > best.score)) {
                best = TopResult.Artist(user = user, score = score)
            }
        }

        tracks.take(25).forEachIndexed { index, track ->
            val picks = timesPicked(pickKeyForTrack(track))
            val providerRank = lookupProviderRank(
                providerTopIndex,
                track.permalink?.takeIf { it.contains(":") },
                track.permalinkUrl,
                track.permalink?.takeIf { track.source == "spotify" && !it.contains(":") }?.let { "spotify:track:$it" },
            )
            val score = scoreTrackInternal(
                track = track,
                q = q,
                index = index,
                timesPicked = picks,
                corpus = corpus,
                providerRank = providerRank,
            )
            if (score > 0.0 && (best == null || score > best.score)) {
                best = TopResult.TrackMatch(track = track, score = score)
            }
        }

        combinedAlbums.take(20).forEachIndexed { index, album ->
            val picks = timesPicked(pickKeyForPlaylist(album, isAlbum = true))
            val providerRank = lookupProviderRank(providerTopIndex, album.urn, album.permalinkUrl)
            val artistName = albumArtistResolver(album)?.takeIf { it.isNotBlank() }
                ?: album.user?.username?.takeIf { it.isNotBlank() && !looksLikeReleaseSubtitle(it) }
            val score = scoreAlbumInternal(
                album = album,
                artistName = artistName,
                q = q,
                index = index,
                timesPicked = picks,
                corpus = corpus,
                providerRank = providerRank,
            )
            if (score > 0.0 && (best == null || score > best.score)) {
                best = TopResult.Album(playlist = album, score = score, artistName = artistName)
            }
        }

        combinedPlaylists.take(20).forEachIndexed { index, playlist ->
            val picks = timesPicked(pickKeyForPlaylist(playlist, isAlbum = false))
            val providerRank = lookupProviderRank(providerTopIndex, playlist.urn, playlist.permalinkUrl)
            val score = scorePlaylistInternal(
                playlist = playlist,
                q = q,
                index = index,
                timesPicked = picks,
                corpus = corpus,
                providerRank = providerRank,
            )
            if (score > 0.0 && (best == null || score > best.score)) {
                best = TopResult.PlaylistMatch(playlist = playlist, score = score)
            }
        }

        return best
    }

    /** Backward-compatible artist scoring helper. */
    fun scoreArtist(user: User, query: String, index: Int = 0, timesPicked: Int = 0): Double {
        val q = analyzeQuery(query)
        if (q.normalized.isEmpty()) return 0.0
        return scoreArtistInternal(
            user = user,
            q = q,
            index = index,
            timesPicked = timesPicked,
            corpus = EMPTY_CORPUS,
            providerRank = null,
        )
    }

    /** Backward-compatible top-artist selector. */
    fun findTopArtist(artists: List<User>, query: String, timesPicked: (User) -> Int = { 0 }): User? {
        if (artists.isEmpty()) return null
        val q = analyzeQuery(query)
        if (q.normalized.isEmpty()) return null
        return artists.mapIndexed { index, user ->
            user to scoreArtistInternal(
                user = user,
                q = q,
                index = index,
                timesPicked = timesPicked(user),
                corpus = EMPTY_CORPUS,
                providerRank = null,
            )
        }.maxByOrNull { it.second }?.first
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Query Analysis & Intent Detection
    // ────────────────────────────────────────────────────────────────────────

    private data class QueryVariant(
        val normalized: String,
        val compact: String,
        val tokens: List<String>,
        val significantTokens: List<String>,
    )

    private data class QueryAnalysis(
        val raw: String,
        val normalized: String,
        val full: QueryVariant,
        val core: QueryVariant,
        val explicitKind: TopResultKind?,
        val artistBoost: Double,
        val trackBoost: Double,
        val albumBoost: Double,
        val playlistBoost: Double,
        val hasPlaylistMood: Boolean,
        val requestedModifiers: Set<String>,
    ) {
        val variants: List<QueryVariant>
            get() = if (core.normalized.isNotEmpty() && core.normalized != full.normalized) {
                listOf(full, core)
            } else {
                listOf(full)
            }
    }

    private fun buildVariant(norm: String): QueryVariant {
        val tokens = if (norm.isEmpty()) emptyList() else norm.split(' ').filter { it.isNotEmpty() }
        val sig = tokens.filter { it !in STOP_TOKENS && it.length >= 2 }
        return QueryVariant(
            normalized = norm,
            compact = norm.replace(" ", ""),
            tokens = tokens,
            significantTokens = sig.ifEmpty { tokens },
        )
    }

    private fun analyzeQuery(raw: String): QueryAnalysis {
        val norm = normalize(raw)
        val full = buildVariant(norm)
        if (norm.isEmpty()) {
            return QueryAnalysis(
                raw = raw,
                normalized = "",
                full = full,
                core = full,
                explicitKind = null,
                artistBoost = 0.0,
                trackBoost = 0.0,
                albumBoost = 0.0,
                playlistBoost = 0.0,
                hasPlaylistMood = false,
                requestedModifiers = emptySet(),
            )
        }

        val tokenSet = full.tokens.toSet()
        val multiWord = full.tokens.size >= 2

        val requestedModifiers = HashSet<String>()
        for (t in full.tokens) {
            if (t in SEVERE_VARIANT_TOKENS || t in MILD_VARIANT_TOKENS) requestedModifiers.add(t)
        }
        for (p in SEVERE_VARIANT_PHRASES) {
            if (containsPhrase(norm, p)) requestedModifiers.add(p)
        }

        val hasAlbumExplicit =
            tokenSet.any { it in ALBUM_META_WORDS } ||
                (multiWord && tokenSet.any { it in ALBUM_SHORT_META_WORDS }) ||
                ALBUM_PHRASES.any { containsPhrase(norm, it) }

        val hasPlaylistMeta = tokenSet.any { it in PLAYLIST_META_WORDS }
        val hasPlaylistStrong =
            hasPlaylistMeta ||
                PLAYLIST_STRONG_PHRASES.any { containsPhrase(norm, it) } ||
                (multiWord && tokenSet.any { it in PLAYLIST_STRONG_WORDS })

        val moodWordMatches = full.tokens.count { it in PLAYLIST_MOOD_WORDS }
        val moodPhraseMatch = PLAYLIST_MOOD_PHRASES.any { containsPhrase(norm, it) }
        val hasPlaylistMood =
            hasPlaylistStrong || moodPhraseMatch || moodWordMatches >= 2 || (multiWord && moodWordMatches >= 1)

        val hasTrackMeta = tokenSet.any { it in TRACK_META_WORDS }
        val hasTrackVariant = requestedModifiers.any { it != "deluxe" }
        val hasArtistMeta = tokenSet.any { it in ARTIST_META_WORDS }

        var explicitKind: TopResultKind? = null
        var artistBoost = 0.0
        var trackBoost = 0.0
        var albumBoost = 0.0
        var playlistBoost = 0.0

        when {
            hasPlaylistMeta -> {
                explicitKind = TopResultKind.PLAYLIST
                playlistBoost = 720.0
            }
            hasAlbumExplicit -> {
                explicitKind = TopResultKind.ALBUM
                albumBoost = 720.0
            }
            hasTrackMeta -> {
                explicitKind = TopResultKind.TRACK
                trackBoost = 680.0
            }
            hasArtistMeta -> {
                explicitKind = TopResultKind.ARTIST
                artistBoost = 680.0
            }
            else -> {
                if (hasPlaylistStrong) playlistBoost += 520.0
                else if (hasPlaylistMood) playlistBoost += if (moodWordMatches >= 2 || moodPhraseMatch) 360.0 else 220.0
                if (hasTrackVariant) trackBoost += 380.0
            }
        }

        val coreTokens = if (multiWord) {
            full.tokens.filterNot { token ->
                (hasPlaylistMeta && token in PLAYLIST_META_WORDS) ||
                    (hasAlbumExplicit && (token in ALBUM_META_WORDS || token in ALBUM_SHORT_META_WORDS)) ||
                    (hasTrackMeta && token in TRACK_META_WORDS) ||
                    (hasArtistMeta && token in ARTIST_META_WORDS)
            }.ifEmpty { full.tokens }
        } else {
            full.tokens
        }
        val core = buildVariant(coreTokens.joinToString(" "))

        return QueryAnalysis(
            raw = raw,
            normalized = norm,
            full = full,
            core = core,
            explicitKind = explicitKind,
            artistBoost = artistBoost,
            trackBoost = trackBoost,
            albumBoost = albumBoost,
            playlistBoost = playlistBoost,
            hasPlaylistMood = hasPlaylistMood,
            requestedModifiers = requestedModifiers,
        )
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Cross-Result Corpus Consensus
    // ────────────────────────────────────────────────────────────────────────

    private data class CorpusContext(
        val trackCountSampled: Int,
        val albumCountSampled: Int,
        val artistTrackHits: Map<String, Int>,
        val artistAlbumHits: Map<String, Int>,
        val trackTitleHits: Map<String, Int>,
        val albumTitleFromTracksHits: Map<String, Int>,
        val trackExactCleanTitles: Set<String>,
        val knownArtistNames: Set<String>,
    )

    private val EMPTY_CORPUS = CorpusContext(
        trackCountSampled = 0,
        albumCountSampled = 0,
        artistTrackHits = emptyMap(),
        artistAlbumHits = emptyMap(),
        trackTitleHits = emptyMap(),
        albumTitleFromTracksHits = emptyMap(),
        trackExactCleanTitles = emptySet(),
        knownArtistNames = emptySet(),
    )

    private fun buildCorpusContext(
        artists: List<User>,
        tracks: List<Track>,
        albums: List<Playlist>,
        albumArtistResolver: (Playlist) -> String?,
    ): CorpusContext {
        val sampledTracks = tracks.take(12)
        val sampledAlbums = albums.take(10)
        val artistTrackHits = HashMap<String, Int>()
        val artistAlbumHits = HashMap<String, Int>()
        val trackTitleHits = HashMap<String, Int>()
        val albumTitleFromTracksHits = HashMap<String, Int>()
        val trackExactCleanTitles = HashSet<String>()
        val knownArtistNames = HashSet<String>()

        artists.take(10).forEach { u ->
            val n = normalize(u.username.orEmpty())
            if (n.isNotEmpty()) knownArtistNames.add(n)
        }

        sampledTracks.forEach { track ->
            val trackArtists = extractTrackArtistNames(track)
            trackArtists.forEach { a ->
                if (a.isNotEmpty()) {
                    artistTrackHits[a] = (artistTrackHits[a] ?: 0) + 1
                    knownArtistNames.add(a)
                }
            }

            val rawTitle = track.title.orEmpty()
            val cleanTitle = cleanMusicTitle(rawTitle, emptySet())
            if (cleanTitle.isNotEmpty()) {
                trackTitleHits[cleanTitle] = (trackTitleHits[cleanTitle] ?: 0) + 1
                trackExactCleanTitles.add(cleanTitle)
            }
            val split = splitArtistDashTitle(rawTitle)
            if (split != null) {
                val leftNorm = normalize(split.first)
                val rightClean = cleanMusicTitle(split.second, emptySet())
                if (leftNorm.isNotEmpty() && !isDecorationOnly(split.second)) {
                    if (leftNorm !in trackArtists) {
                        artistTrackHits[leftNorm] = (artistTrackHits[leftNorm] ?: 0) + 1
                    }
                    if (rightClean.isNotEmpty()) {
                        trackTitleHits[rightClean] = (trackTitleHits[rightClean] ?: 0) + 1
                        trackExactCleanTitles.add(rightClean)
                    }
                }
            }

            val albumTitle = cleanMusicTitle(track.publisherMetadata?.albumTitle.orEmpty(), emptySet())
            if (albumTitle.isNotEmpty() && albumTitle != cleanTitle) {
                albumTitleFromTracksHits[albumTitle] = (albumTitleFromTracksHits[albumTitle] ?: 0) + 1
            }
        }

        sampledAlbums.forEach { album ->
            val rawArtist = albumArtistResolver(album)
                ?: album.user?.username?.takeIf { !looksLikeReleaseSubtitle(it) }
            val a = normalize(rawArtist.orEmpty())
            if (a.isNotEmpty()) {
                artistAlbumHits[a] = (artistAlbumHits[a] ?: 0) + 1
                knownArtistNames.add(a)
            }
        }

        return CorpusContext(
            trackCountSampled = sampledTracks.size,
            albumCountSampled = sampledAlbums.size,
            artistTrackHits = artistTrackHits,
            artistAlbumHits = artistAlbumHits,
            trackTitleHits = trackTitleHits,
            albumTitleFromTracksHits = albumTitleFromTracksHits,
            trackExactCleanTitles = trackExactCleanTitles,
            knownArtistNames = knownArtistNames,
        )
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Per-Entity Scorers
    // ────────────────────────────────────────────────────────────────────────

    private fun scoreArtistInternal(
        user: User,
        q: QueryAnalysis,
        index: Int,
        timesPicked: Int,
        corpus: CorpusContext,
        providerRank: Int?,
    ): Double {
        val rawName = user.username?.trim().orEmpty()
        if (rawName.isEmpty()) return 0.0

        val normName = normalize(rawName)
        if (normName.isEmpty()) return 0.0

        var bestMatch = matchBestVariant(normName, q, allowStripDecorations = false)
        val fullName = listOfNotNull(user.firstName, user.lastName)
            .joinToString(" ")
            .trim()
        if (fullName.isNotEmpty() && !fullName.equals(rawName, ignoreCase = true)) {
            val fullNameMatch = matchBestVariant(normalize(fullName), q, allowStripDecorations = false)
            if (fullNameMatch.score * 0.90 > bestMatch.score) {
                bestMatch = fullNameMatch.copy(score = fullNameMatch.score * 0.90)
            }
        }

        var score = bestMatch.score

        if (bestMatch.unmatchedQueryTokens > 0) {
            score -= min(bestMatch.unmatchedQueryTokens * 140.0, 320.0)
        }

        val isVerified = user.isVerifiedUser || user.verified
        if (isVerified) {
            score += 260.0
        } else if (user.isPro) {
            score += 50.0
        }

        val followers = user.followersCount.coerceAtLeast(0)
        if (followers > 0) {
            score += min(ln(followers.toDouble() + 1.0) * 42.0, 680.0)
        }

        val tracks = user.trackCount.coerceAtLeast(0)
        if (tracks > 0) {
            score += min(ln(tracks.toDouble() + 1.0) * 4.0, 20.0)
        }

        val trackHits = corpus.artistTrackHits[normName] ?: 0
        val albumHits = corpus.artistAlbumHits[normName] ?: 0
        if (corpus.trackCountSampled > 0 && trackHits > 0) {
            val ratio = trackHits.toDouble() / corpus.trackCountSampled.toDouble()
            score += min(ratio * 440.0 + min(trackHits * 25.0, 100.0), 440.0)
        }
        if (corpus.albumCountSampled > 0 && albumHits > 0) {
            val ratio = albumHits.toDouble() / corpus.albumCountSampled.toDouble()
            score += min(ratio * 140.0, 120.0)
        }

        val isCredibleArtist = isVerified ||
            followers >= 500 ||
            trackHits >= 2 ||
            albumHits >= 1 ||
            (index == 0 && followers == 0 && tracks == 0 && bestMatch.isExact)

        if (bestMatch.isExact && bestMatch.unmatchedQueryTokens == 0 && isCredibleArtist) {
            score += 120.0
        }

        if (!isVerified && followers < 50 && tracks == 0 && trackHits == 0 && albumHits == 0 && index > 0) {
            score -= 220.0
        }

        if (hasUnrequestedArtistSpam(normName, q)) {
            score -= 380.0
        }

        score += (24.0 - index * 6.0).coerceAtLeast(0.0)
        score += providerTopBonus(providerRank, bestMatch.score, q.explicitKind, TopResultKind.ARTIST)

        score += q.artistBoost
        if (q.explicitKind != null && q.explicitKind != TopResultKind.ARTIST) {
            score -= 480.0
        }

        score += PICK_BONUS * timesPicked.coerceAtMost(MAX_COUNTED_PICKS)

        return score.coerceAtLeast(0.0)
    }

    private fun scoreTrackInternal(
        track: Track,
        q: QueryAnalysis,
        index: Int,
        timesPicked: Int,
        corpus: CorpusContext,
        providerRank: Int?,
    ): Double {
        val rawTitle = track.title?.trim().orEmpty()
        if (rawTitle.isEmpty()) return 0.0

        val normRawTitle = normalize(rawTitle)
        val cleanTitle = cleanMusicTitle(rawTitle, q.requestedModifiers)
        val artistNames = extractTrackArtistNames(track)
        val primaryArtist = artistNames.firstOrNull().orEmpty()

        val dashSplit = splitArtistDashTitle(rawTitle)
        val embeddedArtist = dashSplit?.first?.let(::normalize).orEmpty()
        val embeddedTitleRaw = dashSplit?.second.orEmpty()
        val embeddedTitleClean = if (dashSplit != null && !isDecorationOnly(embeddedTitleRaw)) {
            cleanMusicTitle(embeddedTitleRaw, q.requestedModifiers)
        } else {
            ""
        }

        var titleMatch = matchBestVariant(normRawTitle, q, allowStripDecorations = false)
        if (cleanTitle.isNotEmpty() && cleanTitle != normRawTitle) {
            val cleanMatch = matchBestVariant(cleanTitle, q, allowStripDecorations = false)
            val adjustedScore = if (cleanMatch.isExact) cleanMatch.score * 0.98 else cleanMatch.score * 0.96
            if (adjustedScore > titleMatch.score) {
                titleMatch = cleanMatch.copy(score = adjustedScore)
            }
        }

        var matchedOnlyArtistPrefix = false
        if (embeddedArtist.isNotEmpty() && embeddedTitleClean.isNotEmpty()) {
            val leftMatchesQuery = q.variants.any { v ->
                embeddedArtist == v.normalized ||
                    (v.compact.length >= 2 && embeddedArtist.replace(" ", "") == v.compact)
            }
            val rightMatch = matchBestVariant(embeddedTitleClean, q, allowStripDecorations = false)
            if (leftMatchesQuery && rightMatch.coverage < 0.35) {
                matchedOnlyArtistPrefix = true
            } else if (rightMatch.score * 0.97 > titleMatch.score) {
                titleMatch = rightMatch.copy(score = rightMatch.score * 0.97)
            }
        }

        val candidateArtists = (artistNames + listOfNotNull(embeddedArtist.takeIf { it.isNotEmpty() })).distinct()
        val effectiveTitleForCompound = embeddedTitleClean.ifEmpty { cleanTitle.ifEmpty { normRawTitle } }
        val compoundScore = scoreCompoundArtistAndTitle(
            titleNorm = effectiveTitleForCompound,
            artistNorms = candidateArtists,
            q = q,
        )

        var textScore = if (matchedOnlyArtistPrefix) {
            min(titleMatch.score, 240.0)
        } else {
            titleMatch.score
        }
        if (compoundScore > textScore) {
            textScore = compoundScore
        }

        if (textScore < 260.0 && candidateArtists.any { a -> q.variants.any { it.normalized == a } }) {
            textScore = max(textScore, 220.0)
        }

        var score = textScore

        val plays = max(track.playCount ?: 0L, track.playbackCount.coerceAtLeast(0).toLong())
        val likes = track.likesCount.coerceAtLeast(0)
        var popularityScore = 0.0
        if (plays > 0L) {
            popularityScore += min(ln(plays.toDouble() + 1.0) * 32.0, 560.0)
        }
        if (likes > 0) {
            val likePts = min(ln(likes.toDouble() + 1.0) * 20.0, 220.0)
            popularityScore = if (plays > 0L) {
                min(popularityScore + likePts * 0.35, 600.0)
            } else {
                likePts
            }
        }
        score += popularityScore

        if (track.user?.isVerifiedUser == true || track.user?.verified == true) {
            score += 150.0
        }
        val uploaderFollowers = track.user?.followersCount?.coerceAtLeast(0) ?: 0
        if (uploaderFollowers > 0) {
            score += min(ln(uploaderFollowers.toDouble() + 1.0) * 12.0, 140.0)
        }

        val consensusKey = embeddedTitleClean.ifEmpty { cleanTitle }
        val titleHits = if (consensusKey.isNotEmpty()) corpus.trackTitleHits[consensusKey] ?: 0 else 0
        if (titleHits >= 2 && textScore >= 650.0) {
            score += min((titleHits - 1) * 75.0, 260.0)
        }

        score += variantAdjustment(normRawTitle, q.requestedModifiers)

        val durMs = track.actualDurationMs
        if (durMs in 1L..29_999L && !track.isSnipped) {
            score -= 160.0
        } else if (durMs >= 60_000L) {
            score += 30.0
        }

        score += (90.0 - index * 14.0).coerceAtLeast(0.0)
        score += providerTopBonus(providerRank, textScore, q.explicitKind, TopResultKind.TRACK)

        score += q.trackBoost
        if (q.explicitKind != null && q.explicitKind != TopResultKind.TRACK) {
            score -= 480.0
        }

        if (primaryArtist.isEmpty() && textScore < 500.0) {
            score -= 60.0
        }

        score += PICK_BONUS * timesPicked.coerceAtMost(MAX_COUNTED_PICKS)

        return score.coerceAtLeast(0.0)
    }

    private fun scoreAlbumInternal(
        album: Playlist,
        artistName: String?,
        q: QueryAnalysis,
        index: Int,
        timesPicked: Int,
        corpus: CorpusContext,
        providerRank: Int?,
    ): Double {
        val rawTitle = album.title?.trim().orEmpty()
        if (rawTitle.isEmpty()) return 0.0

        val normRawTitle = normalize(rawTitle)
        val cleanTitle = cleanMusicTitle(rawTitle, q.requestedModifiers)
        val normArtist = normalize(artistName.orEmpty())

        var titleMatch = matchBestVariant(normRawTitle, q, allowStripDecorations = false)
        if (cleanTitle.isNotEmpty() && cleanTitle != normRawTitle) {
            val cleanMatch = matchBestVariant(cleanTitle, q, allowStripDecorations = false)
            val adjusted = if (cleanMatch.isExact) cleanMatch.score * 0.98 else cleanMatch.score * 0.96
            if (adjusted > titleMatch.score) {
                titleMatch = cleanMatch.copy(score = adjusted)
            }
        }

        val compoundScore = if (normArtist.isNotEmpty()) {
            scoreCompoundArtistAndTitle(
                titleNorm = cleanTitle.ifEmpty { normRawTitle },
                artistNorms = listOf(normArtist),
                q = q,
            )
        } else 0.0

        val textScore = max(titleMatch.score, compoundScore)
        var score = textScore

        val trackCount = album.trackCount ?: album.tracks?.size ?: 0
        val isSingle = album.setType.equals("single", ignoreCase = true) ||
            album.playlistType.equals("single", ignoreCase = true) ||
            trackCount == 1
        val explicitSingleOrAlbum = q.explicitKind == TopResultKind.ALBUM || "single" in q.full.tokens

        if (isSingle && !explicitSingleOrAlbum) {
            score -= 420.0
        } else if (trackCount >= 5) {
            score += 160.0
        } else if (trackCount in 2..4) {
            score += 90.0
        } else if (trackCount == 0) {
            val key = cleanTitle.ifEmpty { normRawTitle }
            val hasSameNamedTrack = key in corpus.trackExactCleanTitles
            val hasAlbumTrackSupport = (corpus.albumTitleFromTracksHits[key] ?: 0) >= 2
            if (hasSameNamedTrack && !hasAlbumTrackSupport && q.explicitKind != TopResultKind.ALBUM) {
                score -= 110.0
            } else {
                score += 95.0
            }
        }

        val albumKey = cleanTitle.ifEmpty { normRawTitle }
        val albumHits = if (albumKey.isNotEmpty()) corpus.albumTitleFromTracksHits[albumKey] ?: 0 else 0
        if (albumHits > 0 && textScore >= 550.0) {
            score += min(albumHits * 110.0, 420.0)
        }

        if (normArtist.isNotEmpty() && normArtist in corpus.knownArtistNames && textScore >= 550.0) {
            score += 75.0
        }

        if (album.user?.isVerifiedUser == true || album.user?.verified == true) {
            score += 160.0
        }
        val likes = (album.likesCount ?: 0).coerceAtLeast(0)
        if (likes > 0) {
            score += min(ln(likes.toDouble() + 1.0) * 32.0, 320.0)
        }
        val artistFollowers = album.user?.followersCount?.coerceAtLeast(0) ?: 0
        if (artistFollowers > 0) {
            score += min(ln(artistFollowers.toDouble() + 1.0) * 18.0, 200.0)
        }

        score += variantAdjustment(normRawTitle, q.requestedModifiers) * 0.85
        score += (95.0 - index * 16.0).coerceAtLeast(0.0)
        score += providerTopBonus(providerRank, textScore, q.explicitKind, TopResultKind.ALBUM)

        score += q.albumBoost
        if (q.explicitKind != null && q.explicitKind != TopResultKind.ALBUM) {
            score -= 480.0
        }

        score += PICK_BONUS * timesPicked.coerceAtMost(MAX_COUNTED_PICKS)

        return score.coerceAtLeast(0.0)
    }

    private fun scorePlaylistInternal(
        playlist: Playlist,
        q: QueryAnalysis,
        index: Int,
        timesPicked: Int,
        corpus: CorpusContext,
        providerRank: Int?,
    ): Double {
        val rawTitle = playlist.title?.trim().orEmpty()
        if (rawTitle.isEmpty()) return 0.0

        val normTitle = normalize(rawTitle)
        val creatorNorm = normalize(playlist.user?.username.orEmpty())

        val titleMatch = matchBestVariant(normTitle, q, allowStripDecorations = false)
        val compoundScore = if (creatorNorm.isNotEmpty() && creatorNorm !in OFFICIAL_CURATORS) {
            scoreCompoundArtistAndTitle(
                titleNorm = normTitle,
                artistNorms = listOf(creatorNorm),
                q = q,
            )
        } else 0.0

        var textScore = max(titleMatch.score, compoundScore)

        if (q.explicitKind == TopResultKind.PLAYLIST && q.core.normalized.isNotEmpty()) {
            val coreMatch = matchText(normTitle, q.core)
            if (coreMatch.coverage >= 0.99 && textScore < 820.0) {
                textScore = max(textScore, 820.0)
            }
        }

        var score = textScore

        if (q.playlistBoost <= 0.0) {
            score -= 180.0
        }

        val isEditorial = creatorNorm in OFFICIAL_CURATORS ||
            playlist.urn?.startsWith("spotify:playlist:37i9dQZF", ignoreCase = true) == true ||
            playlist.permalink?.startsWith("37i9dQZF", ignoreCase = true) == true ||
            playlist.urn?.startsWith("soundcloud:system-playlists:", ignoreCase = true) == true ||
            playlist.user?.isVerifiedUser == true ||
            playlist.user?.verified == true

        if (isEditorial) {
            score += 260.0
        }

        val likes = (playlist.likesCount ?: 0).coerceAtLeast(0)
        if (likes > 0) {
            score += min(ln(likes.toDouble() + 1.0) * 36.0, 420.0)
        }

        val trackCount = playlist.trackCount ?: playlist.tracks?.size ?: 0
        score += when {
            trackCount >= 15 -> 120.0
            trackCount in 5..14 -> 60.0
            trackCount in 1..2 -> -150.0
            else -> 0.0
        }

        score += (80.0 - index * 15.0).coerceAtLeast(0.0)
        score += providerTopBonus(providerRank, textScore, q.explicitKind, TopResultKind.PLAYLIST)

        score += q.playlistBoost
        if (q.explicitKind != null && q.explicitKind != TopResultKind.PLAYLIST) {
            score -= 480.0
        }

        if (q.playlistBoost <= 0.0 && !isEditorial && normTitle in corpus.knownArtistNames && likes < 10_000) {
            score -= 140.0
        }

        score += PICK_BONUS * timesPicked.coerceAtMost(MAX_COUNTED_PICKS)

        return score.coerceAtLeast(0.0)
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Text & Compound Matching Primitives
    // ────────────────────────────────────────────────────────────────────────

    private data class TextMatch(
        val score: Double,
        val coverage: Double,
        val isExact: Boolean,
        val unmatchedQueryTokens: Int,
    )

    private fun matchBestVariant(
        targetNorm: String,
        q: QueryAnalysis,
        allowStripDecorations: Boolean,
    ): TextMatch {
        val target = if (allowStripDecorations) cleanMusicTitle(targetNorm, q.requestedModifiers) else targetNorm
        var best: TextMatch? = null
        for (variant in q.variants) {
            val candidate = matchText(target, variant)
            if (best == null || candidate.score > best.score) {
                best = candidate
            }
        }
        return best ?: TextMatch(0.0, 0.0, false, q.full.significantTokens.size)
    }

    private fun matchText(targetNorm: String, q: QueryVariant): TextMatch {
        if (targetNorm.isEmpty() || q.normalized.isEmpty()) {
            return TextMatch(0.0, 0.0, false, q.significantTokens.size)
        }

        val targetCompact = targetNorm.replace(" ", "")
        val targetTokens = targetNorm.split(' ').filter { it.isNotEmpty() }

        if (targetNorm == q.normalized || (q.compact.length >= 2 && targetCompact == q.compact)) {
            return TextMatch(score = 1000.0, coverage = 1.0, isExact = true, unmatchedQueryTokens = 0)
        }

        if (targetNorm.startsWith("${q.normalized} ")) {
            val ratio = (q.normalized.length.toDouble() / targetNorm.length.toDouble()).coerceIn(0.0, 1.0)
            return TextMatch(score = 780.0 + ratio * 130.0, coverage = 1.0, isExact = false, unmatchedQueryTokens = 0)
        }

        if (targetNorm.startsWith(q.normalized) || (q.compact.length >= 3 && targetCompact.startsWith(q.compact))) {
            val ratio = (q.compact.length.toDouble() / max(targetCompact.length, 1).toDouble()).coerceIn(0.0, 1.0)
            return TextMatch(score = 700.0 + ratio * 110.0, coverage = 1.0, isExact = false, unmatchedQueryTokens = 0)
        }

        val qTokens = q.significantTokens
        val tTokens = targetTokens.filter { it !in STOP_TOKENS && it.length >= 2 }.ifEmpty { targetTokens }
        var matchedQueryTokens = 0
        var fuzzySum = 0.0
        for (qt in qTokens) {
            val bestTokSim = bestTokenSimilarity(qt, tTokens)
            if (bestTokSim >= 0.80) {
                matchedQueryTokens++
                fuzzySum += bestTokSim
            }
        }
        val coverage = if (qTokens.isEmpty()) 0.0 else matchedQueryTokens.toDouble() / qTokens.size.toDouble()
        val unmatched = (qTokens.size - matchedQueryTokens).coerceAtLeast(0)

        if (qTokens.isNotEmpty() && matchedQueryTokens == qTokens.size) {
            val avgSim = fuzzySum / qTokens.size.toDouble()
            val compactness = (qTokens.size.toDouble() / max(tTokens.size, qTokens.size).toDouble()).coerceIn(0.0, 1.0)
            if (tTokens.size == qTokens.size) {
                val score = 740.0 + avgSim * 190.0
                return TextMatch(score = score, coverage = 1.0, isExact = avgSim >= 0.99, unmatchedQueryTokens = 0)
            }
            val score = 610.0 + compactness * 150.0 + (avgSim - 0.80) * 120.0
            return TextMatch(score = score, coverage = 1.0, isExact = false, unmatchedQueryTokens = 0)
        }

        if (q.normalized.length >= 3 && targetNorm.contains(q.normalized)) {
            val ratio = (q.normalized.length.toDouble() / targetNorm.length.toDouble()).coerceIn(0.0, 1.0)
            return TextMatch(score = 540.0 + ratio * 140.0, coverage = 1.0, isExact = false, unmatchedQueryTokens = 0)
        }

        if (q.compact.length >= 4 && targetCompact.length >= 4 && abs(q.compact.length - targetCompact.length) <= 4) {
            val sim = damerauSimilarity(q.compact, targetCompact)
            if (sim >= 0.78) {
                val fuzzyScore = 620.0 + ((sim - 0.78) / 0.22) * 290.0
                return TextMatch(
                    score = fuzzyScore,
                    coverage = sim,
                    isExact = false,
                    unmatchedQueryTokens = if (sim >= 0.86) 0 else unmatched,
                )
            }
        }

        if (targetNorm.length >= 2 && containsPhrase(q.normalized, targetNorm)) {
            val ratio = (targetNorm.length.toDouble() / q.normalized.length.toDouble()).coerceIn(0.0, 1.0)
            return TextMatch(
                score = 320.0 + ratio * 220.0,
                coverage = max(coverage, ratio),
                isExact = false,
                unmatchedQueryTokens = unmatched,
            )
        }

        if (matchedQueryTokens > 0) {
            return TextMatch(
                score = 430.0 * coverage,
                coverage = coverage,
                isExact = false,
                unmatchedQueryTokens = unmatched,
            )
        }

        return TextMatch(score = 0.0, coverage = 0.0, isExact = false, unmatchedQueryTokens = qTokens.size)
    }

    private fun scoreCompoundArtistAndTitle(
        titleNorm: String,
        artistNorms: List<String>,
        q: QueryAnalysis,
    ): Double {
        if (titleNorm.isEmpty() || artistNorms.isEmpty()) return 0.0
        val titleTokens = titleNorm.split(' ').filter { it.isNotEmpty() }
        val sigTitleTokens = titleTokens.filter { it !in STOP_TOKENS && it.length >= 2 }.ifEmpty { titleTokens }
        if (sigTitleTokens.isEmpty()) return 0.0

        var bestCompound = 0.0

        for (variant in q.variants) {
            val qTokens = variant.significantTokens
            if (qTokens.size < 2) continue

            for (artistNorm in artistNorms) {
                if (artistNorm.isEmpty()) continue
                val artistTokens = artistNorm.split(' ').filter { it.isNotEmpty() }
                val sigArtistTokens = artistTokens.filter { it !in STOP_TOKENS && it.length >= 2 }.ifEmpty { artistTokens }
                if (sigArtistTokens.isEmpty()) continue

                val titleMatchedIndices = HashSet<Int>()
                val artistMatchedIndices = HashSet<Int>()

                qTokens.forEachIndexed { idx, qt ->
                    if (bestTokenSimilarity(qt, sigTitleTokens) >= 0.82) titleMatchedIndices.add(idx)
                    if (bestTokenSimilarity(qt, sigArtistTokens) >= 0.82) artistMatchedIndices.add(idx)
                }

                val titleExclusive = titleMatchedIndices - artistMatchedIndices
                val artistExclusive = artistMatchedIndices - titleMatchedIndices
                if (titleMatchedIndices.isEmpty() || artistMatchedIndices.isEmpty()) continue
                if (titleExclusive.isEmpty() && artistExclusive.isEmpty()) continue
                if (titleExclusive.isEmpty()) continue

                val union = titleMatchedIndices + artistMatchedIndices
                val combinedCoverage = union.size.toDouble() / qTokens.size.toDouble()
                if (combinedCoverage < 0.65) continue

                val titleMatchedDistinct = sigTitleTokens.count { tt ->
                    qTokens.any { qt -> tokenSimilarity(qt, tt) >= 0.82 }
                }
                val titleCompleteness = titleMatchedDistinct.toDouble() / sigTitleTokens.size.toDouble()

                val artistMatchedDistinct = sigArtistTokens.count { at ->
                    qTokens.any { qt -> tokenSimilarity(qt, at) >= 0.82 }
                }
                val artistCompleteness = artistMatchedDistinct.toDouble() / sigArtistTokens.size.toDouble()

                val candidateScore = when {
                    combinedCoverage >= 0.99 -> {
                        1110.0 + titleCompleteness * 135.0 + artistCompleteness * 75.0
                    }
                    combinedCoverage >= 0.80 -> {
                        940.0 + combinedCoverage * 120.0 + titleCompleteness * 90.0
                    }
                    else -> {
                        780.0 + combinedCoverage * 110.0 + titleCompleteness * 60.0
                    }
                }
                if (candidateScore > bestCompound) {
                    bestCompound = candidateScore
                }
            }
        }

        return bestCompound
    }

    // ────────────────────────────────────────────────────────────────────────
    //  String & Domain Helpers
    // ────────────────────────────────────────────────────────────────────────

    internal fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val folded = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .replace(Regex("(?<=[a-z])\\$|\\$(?=[a-z])"), "s")
            .replace(Regex("(?<=[a-z])!(?=[a-z])"), "i")
            .replace(Regex("(?<=[a-z])@(?=[a-z])"), "a")
            .replace("'", "")
            .replace("\u2019", "")
        return folded
            .replace(NON_ALNUM, " ")
            .trim()
            .replace(MULTI_SPACE, " ")
    }

    private fun cleanMusicTitle(rawTitle: String, requestedModifiers: Set<String>): String {
        if (rawTitle.isBlank()) return ""
        var s = rawTitle.trim()

        s = BRACKET_GROUP.replace(s) { match ->
            val innerNorm = normalize(match.groupValues[1])
            val innerTokens = innerNorm.split(' ').filter { it.isNotEmpty() }
            val userAskedForInner = requestedModifiers.any { mod ->
                if (' ' in mod) containsPhrase(innerNorm, mod) else mod in innerTokens
            }
            val looksDecorative = innerTokens.any { it in DECORATION_NOISE_WORDS } ||
                innerTokens.all { it.all(Char::isDigit) }
            if (!userAskedForInner && looksDecorative) " " else match.value
        }

        s = TRAILING_EDITION.replace(s, "")

        if ("feat" !in requestedModifiers && "ft" !in requestedModifiers) {
            s = INLINE_FEAT.replace(s, "")
        }

        return normalize(s)
    }

    private fun splitArtistDashTitle(rawTitle: String): Pair<String, String>? {
        val parts = DASH_SPLIT.split(rawTitle.trim(), limit = 2)
        if (parts.size != 2) return null
        val left = parts[0].trim()
        val right = parts[1].trim()
        if (left.isEmpty() || right.isEmpty()) return null
        return left to right
    }

    private fun isDecorationOnly(segment: String): Boolean {
        val tokens = normalize(segment).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        return tokens.all { it in DECORATION_NOISE_WORDS || it.all(Char::isDigit) }
    }

    private fun extractTrackArtistNames(track: Track): List<String> {
        val rawNames = LinkedHashSet<String>()
        track.artists?.forEach { ref ->
            val n = normalize(ref.name)
            if (n.isNotEmpty()) rawNames.add(n)
        }
        val pubArtist = track.publisherMetadata?.artist
        if (!pubArtist.isNullOrBlank()) {
            val full = normalize(pubArtist)
            if (full.isNotEmpty()) rawNames.add(full)
            pubArtist.split(",", "&", " x ", " X ", " feat. ", " ft. ").forEach { part ->
                val p = normalize(part)
                if (p.isNotEmpty()) rawNames.add(p)
            }
        }
        val userName = track.user?.username
        if (!userName.isNullOrBlank()) {
            val u = normalize(userName)
            if (u.isNotEmpty()) rawNames.add(u)
            userName.split(",", "&").forEach { part ->
                val p = normalize(part)
                if (p.isNotEmpty()) rawNames.add(p)
            }
        }
        return rawNames.toList()
    }

    private fun variantAdjustment(normTitle: String, requestedModifiers: Set<String>): Double {
        val tokens = normTitle.split(' ').filter { it.isNotEmpty() }.toSet()
        var adjustment = 0.0

        if (requestedModifiers.isNotEmpty()) {
            val matchedRequested = requestedModifiers.any { mod ->
                if (' ' in mod) containsPhrase(normTitle, mod) else mod in tokens
            }
            if (matchedRequested) {
                adjustment += 240.0
            }
        }

        val hasUnrequestedSevere =
            SEVERE_VARIANT_TOKENS.any { it in tokens && it !in requestedModifiers } ||
                SEVERE_VARIANT_PHRASES.any { p ->
                    containsPhrase(normTitle, p) && p !in requestedModifiers &&
                        p.split(' ').none { it in requestedModifiers }
                }
        if (hasUnrequestedSevere) {
            adjustment -= 280.0
        } else {
            val hasUnrequestedMild = MILD_VARIANT_TOKENS.any { it in tokens && it !in requestedModifiers }
            if (hasUnrequestedMild) {
                adjustment -= 130.0
            }
        }

        return adjustment
    }

    private fun hasUnrequestedArtistSpam(normName: String, q: QueryAnalysis): Boolean {
        val tokens = normName.split(' ').filter { it.isNotEmpty() }.toSet()
        val qTokens = q.full.tokens.toSet()
        if (ARTIST_SPAM_PHRASES.any { containsPhrase(normName, it) && !containsPhrase(q.normalized, it) }) {
            return true
        }
        return ARTIST_SPAM_TOKENS.any { it in tokens && it !in qTokens }
    }

    private fun looksLikeReleaseSubtitle(text: String): Boolean {
        val t = text.trim()
        return t.contains("•") && (
            t.contains("Album", ignoreCase = true) ||
                t.contains("Single", ignoreCase = true) ||
                t.contains("EP", ignoreCase = true) ||
                t.contains("Compilation", ignoreCase = true)
            )
    }

    private fun lookupProviderRank(indexMap: Map<String, Int>, vararg candidates: String?): Int? {
        if (indexMap.isEmpty()) return null
        for (c in candidates) {
            val norm = c?.trim()?.lowercase() ?: continue
            if (norm.isEmpty()) continue
            indexMap[norm]?.let { return it }
        }
        return null
    }

    private fun providerTopBonus(
        providerRank: Int?,
        textScore: Double,
        explicitKind: TopResultKind?,
        kind: TopResultKind,
    ): Double {
        if (providerRank == null) return 0.0
        if (explicitKind != null && explicitKind != kind) return 0.0
        val base = when (providerRank) {
            0 -> 200.0
            1 -> 90.0
            2 -> 40.0
            else -> 0.0
        }
        return if (textScore > 0.0) base else base * 0.5
    }

    private fun containsPhrase(haystack: String, phrase: String): Boolean {
        if (phrase.isEmpty() || haystack.length < phrase.length) return false
        if (haystack == phrase) return true
        var idx = haystack.indexOf(phrase)
        while (idx >= 0) {
            val startOk = idx == 0 || haystack[idx - 1] == ' '
            val endPos = idx + phrase.length
            val endOk = endPos == haystack.length || haystack[endPos] == ' '
            if (startOk && endOk) return true
            idx = haystack.indexOf(phrase, idx + 1)
        }
        return false
    }

    private fun bestTokenSimilarity(queryToken: String, targetTokens: List<String>): Double {
        var best = 0.0
        for (tt in targetTokens) {
            val sim = tokenSimilarity(queryToken, tt)
            if (sim > best) {
                best = sim
                if (best >= 1.0) return 1.0
            }
        }
        return best
    }

    private fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length >= 3 && b.startsWith(a)) {
            return (0.82 + 0.16 * (a.length.toDouble() / b.length.toDouble())).coerceAtMost(0.98)
        }
        if (a.length < 4 || b.length < 4) return 0.0
        if (abs(a.length - b.length) > 2) return 0.0
        return damerauSimilarity(a, b)
    }

    internal fun damerauSimilarity(a: String, b: String): Double {
        val m = a.length
        val n = b.length
        if (m == 0 && n == 0) return 1.0
        if (m == 0 || n == 0) return 0.0
        if (a == b) return 1.0
        if (m > 48 || n > 48) return 0.0

        val d = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) d[i][0] = i
        for (j in 0..n) d[0][j] = j

        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
            }
        }

        val dist = d[m][n]
        return 1.0 - (dist.toDouble() / max(m, n).toDouble())
    }

    /**
     * Extracts strictly real albums (never playlists or radio stations) from search results,
     * deduplicated and optionally prioritizing albums by [artistHint] (for artist-search layout).
     */
    fun selectSearchAlbums(
        albums: List<Playlist>,
        extraPlaylists: List<Playlist> = emptyList(),
        preferFullAlbums: Boolean = false,
        artistHint: User? = null,
        albumArtistResolver: (Playlist) -> String? = { it.user?.username },
    ): List<Playlist> {
        val combined = ArrayList<Playlist>(albums.size + 4)
        val seen = HashSet<String>()

        fun keyOf(p: Playlist): String =
            p.urn?.takeIf { it.isNotBlank() }
                ?: p.permalinkUrl?.takeIf { it.isNotBlank() }
                ?: "${p.id}:${p.title.orEmpty()}"

        albums.forEach { album ->
            if (!isStationPlaylist(album) && seen.add(keyOf(album))) {
                combined.add(album)
            }
        }
        extraPlaylists.forEach { pl ->
            if (pl.isRealAlbum && !isStationPlaylist(pl) && seen.add(keyOf(pl))) {
                combined.add(pl)
            }
        }
        if (combined.isEmpty()) return emptyList()

        val selected = if (preferFullAlbums) {
            val nonSingles = combined.filterNot(::isSingleOnlyRelease)
            when {
                nonSingles.isNotEmpty() -> nonSingles
                else -> combined.filterNot {
                    it.setType.equals("single", ignoreCase = true) ||
                        it.playlistType.equals("single", ignoreCase = true)
                }
            }
        } else {
            combined
        }

        if (artistHint == null || selected.size <= 1) return selected
        val hintName = normalize(artistHint.username.orEmpty())
        val hintId = artistHint.id

        fun matchesArtist(album: Playlist): Boolean {
            if (hintId > 0L && album.user?.id == hintId) return true
            if (hintName.isEmpty()) return false
            val rawArtist = albumArtistResolver(album)?.takeIf { it.isNotBlank() }
                ?: album.user?.username?.takeIf { it.isNotBlank() && !looksLikeReleaseSubtitle(it) }
                ?: return false
            val normArtist = normalize(rawArtist)
            return normArtist == hintName || containsPhrase(normArtist, hintName)
        }

        val (byArtist, others) = selected.partition(::matchesArtist)
        return if (byArtist.isEmpty()) selected else byArtist + others
    }

    /**
     * Filters out real albums (and any explicitly excluded albums) so the Playlists section and
     * Playlists filter tab show only genuine playlists.
     */
    fun filterNonAlbumPlaylists(
        playlists: List<Playlist>,
        excludedAlbums: List<Playlist> = emptyList(),
    ): List<Playlist> {
        fun keyOf(p: Playlist): String =
            p.urn?.takeIf { it.isNotBlank() }
                ?: p.permalinkUrl?.takeIf { it.isNotBlank() }
                ?: "${p.id}:${p.title.orEmpty()}"

        val albumKeys = excludedAlbums.mapTo(HashSet(), ::keyOf)
        return playlists.filter { pl ->
            !pl.isRealAlbum && keyOf(pl) !in albumKeys
        }
    }

    /**
     * Filters search tracks when the user is searching for an artist (`isArtistSearch = true`):
     * excludes tracks that belong to an album (matched via embedded album tracks, album ID,
     * album title against [albums], or explicit non-single album metadata).
     *
     * When searching for a specific track/album/playlist (`isArtistSearch = false`), tracks are
     * returned untouched.
     */
    fun filterArtistSearchTracks(
        tracks: List<Track>,
        albums: List<Playlist>,
        isArtistSearch: Boolean,
    ): List<Track> {
        if (!isArtistSearch || tracks.isEmpty()) return tracks
        val realAlbums = albums.filterNot(::isStationPlaylist)
        if (realAlbums.isEmpty()) return tracks

        val albumTrackIds = HashSet<Long>()
        val albumEmbeddedTitlesByArtist = HashSet<Pair<String, String>>()
        val displayedAlbumIds = HashSet<String>()
        val displayedAlbumTitles = HashSet<String>()

        for (album in realAlbums) {
            val singleOnly = isSingleOnlyRelease(album)
            val albumArtist = album.user?.username?.takeIf { it.isNotBlank() && !looksLikeReleaseSubtitle(it) }
                ?.let(::normalize).orEmpty()

            album.tracks.orEmpty().forEach { embedded ->
                if (embedded.id != 0L) albumTrackIds.add(embedded.id)
                val cleanEmbeddedTitle = normalize(cleanMusicTitle(embedded.title.orEmpty(), emptySet()))
                if (cleanEmbeddedTitle.length >= 2) {
                    val embeddedArtists = extractTrackArtistNames(embedded)
                    if (embeddedArtists.isNotEmpty()) {
                        embeddedArtists.forEach { a -> albumEmbeddedTitlesByArtist.add(a to cleanEmbeddedTitle) }
                    } else if (albumArtist.isNotEmpty()) {
                        albumEmbeddedTitlesByArtist.add(albumArtist to cleanEmbeddedTitle)
                    }
                }
            }

            if (!singleOnly) {
                extractRawEntityId(album.urn)?.let(displayedAlbumIds::add)
                extractRawEntityId(album.permalink)?.let(displayedAlbumIds::add)
                if (album.id > 0L) displayedAlbumIds.add(album.id.toString())

                val normTitle = normalize(album.title.orEmpty())
                if (normTitle.length >= 2) displayedAlbumTitles.add(normTitle)
                val cleanTitle = normalize(cleanMusicTitle(album.title.orEmpty(), emptySet()))
                if (cleanTitle.length >= 2) displayedAlbumTitles.add(cleanTitle)
            }
        }

        fun belongsToDisplayedAlbum(track: Track): Boolean {
            if (track.id != 0L && track.id in albumTrackIds) return true
            val trackAlbumId = extractRawEntityId(track.publisherMetadata?.albumId)
            if (trackAlbumId != null && trackAlbumId in displayedAlbumIds) return true

            val rawAlbumTitle = track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
            if (rawAlbumTitle != null) {
                val normAlbum = normalize(rawAlbumTitle)
                val cleanAlbum = normalize(cleanMusicTitle(rawAlbumTitle, emptySet()))
                if (normAlbum in displayedAlbumTitles || cleanAlbum in displayedAlbumTitles) {
                    return true
                }
            }

            if (albumEmbeddedTitlesByArtist.isNotEmpty()) {
                val rawTitle = track.title.orEmpty()
                val titleClean = normalize(cleanMusicTitle(splitArtistDashTitle(rawTitle)?.second ?: rawTitle, emptySet()))
                if (titleClean.length >= 2) {
                    val trackArtists = extractTrackArtistNames(track)
                    if (trackArtists.any { a -> (a to titleClean) in albumEmbeddedTitlesByArtist }) {
                        return true
                    }
                }
            }
            return false
        }

        fun belongsToOtherAlbumByMetadata(track: Track): Boolean {
            val rawAlbumTitle = track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
                ?: return false
            val normAlbum = normalize(cleanMusicTitle(rawAlbumTitle, emptySet()))
            if (normAlbum.length < 2) return false
            val rawTitle = track.title.orEmpty()
            val normTitle = normalize(cleanMusicTitle(splitArtistDashTitle(rawTitle)?.second ?: rawTitle, emptySet()))
            if (normTitle.isEmpty()) return false
            if (normAlbum == normTitle || normAlbum == "$normTitle single") return false
            if (rawAlbumTitle.contains("single", ignoreCase = true) && normAlbum.startsWith(normTitle)) return false
            return true
        }

        val strictlyStandalone = tracks.filterNot { belongsToDisplayedAlbum(it) || belongsToOtherAlbumByMetadata(it) }
        if (strictlyStandalone.isNotEmpty()) return strictlyStandalone
        return tracks.filterNot(::belongsToDisplayedAlbum)
    }

    private fun isStationPlaylist(p: Playlist): Boolean {
        val idStr = p.urn ?: p.permalinkUrl ?: ""
        return idStr.contains("artist-stations") ||
            idStr.contains("track-stations") ||
            p.permalinkUrl == "artist_station_marker" ||
            p.permalinkUrl == "track_station_marker"
    }

    private fun isSingleOnlyRelease(album: Playlist): Boolean {
        if (album.setType.equals("single", ignoreCase = true) ||
            album.playlistType.equals("single", ignoreCase = true)
        ) {
            return true
        }
        val count = album.trackCount
        return count != null && count == 1
    }

    private fun extractRawEntityId(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tail = trimmed.substringAfterLast(':').trim().lowercase()
        return tail.takeIf { it.isNotEmpty() && it != "0" }
    }
}
