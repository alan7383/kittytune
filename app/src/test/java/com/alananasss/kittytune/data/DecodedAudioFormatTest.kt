package com.alananasss.kittytune.data
import org.junit.Test
class DecodedAudioFormatTest {
    @Test fun acceptsActualFormatWithoutAssumingStereo44100() { val f=DecodedAudioFormat();f.accept(48000,1);f.accept(48000,1) }
    @Test(expected=IllegalStateException::class) fun rejectsChannelChangeInsteadOfMisreadingNativeFrames() { val f=DecodedAudioFormat();f.accept(48000,2);f.accept(48000,1) }
    @Test(expected=IllegalStateException::class) fun rejectsRateChangeInsteadOfMixingWeights() { val f=DecodedAudioFormat();f.accept(48000,2);f.accept(96000,2) }
}
