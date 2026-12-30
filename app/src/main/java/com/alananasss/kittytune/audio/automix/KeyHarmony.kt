package com.alananasss.kittytune.audio.automix

internal object KeyHarmony {

    enum class Fit { SAME, NEIGHBOUR, DIAGONAL, LIFT, CLASH, UNKNOWN }

    fun between(outCode: String?, inCode: String?): Fit {
        val out = CamelotKey.parse(outCode) ?: return Fit.UNKNOWN
        val into = CamelotKey.parse(inCode) ?: return Fit.UNKNOWN
        val step = out.harmonicDistanceTo(into)
        val sameLetter = out.mode == into.mode
        val up = (into.number - out.number + 12) % 12
        return when {
            step == 0 -> Fit.SAME
            step == 1 -> if (sameLetter) Fit.NEIGHBOUR else Fit.DIAGONAL
            sameLetter && up == 2 -> Fit.LIFT
            else -> Fit.CLASH
        }
    }
}
