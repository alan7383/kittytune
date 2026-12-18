package com.alananasss.kittytune.ui.player.audio

import androidx.media3.common.audio.AudioProcessor
import com.alananasss.kittytune.ui.player.AudioEffectsState
import com.alananasss.kittytune.ui.player.EqualizerState

/**
 * One complete set of the creative effects and the equalizer, configured from the player's state.
 *
 * The player owns one per deck and the "export with effects" renderer builds its own: both configure
 * them through [applyEffects]/[applyEqualizer], so a file sounds like what was heard, by construction.
 */
class FxDeck {
    val eightD = EightDAudioProcessor()
    val fx = FxAudioProcessor()
    val reverb = ReverbAudioProcessor()
    val earrape = EarrapeAudioProcessor()
    val mono = MonoAudioProcessor()
    val vintageMp3 = VintageMp3AudioProcessor()
    val vocalRemover = VocalRemoverAudioProcessor()
    val vocalBoost = VocalBoostAudioProcessor()
    val flanger = FlangerAudioProcessor()
    val partyNextDoor = PartyNextDoorAudioProcessor()
    val superWide = SuperWideAudioProcessor()
    val vinylLoFi = VinylLoFiAudioProcessor()
    val phaser = PhaserAudioProcessor()
    val megaphone = MegaphoneRadioAudioProcessor()
    val robotVocoder = RobotVocoderAudioProcessor()
    val chorus = ChorusAudioProcessor()
    val underwater = UnderwaterAudioProcessor()
    val tranceGate = TranceGateAudioProcessor()
    val pingPongDelay = PingPongDelayAudioProcessor()
    val chiptune = ChiptuneAudioProcessor()
    val shimmerReverb = ShimmerReverbAudioProcessor()
    val rotarySpeaker = RotarySpeakerAudioProcessor()
    val tapeSaturation = TapeSaturationAudioProcessor()
    val subOctaver = SubOctaverAudioProcessor()
    val emptyMall = EmptyMallAudioProcessor()
    val gramophone = GramophoneAudioProcessor()
    val reverseEcho = ReverseEchoAudioProcessor()
    val stadium = StadiumAudioProcessor()
    val cassetteWalkman = CassetteWalkmanAudioProcessor()
    val asmrVocal = AsmrVocalAudioProcessor()
    val nightDrive = NightDriveAudioProcessor()
    val equalizer = EqualizerAudioProcessor()

    // Owned by this deck's control caller; PCM state remains owned by each processor.
    internal var appliedEffects: AudioEffectsState? = null
        private set

    @Volatile private var target: AudioEffectsState? = null
    private var ramping = false
    private var fraction = 1f
    private enum class Control {
        eightDSpeed,
        reverbIntensity,
        earrapeIntensity,
        vocalRemoverLevel,
        vocalBoostIntensity,
        flangerIntensity,
        flangerSpeed,
        partyNextDoorIsolation,
        partyNextDoorReverb,
        partyNextDoorBassRumble,
        superWideWidth,
        superWideDepth,
        vinylCrackles,
        vinylFlutter,
        phaserSpeed,
        phaserFeedback,
        megaphoneDrive,
        robotFrequency,
        robotMix,
        chorusRate,
        chorusDepth,
        underwaterDepth,
        underwaterBubbles,
        tranceGateSpeed,
        tranceGatePattern,
        tranceGateMix,
        pingPongFeedback,
        shimmerSize,
        shimmerMix,
        rotarySpeed,
        rotaryDepth,
        tapeWarmth,
        tapeExciter,
        subOctaverLevel,
        subOctaverCutoff,
        emptyMallDistance,
        emptyMallReverb,
        gramophoneAge,
        gramophoneHorn,
        reverseEchoFeedback,
        stadiumSize,
        stadiumAtmosphere,
        walkmanDrive,
        walkmanHiss,
        asmrProximity,
        asmrAir,
        nightDriveCabin,
        nightDriveRoad,
    }
    private val controls = FloatArray(Control.entries.size)

    private inline fun smooth(control: Control, value: Float, set: (Float) -> Unit) {
        val slot = control.ordinal
        val old = controls[slot]
        if (appliedEffects != null && old == value) return
        val next = if (fraction == 1f || kotlin.math.abs(value - old) < 0.0001f) value
            else old + (value - old) * fraction
        controls[slot] = next
        if (next != value) ramping = true
        set(next)
    }

