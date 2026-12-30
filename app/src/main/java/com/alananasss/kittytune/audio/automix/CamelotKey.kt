package com.alananasss.kittytune.audio.automix

import kotlin.math.abs

data class CamelotKey(val number: Int, val mode: CamelotMode) {

    init {
        require(number in 1..12) { "Camelot number must be in 1..12, got: $number" }
    }

    val code: String get() = "$number${mode.letter}"

    val formatted: String get() = code

    val letter: Char get() = mode.letter
    val isMinor: Boolean get() = mode == CamelotMode.MINOR
    val isMajor: Boolean get() = !isMinor

    val pitchClass: Int
        get() = ((if (isMinor) 8 else 11) + (number - 1) * 7) % 12

    val standardName: String
        get() = (if (isMinor) MINOR_NAMES else MAJOR_NAMES)[number - 1]

    val altName: String
        get() = (if (isMinor) MINOR_ALT_NAMES else MAJOR_ALT_NAMES)[number - 1]

    val badgeColor: Long get() = when (number) {
        1 -> 0xFF4A90E2
        2 -> 0xFF357ABD
        3 -> 0xFF2ECC71
        4 -> 0xFF27AE60
        5 -> 0xFFF1C40F
        6 -> 0xFFE67E22
        7 -> 0xFFE74C3C
        8 -> 0xFFC0392B
        9 -> 0xFF9B59B6
        10 -> 0xFF8E44AD
        11 -> 0xFF2980B9
        12 -> 0xFF16A085
        else -> 0xFF7F8C8D
    }

    fun harmonicDistanceTo(other: CamelotKey): Int {
        val d = abs(number - other.number)
        return minOf(d, 12 - d)
    }

    fun wheelDiff(other: CamelotKey): Int = harmonicDistanceTo(other)

    fun distanceTo(other: CamelotKey): Int {
        if (this == other) return 0
        val numDiff = wheelDiff(other)
        val letterDiff = if (mode == other.mode) 0 else 1

        return when {
            numDiff == 0 && letterDiff == 1 -> 1
            numDiff == 1 && letterDiff == 0 -> 1
            numDiff == 1 && letterDiff == 1 -> 2
            numDiff == 2 && letterDiff == 0 -> 2
            else -> numDiff + letterDiff
        }
    }

    fun isHarmonicWith(other: CamelotKey): Boolean = distanceTo(other) <= 1

    fun isExactMatch(other: CamelotKey): Boolean = this == other

    fun isRelativeMajorMinor(other: CamelotKey): Boolean =
        number == other.number && mode != other.mode

    fun isAdjacentOnWheel(other: CamelotKey): Boolean =
        mode == other.mode && wheelDiff(other) == 1

    fun compatibilityScore(other: CamelotKey): Float = when (distanceTo(other)) {
        0 -> 1.0f
        1 -> if (isRelativeMajorMinor(other)) 0.95f else 0.90f
        2 -> 0.65f
        3 -> 0.30f
        else -> 0.0f
    }

    companion object {
        private val MINOR_NAMES = arrayOf("Abm", "Ebm", "Bbm", "Fm", "Cm", "Gm", "Dm", "Am", "Em", "Bm", "F#m", "Dbm")
        private val MINOR_ALT_NAMES = arrayOf("G#m", "D#m", "A#m", "Fm", "Cm", "Gm", "Dm", "Am", "Em", "Bm", "Gbm", "C#m")
        private val MAJOR_NAMES = arrayOf("B", "F#", "Db", "Ab", "Eb", "Bb", "F", "C", "G", "D", "A", "E")
        private val MAJOR_ALT_NAMES = arrayOf("B", "Gb", "C#", "G#", "D#", "A#", "F", "C", "G", "D", "A", "E")

        val ALL: List<CamelotKey> by lazy {
            CamelotMode.entries.flatMap { m -> (1..12).map { CamelotKey(it, m) } }
        }

        fun parse(code: String?): CamelotKey? {
            if (code == null) return null
            val text = code.trim().uppercase()
            if (text.length !in 2..3) return null
            val number = text.dropLast(1).toIntOrNull() ?: return null
            if (number !in 1..12) return null
            return when (text.last()) {
                'A' -> CamelotKey(number, CamelotMode.MINOR)
                'B' -> CamelotKey(number, CamelotMode.MAJOR)
                else -> null
            }
        }

        fun fromPitchClass(pitchClass: Int, isMinor: Boolean): CamelotKey? {
            val pc = ((pitchClass % 12) + 12) % 12
            return ALL.find { it.pitchClass == pc && it.isMinor == isMinor }
        }

        fun fromKeyString(raw: String?): CamelotKey? {
            if (raw.isNullOrBlank()) return null
            val clean = raw.trim().uppercase()
                .replace("♭", "B")
                .replace("♯", "#")

            parse(clean)?.let { return it }

            var s = clean
                .replace("MAJOR", "MAJ")
                .replace("MINOR", "M")
                .replace("MIN", "M")
                .replace("DUR", "MAJ")
                .replace("MOLL", "M")
                .replace(" ", "")

            val isMinor = s.endsWith("M") && !s.endsWith("MAJ")
            s = if (isMinor) s.removeSuffix("M") else s.removeSuffix("MAJ")

            val pitchClass = when (s) {
                "C", "B#" -> 0
                "C#", "DB" -> 1
                "D" -> 2
                "D#", "EB" -> 3
                "E", "FB" -> 4
                "F", "E#" -> 5
                "F#", "GB" -> 6
                "G" -> 7
                "G#", "AB" -> 8
                "A" -> 9
                "A#", "BB" -> 10
                "B", "CB" -> 11
                else -> return null
            }

            return fromPitchClass(pitchClass, isMinor)
        }
    }
}

enum class CamelotMode(val letter: Char) {
    MINOR('A'),
    MAJOR('B'),
}
