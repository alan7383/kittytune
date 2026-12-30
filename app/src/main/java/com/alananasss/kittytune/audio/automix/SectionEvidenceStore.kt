package com.alananasss.kittytune.audio.automix

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

object SectionEvidenceStore {

    data class Entry(
        val sections: List<OnnxSectionTracker.Section>,
        val energy: List<BeatAnalyzer.EnergySegment>,
        val silence: List<LongRange>,
    )

    private const val PREFS = "automix_section_evidence_v1"
    private const val PART_SEP = "|"

    private val cache = ConcurrentHashMap<String, Entry>()
    @Volatile private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        thread(name = "SectionEvidenceStore", isDaemon = true) {
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            p.all.forEach { (key, value) ->
                decode(value as? String)?.let { cache.putIfAbsent(key, it) }
            }
            prefs = p
        }
    }

    fun get(songId: String?): Entry? {
        if (songId.isNullOrBlank()) return null
        cache[songId]?.let { return it }
        val raw = prefs?.getString(songId, null) ?: return null
        return decode(raw)?.also { cache[songId] = it }
    }

    fun put(
        songId: String?,
        sections: List<OnnxSectionTracker.Section>,
        energy: List<BeatAnalyzer.EnergySegment>,
        silence: List<LongRange>,
    ) {
        if (songId.isNullOrBlank()) return
        if (sections.isEmpty() && energy.isEmpty() && silence.isEmpty()) return
        val entry = Entry(sections = sections, energy = energy, silence = silence)
        cache[songId] = entry
        prefs?.edit()?.putString(songId, encode(entry))?.apply()
    }

    fun remove(songId: String?) {
        if (songId.isNullOrBlank()) return
        cache.remove(songId)
        prefs?.edit()?.remove(songId)?.apply()
    }

    fun clear() {
        cache.clear()
        prefs?.edit()?.clear()?.apply()
    }

    private fun encode(entry: Entry): String {
        val sec = EvidenceCodec.encodeSections(entry.sections)
        val ene = EvidenceCodec.encodeEnergy(entry.energy)
        val sil = EvidenceCodec.encodeSilence(entry.silence)
        return "$sec$PART_SEP$ene$PART_SEP$sil"
    }

    private fun decode(raw: String?): Entry? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(PART_SEP)
        val sections = EvidenceCodec.decodeSections(parts.getOrNull(0))
        val energy = EvidenceCodec.decodeEnergy(parts.getOrNull(1))
        val silence = EvidenceCodec.decodeSilence(parts.getOrNull(2))
        if (sections.isEmpty() && energy.isEmpty() && silence.isEmpty()) return null
        return Entry(sections = sections, energy = energy, silence = silence)
    }
}
