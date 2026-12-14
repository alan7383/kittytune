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
    private var appliedEffects: AudioEffectsState? = null

    fun applyEffects(state: AudioEffectsState) {
        val previous = appliedEffects
        eightD.apply {
            if (previous == null || previous.is8DEnabled != state.is8DEnabled) setEnabled(state.is8DEnabled)
            if (previous == null || previous.eightDSpeed != state.eightDSpeed) setSpeed(state.eightDSpeed)
        }
        fx.apply {
            if (previous == null || previous.isMuffledEnabled != state.isMuffledEnabled || previous.isBassBoostEnabled != state.isBassBoostEnabled) setEffects(state.isMuffledEnabled, state.isBassBoostEnabled)
            if (previous == null || previous.bassBoostIntensity != state.bassBoostIntensity) setBassBoostGain(state.bassBoostIntensity)
            if (previous == null || previous.muffledIntensity != state.muffledIntensity) setMuffledCutoff(state.muffledIntensity)
        }
        reverb.apply {
            if (previous == null || previous.isReverbEnabled != state.isReverbEnabled) setEnabled(state.isReverbEnabled)
            if (previous == null || previous.reverbIntensity != state.reverbIntensity) setDecay(state.reverbIntensity)
        }
        earrape.apply {
            if (previous == null || previous.isEarrapeEnabled != state.isEarrapeEnabled) setEnabled(state.isEarrapeEnabled)
            if (previous == null || previous.earrapeIntensity != state.earrapeIntensity) setIntensity(state.earrapeIntensity)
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
            if (previous == null || previous.vocalRemoverLevel != state.vocalRemoverLevel) setSuppressionLevel(state.vocalRemoverLevel)
        }
        vocalBoost.apply {
            if (previous == null || previous.isVocalBoostEnabled != state.isVocalBoostEnabled) setEnabled(state.isVocalBoostEnabled)
            if (previous == null || previous.vocalBoostIntensity != state.vocalBoostIntensity) setIntensity(state.vocalBoostIntensity)
        }
        flanger.apply {
            if (previous == null || previous.isFlangerEnabled != state.isFlangerEnabled) setEnabled(state.isFlangerEnabled)
            if (previous == null || previous.flangerIntensity != state.flangerIntensity) setIntensity(state.flangerIntensity)
            if (previous == null || previous.flangerSpeed != state.flangerSpeed) setSpeed(state.flangerSpeed)
        }
        partyNextDoor.apply {
            if (previous == null || previous.isPartyNextDoorEnabled != state.isPartyNextDoorEnabled) setEnabled(state.isPartyNextDoorEnabled)
            if (previous == null || previous.partyNextDoorIsolation != state.partyNextDoorIsolation) setIsolation(state.partyNextDoorIsolation)
            if (previous == null || previous.partyNextDoorReverb != state.partyNextDoorReverb) setReverb(state.partyNextDoorReverb)
            if (previous == null || previous.partyNextDoorBassRumble != state.partyNextDoorBassRumble) setBassRumble(state.partyNextDoorBassRumble)
        }
        superWide.apply {
            if (previous == null || previous.isSuperWideEnabled != state.isSuperWideEnabled) setEnabled(state.isSuperWideEnabled)
            if (previous == null || previous.superWideWidth != state.superWideWidth) setWidth(state.superWideWidth)
            if (previous == null || previous.superWideDepth != state.superWideDepth) setDepth(state.superWideDepth)
        }
        vinylLoFi.apply {
            if (previous == null || previous.isVinylLoFiEnabled != state.isVinylLoFiEnabled) setEnabled(state.isVinylLoFiEnabled)
            if (previous == null || previous.vinylCrackles != state.vinylCrackles) setCrackles(state.vinylCrackles)
            if (previous == null || previous.vinylFlutter != state.vinylFlutter) setFlutter(state.vinylFlutter)
        }
        phaser.apply {
            if (previous == null || previous.isPhaserEnabled != state.isPhaserEnabled) setEnabled(state.isPhaserEnabled)
            if (previous == null || previous.phaserSpeed != state.phaserSpeed) setSpeed(state.phaserSpeed)
            if (previous == null || previous.phaserFeedback != state.phaserFeedback) setFeedback(state.phaserFeedback)
        }
        megaphone.apply {
            if (previous == null || previous.isMegaphoneEnabled != state.isMegaphoneEnabled) setEnabled(state.isMegaphoneEnabled)
            if (previous == null || previous.megaphoneTone != state.megaphoneTone) setTone(state.megaphoneTone)
            if (previous == null || previous.megaphoneDrive != state.megaphoneDrive) setDrive(state.megaphoneDrive)
        }
        robotVocoder.apply {
            if (previous == null || previous.isRobotVocoderEnabled != state.isRobotVocoderEnabled) setEnabled(state.isRobotVocoderEnabled)
            if (previous == null || previous.robotFrequency != state.robotFrequency) setFrequency(state.robotFrequency)
            if (previous == null || previous.robotMix != state.robotMix) setMix(state.robotMix)
        }
        chorus.apply {
            if (previous == null || previous.isChorusEnabled != state.isChorusEnabled) setEnabled(state.isChorusEnabled)
            if (previous == null || previous.chorusRate != state.chorusRate) setRate(state.chorusRate)
            if (previous == null || previous.chorusDepth != state.chorusDepth) setDepth(state.chorusDepth)
        }
        underwater.apply {
            if (previous == null || previous.isUnderwaterEnabled != state.isUnderwaterEnabled) setEnabled(state.isUnderwaterEnabled)
            if (previous == null || previous.underwaterDepth != state.underwaterDepth) setDepth(state.underwaterDepth)
            if (previous == null || previous.underwaterBubbles != state.underwaterBubbles) setBubbles(state.underwaterBubbles)
        }
        tranceGate.apply {
            if (previous == null || previous.isTranceGateEnabled != state.isTranceGateEnabled) setEnabled(state.isTranceGateEnabled)
            if (previous == null || previous.tranceGateSpeed != state.tranceGateSpeed) setSpeed(state.tranceGateSpeed)
            if (previous == null || previous.tranceGatePattern != state.tranceGatePattern) setPattern(state.tranceGatePattern)
            if (previous == null || previous.tranceGateMix != state.tranceGateMix) setMix(state.tranceGateMix)
        }
        pingPongDelay.apply {
            if (previous == null || previous.isPingPongDelayEnabled != state.isPingPongDelayEnabled) setEnabled(state.isPingPongDelayEnabled)
            if (previous == null || previous.pingPongDelayTime != state.pingPongDelayTime) setDelayTime(state.pingPongDelayTime)
            if (previous == null || previous.pingPongFeedback != state.pingPongFeedback) setFeedback(state.pingPongFeedback)
        }
        chiptune.apply {
            if (previous == null || previous.isChiptuneEnabled != state.isChiptuneEnabled) setEnabled(state.isChiptuneEnabled)
            if (previous == null || previous.chiptuneBits != state.chiptuneBits) setBits(state.chiptuneBits)
            if (previous == null || previous.chiptuneSampleRate != state.chiptuneSampleRate) setSampleRateDown(state.chiptuneSampleRate)
        }
        shimmerReverb.apply {
            if (previous == null || previous.isShimmerReverbEnabled != state.isShimmerReverbEnabled) setEnabled(state.isShimmerReverbEnabled)
            if (previous == null || previous.shimmerSize != state.shimmerSize) setSize(state.shimmerSize)
            if (previous == null || previous.shimmerMix != state.shimmerMix) setShimmerMix(state.shimmerMix)
        }
        rotarySpeaker.apply {
            if (previous == null || previous.isRotarySpeakerEnabled != state.isRotarySpeakerEnabled) setEnabled(state.isRotarySpeakerEnabled)
            if (previous == null || previous.rotarySpeed != state.rotarySpeed) setSpeed(state.rotarySpeed)
            if (previous == null || previous.rotaryDepth != state.rotaryDepth) setDepth(state.rotaryDepth)
        }
        tapeSaturation.apply {
            if (previous == null || previous.isTapeSaturationEnabled != state.isTapeSaturationEnabled) setEnabled(state.isTapeSaturationEnabled)
            if (previous == null || previous.tapeWarmth != state.tapeWarmth) setWarmth(state.tapeWarmth)
            if (previous == null || previous.tapeExciter != state.tapeExciter) setExciter(state.tapeExciter)
        }
        subOctaver.apply {
            if (previous == null || previous.isSubOctaverEnabled != state.isSubOctaverEnabled) setEnabled(state.isSubOctaverEnabled)
            if (previous == null || previous.subOctaverLevel != state.subOctaverLevel) setSubLevel(state.subOctaverLevel)
            if (previous == null || previous.subOctaverCutoff != state.subOctaverCutoff) setSubCutoff(state.subOctaverCutoff)
        }
        emptyMall.apply {
            if (previous == null || previous.isEmptyMallEnabled != state.isEmptyMallEnabled) setEnabled(state.isEmptyMallEnabled)
            if (previous == null || previous.emptyMallDistance != state.emptyMallDistance) setDistance(state.emptyMallDistance)
            if (previous == null || previous.emptyMallReverb != state.emptyMallReverb) setGlassReverb(state.emptyMallReverb)
        }
        gramophone.apply {
            if (previous == null || previous.isGramophoneEnabled != state.isGramophoneEnabled) setEnabled(state.isGramophoneEnabled)
            if (previous == null || previous.gramophoneAge != state.gramophoneAge) setShellacAge(state.gramophoneAge)
            if (previous == null || previous.gramophoneHorn != state.gramophoneHorn) setHornResonance(state.gramophoneHorn)
        }
        reverseEcho.apply {
            if (previous == null || previous.isReverseEchoEnabled != state.isReverseEchoEnabled) setEnabled(state.isReverseEchoEnabled)
            if (previous == null || previous.reverseEchoTime != state.reverseEchoTime) setTime(state.reverseEchoTime)
            if (previous == null || previous.reverseEchoFeedback != state.reverseEchoFeedback) setFeedback(state.reverseEchoFeedback)
        }
        stadium.apply {
            if (previous == null || previous.isStadiumEnabled != state.isStadiumEnabled) setEnabled(state.isStadiumEnabled)
            if (previous == null || previous.stadiumSize != state.stadiumSize) setStadiumSize(state.stadiumSize)
            if (previous == null || previous.stadiumAtmosphere != state.stadiumAtmosphere) setAtmosphere(state.stadiumAtmosphere)
        }
        cassetteWalkman.apply {
            if (previous == null || previous.isWalkmanEnabled != state.isWalkmanEnabled) setEnabled(state.isWalkmanEnabled)
            if (previous == null || previous.walkmanDrive != state.walkmanDrive) setDrive(state.walkmanDrive)
            if (previous == null || previous.walkmanHiss != state.walkmanHiss) setTapeHiss(state.walkmanHiss)
        }
        asmrVocal.apply {
            if (previous == null || previous.isAsmrVocalEnabled != state.isAsmrVocalEnabled) setEnabled(state.isAsmrVocalEnabled)
            if (previous == null || previous.asmrProximity != state.asmrProximity) setProximity(state.asmrProximity)
            if (previous == null || previous.asmrAir != state.asmrAir) setAirSheen(state.asmrAir)
        }
        nightDrive.apply {
            if (previous == null || previous.isNightDriveEnabled != state.isNightDriveEnabled) setEnabled(state.isNightDriveEnabled)
            if (previous == null || previous.nightDriveCabin != state.nightDriveCabin) setCabinWidth(state.nightDriveCabin)
            if (previous == null || previous.nightDriveRoad != state.nightDriveRoad) setRoadRumble(state.nightDriveRoad)
        }
        appliedEffects = state
    }

    fun applyEqualizer(state: EqualizerState) {
        equalizer.setParameters(state.isEnabled, state.preampDb, state.bandGainsDb.toFloatArray())
    }

    /** In the player's order (see MusicManager's sink), for an offline chain. */
    fun processors(): List<AudioProcessor> = listOf(
        equalizer, vocalRemover, vocalBoost, tapeSaturation, subOctaver, chorus, flanger, phaser, rotarySpeaker, robotVocoder, tranceGate, underwater, partyNextDoor, emptyMall, superWide, pingPongDelay, reverseEcho, stadium, cassetteWalkman, asmrVocal, nightDrive, fx, reverb, shimmerReverb, eightD, earrape, mono, vinylLoFi, gramophone, megaphone, chiptune, vintageMp3,
    )
}
