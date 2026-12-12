package com.alananasss.kittytune.data.wave

import android.content.Context
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * What a song is, as far as the wave cares: the song under its versions, which version it is, its genre and, once
 * its beat has been analysed, how fast it goes.
 *
 * SoundCloud is full of the same song again as "slowed + reverb", "sped up", "nightcore", a remix, a phonk edit
 * (desktop tester's list, 48): the wave reads those from the title, keeps one version of a song at a time, and learns which
 * versions this listener actually wants instead of serving whatever is uploaded most.
 */
object WaveTraits {

    enum class Variant(internal val key: String) {
        SLOWED("slowed"), SPED_UP("sped"), NIGHTCORE("nightcore"), REVERB("reverb"), REMIX("remix"),
        LIVE("live"), COVER("cover"), INSTRUMENTAL("instrumental"), ACAPELLA("acapella"), EXTENDED("extended"),
    }

    enum class Tempo { SLOW, MID, FAST, VERY_FAST }

    private val patterns: List<Pair<Variant, Regex>> = listOf(
        Variant.SLOWED to Regex("""\bslowed\b|\bslow(?:ed)?\s*(?:down|\+)|\bdaycore\b"""),
        Variant.SPED_UP to Regex("""\bsped\s*up\b|\bspeed\s*up\b|\bspeedup\b|\bfaster\b|\bsuper\s*sped\b"""),
        Variant.NIGHTCORE to Regex("""\bnightcore\b|\bnc\b"""),
        Variant.REVERB to Regex("""\breverb(?:ed)?\b"""),
        Variant.REMIX to Regex("""\bremix(?:ed)?\b|\brmx\b|\bbootleg\b|\bflip\b|\bvip\b|\bedit\b|\bmashup\b|\brework\b|\bphonk\s+(?:remix|edit|version)\b"""),
        Variant.LIVE to Regex("""\blive\b(?:\s+(?:at|from|in|version|session))|\(live\)|\[live\]"""),
        Variant.COVER to Regex("""\bcover\b"""),
        Variant.INSTRUMENTAL to Regex("""\binstrumental\b|\binst\.?\)|\bbeat\s*only\b"""),
        Variant.ACAPELLA to Regex("""\bacapella\b|\ba\s*cappella\b"""),
        Variant.EXTENDED to Regex("""\bextended\b|\b1\s*hour\b|\bloop(?:ed)?\b"""),
    )

    /** Every version marker in [title], lower-case matching. */
    fun variants(title: String?): Set<Variant> {
        val t = title?.lowercase() ?: return emptySet()
        return patterns.filter { (_, rx) -> rx.containsMatchIn(t) }.mapTo(LinkedHashSet()) { it.first }
    }

    private val bracketed = Regex("""[\(\[\{【][^\)\]\}】]*[\)\]\}】]""")
    private val feat = Regex("""\b(?:feat\.?|ft\.?|featuring|prod\.?(?:\s+by)?|w/)\s+.*$""")
    private val marker = Regex(patterns.joinToString("|") { "(?:${it.second.pattern})" })

    /**
     * The song under its versions: brackets, "feat." credits and version words dropped, an "Artist - " prefix
     * taken off, what is left squeezed to letters and digits. "Song (Slowed + Reverb)" and "Artist - song [sped up]"
     * both give "song".
     */
    fun baseTitle(title: String?): String {
        var t = (title ?: "").lowercase()
        t = bracketed.replace(t, " ")
        // "Artist - Song": the song is after the dash; a version suffix after a second dash goes too.
        val parts = t.split(Regex("""\s[-–—|]\s"""))
        t = when {
            parts.size >= 3 -> parts[1]
            parts.size == 2 -> if (marker.containsMatchIn(parts[1])) parts[0] else parts[1]
            else -> t
        }
        t = feat.replace(t, " ")
        t = marker.replace(t, " ")
        return t.filter { it.isLetterOrDigit() || it.isWhitespace() }.trim().replace(Regex("""\s+"""), " ")
    }

    fun tempo(bpm: Int?): Tempo? = when {
        bpm == null || bpm <= 0 -> null
        bpm < 95 -> Tempo.SLOW
        bpm < 120 -> Tempo.MID
        bpm < 145 -> Tempo.FAST
        else -> Tempo.VERY_FAST
    }

    fun genre(track: Track): String? = track.genre?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it.length <= 40 }

    /** The features the wave scores: genre, tempo band and every version marker. */
    internal fun features(track: Track, bpm: Int?): List<String> = buildList {
        genre(track)?.let { add("g:$it") }
        tempo(bpm)?.let { add("t:${it.name}") }
        val v = variants(track.title)
        if (v.isEmpty()) add("v:original") else v.forEach { add("v:${it.key}") }
    }
}

/**
 * The wave's reading of the listener (desktop tester's list, 48 and 51), on two clocks:
 *
 *  - the long term, kept between sessions: artists, genres, tempo bands and versions the listener likes, finishes,
 *    puts on repeat, or leaves;
 *  - the session, in memory: what they want right now. A skip mostly lands here. Skipping a fast song does not mean
 *    fast songs are disliked, only that one is not wanted now, so the session moves quickly and forgets quickly
 *    (every new event fades the older ones), while the long term moves a little.
 *
 * [score] blends the two; the player reorders what is left of the wave with it after every event, so the next songs
 * follow the mood instead of a batch planned twenty songs ago.
 */
object WaveTaste {

