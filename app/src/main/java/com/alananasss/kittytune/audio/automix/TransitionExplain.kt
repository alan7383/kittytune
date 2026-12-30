package com.alananasss.kittytune.audio.automix

object TransitionExplain {

    data class Explanation(
        val code: String,
        val category: RefusalCategory,
        val detail: String,
    )

    internal fun refusalFor(verdict: GateVerdict): Explanation? {
        val ceiling = verdict.transitionClass
        if (ceiling > TransitionClass.SILENCE_TRIM) return null
        val veto = verdict.gates.lastOrNull { gate ->
            gate.severity == GateSeverity.VETO && gate.maximumClass <= TransitionClass.SILENCE_TRIM
        } ?: verdict.gates.firstOrNull { it.severity == GateSeverity.VETO }
        return veto?.let { gate ->
            Explanation(
                code = gate.code.name.lowercase().replace('_', '-'),
                category = gate.code.category,
                detail = gate.detail,
            )
        } ?: Explanation(
            code = "confidence-${ceiling.name.lowercase()}",
            category = RefusalCategory.CONFIDENCE,
            detail = "best blend only reached %.2f confidence".format(verdict.confidence),
        )
    }
}