    fun publish(state: AudioEffectsState) {
        target = state
    }

    internal fun beginBlock(frames: Int, sampleRate: Int) {
        val state = target ?: return
        if (!ramping && appliedEffects === state) return
        fraction = if (appliedEffects == null) 1f else
            (frames.toFloat() / (sampleRate * 0.025f)).coerceIn(0.01f, 1f)
        ramping = false
        update(state)
    }

    // Export has no producer racing the PCM thread. Start directly at the saved value.
    fun applyEffects(state: AudioEffectsState) {
        fraction = 1f
        update(state)
    }

    private fun update(state: AudioEffectsState) {
        val previous = appliedEffects
        eightD.apply {
            if (previous == null || previous.is8DEnabled != state.is8DEnabled) setEnabled(state.is8DEnabled)
            smooth(Control.eightDSpeed, state.eightDSpeed) { setSpeed(it) }
        }
        fx.apply {
            if (previous == null || previous.isMuffledEnabled != state.isMuffledEnabled || previous.isBassBoostEnabled != state.isBassBoostEnabled) setEffects(state.isMuffledEnabled, state.isBassBoostEnabled)
            if (previous == null || previous.bassBoostIntensity != state.bassBoostIntensity) setBassBoostGain(state.bassBoostIntensity)
            if (previous == null || previous.muffledIntensity != state.muffledIntensity) setMuffledCutoff(state.muffledIntensity)
        }
        reverb.apply {
            if (previous == null || previous.isReverbEnabled != state.isReverbEnabled) setEnabled(state.isReverbEnabled)
            smooth(Control.reverbIntensity, state.reverbIntensity) { setDecay(it) }
        }
        earrape.apply {
            if (previous == null || previous.isEarrapeEnabled != state.isEarrapeEnabled) setEnabled(state.isEarrapeEnabled)
            smooth(Control.earrapeIntensity, state.earrapeIntensity) { setIntensity(it) }
        }
        mono.apply {
            if (previous == null || previous.isMonoEnabled != state.isMonoEnabled) setEnabled(state.isMonoEnabled)
        }
        vintageMp3.apply {
            if (previous == null || previous.isVintageMp3Enabled != state.isVintageMp3Enabled) setEnabled(state.isVintageMp3Enabled)
            if (previous == null || previous.vintageMp3Compression != state.vintageMp3Compression) setCompression(state.vintageMp3Compression)
        }
        vocalRemover.apply {
            if (previous == null || previous.isVocalRemoverEnabled != state.isVocalRemoverEnabled) setEnabled(state.isVocalRemoverEnabled)
            smooth(Control.vocalRemoverLevel, state.vocalRemoverLevel) { setSuppressionLevel(it) }
        }
        vocalBoost.apply {
            if (previous == null || previous.isVocalBoostEnabled != state.isVocalBoostEnabled) setEnabled(state.isVocalBoostEnabled)
            smooth(Control.vocalBoostIntensity, state.vocalBoostIntensity) { setIntensity(it) }
        }
        flanger.apply {
            if (previous == null || previous.isFlangerEnabled != state.isFlangerEnabled) setEnabled(state.isFlangerEnabled)
            smooth(Control.flangerIntensity, state.flangerIntensity) { setIntensity(it) }
            smooth(Control.flangerSpeed, state.flangerSpeed) { setSpeed(it) }
        }
        partyNextDoor.apply {
            if (previous == null || previous.isPartyNextDoorEnabled != state.isPartyNextDoorEnabled) setEnabled(state.isPartyNextDoorEnabled)
            smooth(Control.partyNextDoorIsolation, state.partyNextDoorIsolation) { setIsolation(it) }
            smooth(Control.partyNextDoorReverb, state.partyNextDoorReverb) { setReverb(it) }
            smooth(Control.partyNextDoorBassRumble, state.partyNextDoorBassRumble) { setBassRumble(it) }
        }
        superWide.apply {
            if (previous == null || previous.isSuperWideEnabled != state.isSuperWideEnabled) setEnabled(state.isSuperWideEnabled)
            smooth(Control.superWideWidth, state.superWideWidth) { setWidth(it) }
            smooth(Control.superWideDepth, state.superWideDepth) { setDepth(it) }
        }
        vinylLoFi.apply {
            if (previous == null || previous.isVinylLoFiEnabled != state.isVinylLoFiEnabled) setEnabled(state.isVinylLoFiEnabled)
            smooth(Control.vinylCrackles, state.vinylCrackles) { setCrackles(it) }
            smooth(Control.vinylFlutter, state.vinylFlutter) { setFlutter(it) }
        }
        phaser.apply {
            if (previous == null || previous.isPhaserEnabled != state.isPhaserEnabled) setEnabled(state.isPhaserEnabled)
            smooth(Control.phaserSpeed, state.phaserSpeed) { setSpeed(it) }
            smooth(Control.phaserFeedback, state.phaserFeedback) { setFeedback(it) }
        }
        megaphone.apply {
            if (previous == null || previous.isMegaphoneEnabled != state.isMegaphoneEnabled) setEnabled(state.isMegaphoneEnabled)
            if (previous == null || previous.megaphoneTone != state.megaphoneTone) setTone(state.megaphoneTone)
            smooth(Control.megaphoneDrive, state.megaphoneDrive) { setDrive(it) }
        }
        robotVocoder.apply {
            if (previous == null || previous.isRobotVocoderEnabled != state.isRobotVocoderEnabled) setEnabled(state.isRobotVocoderEnabled)
            smooth(Control.robotFrequency, state.robotFrequency) { setFrequency(it) }
            smooth(Control.robotMix, state.robotMix) { setMix(it) }
        }
        chorus.apply {
            if (previous == null || previous.isChorusEnabled != state.isChorusEnabled) setEnabled(state.isChorusEnabled)
            smooth(Control.chorusRate, state.chorusRate) { setRate(it) }
            smooth(Control.chorusDepth, state.chorusDepth) { setDepth(it) }
        }
        underwater.apply {
            if (previous == null || previous.isUnderwaterEnabled != state.isUnderwaterEnabled) setEnabled(state.isUnderwaterEnabled)
            smooth(Control.underwaterDepth, state.underwaterDepth) { setDepth(it) }
            smooth(Control.underwaterBubbles, state.underwaterBubbles) { setBubbles(it) }
        }
        tranceGate.apply {
            if (previous == null || previous.isTranceGateEnabled != state.isTranceGateEnabled) setEnabled(state.isTranceGateEnabled)
            smooth(Control.tranceGateSpeed, state.tranceGateSpeed) { setSpeed(it) }
            smooth(Control.tranceGatePattern, state.tranceGatePattern) { setPattern(it) }
            smooth(Control.tranceGateMix, state.tranceGateMix) { setMix(it) }
        }
        pingPongDelay.apply {
            if (previous == null || previous.isPingPongDelayEnabled != state.isPingPongDelayEnabled) setEnabled(state.isPingPongDelayEnabled)
            if (previous == null || previous.pingPongDelayTime != state.pingPongDelayTime) setDelayTime(state.pingPongDelayTime)
            smooth(Control.pingPongFeedback, state.pingPongFeedback) { setFeedback(it) }
        }
        chiptune.apply {
            if (previous == null || previous.isChiptuneEnabled != state.isChiptuneEnabled) setEnabled(state.isChiptuneEnabled)
            if (previous == null || previous.chiptuneBits != state.chiptuneBits) setBits(state.chiptuneBits)
            if (previous == null || previous.chiptuneSampleRate != state.chiptuneSampleRate) setSampleRateDown(state.chiptuneSampleRate)
        }
        shimmerReverb.apply {
            if (previous == null || previous.isShimmerReverbEnabled != state.isShimmerReverbEnabled) setEnabled(state.isShimmerReverbEnabled)
            smooth(Control.shimmerSize, state.shimmerSize) { setSize(it) }
            smooth(Control.shimmerMix, state.shimmerMix) { setShimmerMix(it) }
        }
        rotarySpeaker.apply {
            if (previous == null || previous.isRotarySpeakerEnabled != state.isRotarySpeakerEnabled) setEnabled(state.isRotarySpeakerEnabled)
            smooth(Control.rotarySpeed, state.rotarySpeed) { setSpeed(it) }
            smooth(Control.rotaryDepth, state.rotaryDepth) { setDepth(it) }
        }
        tapeSaturation.apply {
            if (previous == null || previous.isTapeSaturationEnabled != state.isTapeSaturationEnabled) setEnabled(state.isTapeSaturationEnabled)
            smooth(Control.tapeWarmth, state.tapeWarmth) { setWarmth(it) }
            smooth(Control.tapeExciter, state.tapeExciter) { setExciter(it) }
        }
        subOctaver.apply {
            if (previous == null || previous.isSubOctaverEnabled != state.isSubOctaverEnabled) setEnabled(state.isSubOctaverEnabled)
            smooth(Control.subOctaverLevel, state.subOctaverLevel) { setSubLevel(it) }
            smooth(Control.subOctaverCutoff, state.subOctaverCutoff) { setSubCutoff(it) }
        }
        emptyMall.apply {
            if (previous == null || previous.isEmptyMallEnabled != state.isEmptyMallEnabled) setEnabled(state.isEmptyMallEnabled)
            smooth(Control.emptyMallDistance, state.emptyMallDistance) { setDistance(it) }
            smooth(Control.emptyMallReverb, state.emptyMallReverb) { setGlassReverb(it) }
        }
        gramophone.apply {
            if (previous == null || previous.isGramophoneEnabled != state.isGramophoneEnabled) setEnabled(state.isGramophoneEnabled)
            smooth(Control.gramophoneAge, state.gramophoneAge) { setShellacAge(it) }
            smooth(Control.gramophoneHorn, state.gramophoneHorn) { setHornResonance(it) }
        }
        reverseEcho.apply {
            if (previous == null || previous.isReverseEchoEnabled != state.isReverseEchoEnabled) setEnabled(state.isReverseEchoEnabled)
            if (previous == null || previous.reverseEchoTime != state.reverseEchoTime) setTime(state.reverseEchoTime)
            smooth(Control.reverseEchoFeedback, state.reverseEchoFeedback) { setFeedback(it) }
        }
        stadium.apply {
            if (previous == null || previous.isStadiumEnabled != state.isStadiumEnabled) setEnabled(state.isStadiumEnabled)
            smooth(Control.stadiumSize, state.stadiumSize) { setStadiumSize(it) }
            smooth(Control.stadiumAtmosphere, state.stadiumAtmosphere) { setAtmosphere(it) }
        }
        cassetteWalkman.apply {
            if (previous == null || previous.isWalkmanEnabled != state.isWalkmanEnabled) setEnabled(state.isWalkmanEnabled)
            smooth(Control.walkmanDrive, state.walkmanDrive) { setDrive(it) }
            smooth(Control.walkmanHiss, state.walkmanHiss) { setTapeHiss(it) }
        }
        asmrVocal.apply {
            if (previous == null || previous.isAsmrVocalEnabled != state.isAsmrVocalEnabled) setEnabled(state.isAsmrVocalEnabled)
            smooth(Control.asmrProximity, state.asmrProximity) { setProximity(it) }
            smooth(Control.asmrAir, state.asmrAir) { setAirSheen(it) }
        }
        nightDrive.apply {
            if (previous == null || previous.isNightDriveEnabled != state.isNightDriveEnabled) setEnabled(state.isNightDriveEnabled)
            smooth(Control.nightDriveCabin, state.nightDriveCabin) { setCabinWidth(it) }
            smooth(Control.nightDriveRoad, state.nightDriveRoad) { setRoadRumble(it) }
        }
        appliedEffects = state
    }

    fun applyEqualizer(state: EqualizerState) {
        equalizer.setParameters(state.isEnabled, state.preampDb, state.bandGainsDb.toFloatArray())
    }

    internal fun creativeChain() = PlayerEffectsAudioProcessor(
        processors().filterIsInstance<BypassableAudioProcessor>().toTypedArray(), this
    )

    /** In the player's order (see MusicManager's sink), for an offline chain. */
    fun processors(): List<AudioProcessor> = listOf(
        equalizer, vocalRemover, vocalBoost, tapeSaturation, subOctaver, chorus, flanger, phaser, rotarySpeaker, robotVocoder, tranceGate, underwater, partyNextDoor, emptyMall, superWide, pingPongDelay, reverseEcho, stadium, cassetteWalkman, asmrVocal, nightDrive, fx, reverb, shimmerReverb, eightD, earrape, mono, vinylLoFi, gramophone, megaphone, chiptune, vintageMp3,
    )
}