    private const val KEY_FEATURES = "wave_feature_scores"
    private const val MAX_FEATURES = 600
    private const val SESSION_FADE = 0.8f

    private val gson = Gson()
    private fun prefs(): android.content.SharedPreferences? =
        runCatching { KittyTuneApp.instance.getSharedPreferences("wave_prefs", Context.MODE_PRIVATE) }.getOrNull()

    private val longTerm: LinkedHashMap<String, Float> by lazy {
        runCatching {
        prefs()?.getString(KEY_FEATURES, null)?.let {
            gson.fromJson<LinkedHashMap<String, Float>>(it, object : TypeToken<LinkedHashMap<String, Float>>() {}.type)
        }
    }.getOrNull() ?: LinkedHashMap()
    }
    private val session = HashMap<String, Float>()
    private val sessionBases = HashSet<String>()

    /**
     * What a version is worth before the listener has said anything: SoundCloud's sea of slowed, sped-up and
     * nightcore uploads stays out of the way until the listener likes one.
     */
    private fun prior(feature: String): Float = when (feature) {
        "v:slowed", "v:sped", "v:nightcore", "v:reverb", "v:extended" -> -1.2f
        "v:remix" -> -0.3f
        "v:instrumental", "v:acapella", "v:cover" -> -0.5f
        else -> 0f
    }

    /** A new wave: the mood starts over, the long term stays. */
    private fun artistKey(track: Track): String =
        (track.displayArtist.ifBlank { track.user?.username.orEmpty() }).trim().lowercase()

    @Synchronized
    fun startSession() {
        session.clear()
        sessionBases.clear()
    }

    @Synchronized
    fun score(track: Track, bpm: Int?): Float {
        // No artist name: nothing to learn about the artist, and every such song would share one score.
        val artist = artistKey(track).takeIf { it.isNotEmpty() }?.let { "a:$it" }
        var s = WaveFeedback.artistScore(track) + (artist?.let { session[it] } ?: 0f)
        for (f in WaveTraits.features(track, bpm)) {
            val learned = longTerm[f]
            s += 0.5f * (learned ?: prior(f)) + (session[f] ?: 0f)
        }
        return s
    }

    /** Too far from what the listener wants right now to keep in the queue. */
    fun isOffMood(track: Track, bpm: Int?): Boolean = score(track, bpm) <= -2.5f

    /**
     * One version per song: drops from [tracks] every song already in this wave under another version, or twice in
     * the list, keeping the best-scored version. Remembers what it kept.
     */
    @Synchronized
    fun distinctVersions(tracks: List<Track>, bpm: (Track) -> Int? = { null }): List<Track> {
        val best = LinkedHashMap<String, Track>()
        for (t in tracks) {
            val base = WaveTraits.baseTitle(t.title).ifEmpty { "id:${t.id}" }
            if (base in sessionBases) continue
            val held = best[base]
            if (held == null || score(t, bpm(t)) > score(held, bpm(held))) best[base] = t
        }
        sessionBases += best.keys
        return tracks.filter { it in best.values }
    }

    /** Marks songs as part of this wave already (the first ones, the album a wave started from). */
    @Synchronized
    fun noteQueued(tracks: List<Track>) {
        tracks.forEach { t -> WaveTraits.baseTitle(t.title).takeIf { it.isNotEmpty() }?.let(sessionBases::add) }
    }

    enum class Event(val session: Float, val longTerm: Float) {
        LIKED(1.5f, 0.6f),
        REPEATED(1.2f, 0.5f),
        COMPLETED(0.6f, 0.15f),
        SKIPPED_EARLY(-1.2f, -0.1f),
        SKIPPED(-0.6f, -0.05f),
        DISLIKED(-1.5f, -0.5f),
    }

    @Synchronized
    fun record(track: Track, bpm: Int?, event: Event) {
        // Older moods fade with every new event.
        val it = session.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.setValue(e.value * SESSION_FADE)
            if (kotlin.math.abs(e.value) < 0.05f) it.remove()
        }
        val features = WaveTraits.features(track, bpm)
        artistKey(track).takeIf { it.isNotEmpty() }?.let { "a:$it" }?.let { artist ->
            session[artist] = ((session[artist] ?: 0f) + event.session).coerceIn(-4f, 4f)
        }
        for (f in features) {
            session[f] = ((session[f] ?: 0f) + event.session * 0.8f).coerceIn(-4f, 4f)
            val start = longTerm.remove(f) ?: prior(f)
            longTerm[f] = (start + event.longTerm).coerceIn(-5f, 5f)
        }
        while (longTerm.size > MAX_FEATURES) longTerm.remove(longTerm.keys.first())
        prefs()?.edit()?.putString(KEY_FEATURES, gson.toJson(longTerm))?.apply()
    }

    /**
     * [upcoming] in the order the wave now wants, the songs it no longer wants removed. Mostly by [score], with the
     * engine's order kept among near-equals so the wave does not turn into one artist.
     */
    fun reshape(upcoming: List<Track>, bpm: (Track) -> Int?): Pair<List<Track>, List<Track>> {
        val (keep, drop) = upcoming.partition { !isOffMood(it, bpm(it)) }
        val ranked = keep.withIndex()
            .sortedByDescending { (i, t) -> score(t, bpm(t)) - i * 0.05f }
            .map { it.value }
        return MyWave.interleave(ranked, emptyList(), 0f) to drop
    }
}
