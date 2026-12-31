#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <new>
#include <vector>

#include "analyzer/mel_spectrogram.h"
#include "analyzer/resampler.h"
#include "signalsmith-stretch/signalsmith-stretch.h"

namespace {

struct StretchInstance {
    signalsmith::stretch::SignalsmithStretch<float> stretch;
    int channels = 2;
    int sampleRate = 44100;
    std::vector<float> inLeft;
    std::vector<float> inRight;
    std::vector<float> outLeft;
    std::vector<float> outRight;

    StretchInstance(int ch, int sr) : channels(std::clamp(ch, 1, 2)), sampleRate(std::max(8000, sr)) {

        stretch.presetCheaper(channels, static_cast<float>(sampleRate), false);
        stretch.setTransposeFactor(1.0f, 8000.0f / static_cast<float>(sampleRate));
    }

    void reset() {
        stretch.reset();
    }

    void setTranspose(float pitchFactor) {
        const float clamped = std::clamp(pitchFactor, 0.5f, 2.0f);

        stretch.setTransposeFactor(clamped, 8000.0f / static_cast<float>(sampleRate));
    }

    int seekLength() const {
        return stretch.seekLength();
    }

    void seekInterleaved(const float* input, int inFrames, double playbackRate) {
        if (inFrames <= 0) return;
        const double rate = std::clamp(playbackRate, 0.25, 4.0);
        stretch.reset();
        const int outLat = stretch.outputLatency();
        const int warmInFrames = outLat > 0
            ? std::max(1, static_cast<int>(std::llround(outLat * rate)))
            : 0;
        const bool canWarm = outLat > 0 && warmInFrames > 0 && inFrames > warmInFrames + 64;
        const int seekFrames = canWarm ? (inFrames - warmInFrames) : inFrames;

        if (channels == 1) {
            inLeft.assign(input, input + seekFrames);
            float* inPtrs[1] = { inLeft.data() };
            stretch.seek(inPtrs, seekFrames, rate);
            if (canWarm) {
                inLeft.assign(input + seekFrames, input + seekFrames + warmInFrames);
                outLeft.resize(static_cast<size_t>(outLat));
                float* warmIn[1] = { inLeft.data() };
                float* warmOut[1] = { outLeft.data() };
                stretch.process(warmIn, warmInFrames, warmOut, outLat);
            }
        } else {
            inLeft.resize(static_cast<size_t>(seekFrames));
            inRight.resize(static_cast<size_t>(seekFrames));
            for (int i = 0; i < seekFrames; ++i) {
                inLeft[static_cast<size_t>(i)] = input[i * 2];
                inRight[static_cast<size_t>(i)] = input[i * 2 + 1];
            }
            float* inPtrs[2] = { inLeft.data(), inRight.data() };
            stretch.seek(inPtrs, seekFrames, rate);
            if (canWarm) {
                inLeft.resize(static_cast<size_t>(warmInFrames));
                inRight.resize(static_cast<size_t>(warmInFrames));
                for (int i = 0; i < warmInFrames; ++i) {
                    const int src = seekFrames + i;
                    inLeft[static_cast<size_t>(i)] = input[src * 2];
                    inRight[static_cast<size_t>(i)] = input[src * 2 + 1];
                }
                outLeft.resize(static_cast<size_t>(outLat));
                outRight.resize(static_cast<size_t>(outLat));
                float* warmIn[2] = { inLeft.data(), inRight.data() };
                float* warmOut[2] = { outLeft.data(), outRight.data() };
                stretch.process(warmIn, warmInFrames, warmOut, outLat);
            }
        }
    }

    void processInterleaved(const float* input, int inFrames, float* output, int outFrames) {
        if (inFrames <= 0 || outFrames <= 0) return;
        if (channels == 1) {
            inLeft.assign(input, input + inFrames);
            outLeft.resize(static_cast<size_t>(outFrames));
            float* inPtrs[1] = { inLeft.data() };
            float* outPtrs[1] = { outLeft.data() };
            stretch.process(inPtrs, inFrames, outPtrs, outFrames);
            std::copy(outLeft.begin(), outLeft.end(), output);
        } else {
            inLeft.resize(static_cast<size_t>(inFrames));
            inRight.resize(static_cast<size_t>(inFrames));
            for (int i = 0; i < inFrames; ++i) {
                inLeft[static_cast<size_t>(i)] = input[i * 2];
                inRight[static_cast<size_t>(i)] = input[i * 2 + 1];
            }
            outLeft.resize(static_cast<size_t>(outFrames));
            outRight.resize(static_cast<size_t>(outFrames));
            float* inPtrs[2] = { inLeft.data(), inRight.data() };
            float* outPtrs[2] = { outLeft.data(), outRight.data() };
            stretch.process(inPtrs, inFrames, outPtrs, outFrames);
            for (int i = 0; i < outFrames; ++i) {
                output[i * 2] = outLeft[static_cast<size_t>(i)];
                output[i * 2 + 1] = outRight[static_cast<size_t>(i)];
            }
        }
    }
};

StretchInstance* asStretch(jlong handle) {
    return reinterpret_cast<StretchInstance*>(handle);
}

}

extern "C" {

JNIEXPORT jfloatArray JNICALL
Java_com_alananasss_kittytune_audio_automix_AutomixNative_nativeResample(
    JNIEnv* env, jclass, jfloatArray samples, jdouble inputRate, jdouble outputRate) {
    if (samples == nullptr) return nullptr;
    const jsize count = env->GetArrayLength(samples);
    std::vector<float> input(static_cast<size_t>(count));
    if (count > 0) env->GetFloatArrayRegion(samples, 0, count, input.data());

    const std::vector<float> resampled = automix::Resample(input, inputRate, outputRate);
    const jsize produced = static_cast<jsize>(resampled.size());
    jfloatArray result = env->NewFloatArray(produced);
    if (result == nullptr) return nullptr;
    if (produced > 0) env->SetFloatArrayRegion(result, 0, produced, resampled.data());
    return result;
}

JNIEXPORT jfloatArray JNICALL
Java_com_alananasss_kittytune_audio_automix_AutomixNative_nativeMelCompute(
    JNIEnv* env, jclass, jfloatArray samples, jdouble sampleRate) {
    if (samples == nullptr) return nullptr;
    const jsize count = env->GetArrayLength(samples);
    std::vector<float> input(static_cast<size_t>(count));
    if (count > 0) env->GetFloatArrayRegion(samples, 0, count, input.data());

    const automix::BeatSpectrogram spec =
        automix::ComputeBeatSpectrogram(input, sampleRate);
    const jsize produced = static_cast<jsize>(spec.values.size());
    jfloatArray result = env->NewFloatArray(produced);
    if (result == nullptr) return nullptr;
    if (produced > 0) env->SetFloatArrayRegion(result, 0, produced, spec.values.data());
    return result;
}

JNIEXPORT jint JNICALL
Java_com_alananasss_kittytune_audio_automix_AutomixNative_nativeMelCount(JNIEnv*, jclass) {
    return static_cast<jint>(automix::kBeatSpectrogramMels);
}

JNIEXPORT jdouble JNICALL
Java_com_alananasss_kittytune_audio_automix_AutomixNative_nativeMelSampleRate(JNIEnv*, jclass) {
    return automix::kBeatSpectrogramSampleRate;
}

JNIEXPORT jint JNICALL
Java_com_alananasss_kittytune_audio_automix_AutomixNative_nativeMelHop(JNIEnv*, jclass) {
    return static_cast<jint>(automix::kBeatSpectrogramHop);
}

JNIEXPORT jlong JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeCreate(
    JNIEnv*, jclass, jint channels, jint sampleRate) {
    return reinterpret_cast<jlong>(new (std::nothrow) StretchInstance(channels, sampleRate));
}

JNIEXPORT void JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeDestroy(
    JNIEnv*, jclass, jlong handle) {
    delete asStretch(handle);
}

JNIEXPORT void JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeReset(
    JNIEnv*, jclass, jlong handle) {
    if (auto* inst = asStretch(handle)) inst->reset();
}

JNIEXPORT void JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeSetTranspose(
    JNIEnv*, jclass, jlong handle, jfloat pitchFactor) {
    if (auto* inst = asStretch(handle)) inst->setTranspose(pitchFactor);
}

JNIEXPORT jint JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeInputLatency(
    JNIEnv*, jclass, jlong handle) {
    auto* inst = asStretch(handle);
    return inst ? static_cast<jint>(inst->stretch.inputLatency()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeOutputLatency(
    JNIEnv*, jclass, jlong handle) {
    auto* inst = asStretch(handle);
    return inst ? static_cast<jint>(inst->stretch.outputLatency()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeSeekLength(
    JNIEnv*, jclass, jlong handle) {
    auto* inst = asStretch(handle);
    return inst ? static_cast<jint>(inst->seekLength()) : 0;
}

JNIEXPORT void JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeSeek(
    JNIEnv* env, jclass, jlong handle, jfloatArray input, jint inFrames, jdouble playbackRate) {
    auto* inst = asStretch(handle);
    if (inst == nullptr || input == nullptr || inFrames <= 0) return;
    if (env->GetArrayLength(input) < inFrames * inst->channels) return;
    jfloat* inBuf = env->GetFloatArrayElements(input, nullptr);
    if (inBuf != nullptr) {
        inst->seekInterleaved(inBuf, inFrames, playbackRate);
        env->ReleaseFloatArrayElements(input, inBuf, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_alananasss_kittytune_audio_automix_SignalsmithStretchProcessor_nativeProcess(
    JNIEnv* env, jclass, jlong handle, jfloatArray input, jint inFrames, jfloatArray output, jint outFrames) {
    auto* inst = asStretch(handle);
    if (inst == nullptr || input == nullptr || output == nullptr || inFrames <= 0 || outFrames <= 0) return;
    const jsize inNeeded = inFrames * inst->channels;
    const jsize outNeeded = outFrames * inst->channels;
    if (env->GetArrayLength(input) < inNeeded || env->GetArrayLength(output) < outNeeded) return;

    jfloat* inBuf = env->GetFloatArrayElements(input, nullptr);
    jfloat* outBuf = env->GetFloatArrayElements(output, nullptr);
    if (inBuf != nullptr && outBuf != nullptr) {
        inst->processInterleaved(inBuf, inFrames, outBuf, outFrames);
    }
    if (inBuf != nullptr) env->ReleaseFloatArrayElements(input, inBuf, JNI_ABORT);
    if (outBuf != nullptr) env->ReleaseFloatArrayElements(output, outBuf, 0);
}

JNIEXPORT jfloatArray JNICALL
Java_com_alananasss_kittytune_audio_automix_SeamPrerenderer_nativeRenderStretchSeam(
    JNIEnv* env,
    jclass,
    jfloatArray inInterleaved,
    jint inTotalFrames,
    jint sampleRate,
    jint startFrameInBuf,
    jint overlapOutFrames,
    jint glideOutFrames,
    jint tailRawFrames,
    jdouble tempoRatio,
    jfloat pitchRatio,
    jintArray outConsumedSrcFrames
) {
    if (inInterleaved == nullptr || inTotalFrames <= 0 || sampleRate < 8000) return nullptr;
    if (overlapOutFrames <= 0 || glideOutFrames < 0 || tailRawFrames < 0) return nullptr;
    if (env->GetArrayLength(inInterleaved) < inTotalFrames * 2) return nullptr;

    const double baseSpeed = std::clamp(tempoRatio, 0.5, 2.0);
    const float basePitch = std::clamp(pitchRatio, 0.5f, 2.0f);
    const int clampedStart = std::clamp(startFrameInBuf, 0, inTotalFrames - 1);

    std::vector<float> srcL(static_cast<size_t>(inTotalFrames));
    std::vector<float> srcR(static_cast<size_t>(inTotalFrames));
    {
        jfloat* raw = env->GetFloatArrayElements(inInterleaved, nullptr);
        if (raw == nullptr) return nullptr;
        for (int i = 0; i < inTotalFrames; ++i) {
            srcL[static_cast<size_t>(i)] = raw[i * 2];
            srcR[static_cast<size_t>(i)] = raw[i * 2 + 1];
        }
        env->ReleaseFloatArrayElements(inInterleaved, raw, JNI_ABORT);
    }

    auto readSample = [](const std::vector<float>& buf, int idx) -> float {
        if (idx < 0 || idx >= static_cast<int>(buf.size())) return 0.0f;
        const float v = buf[static_cast<size_t>(idx)];
        return std::isfinite(v) ? std::clamp(v, -1.0f, 1.0f) : 0.0f;
    };
    auto safeOut = [](float v) -> float {
        return std::isfinite(v) ? std::clamp(v, -0.999f, 0.999f) : 0.0f;
    };

    signalsmith::stretch::SignalsmithStretch<float> stretch;
    stretch.presetDefault(2, static_cast<float>(sampleRate), false);
    stretch.reset();
    const float tonalityLimit = 8000.0f / static_cast<float>(sampleRate);
    stretch.setTransposeFactor(basePitch, tonalityLimit);

    const int inLat = std::max(0, stretch.inputLatency());
    const int outLat = std::max(0, stretch.outputLatency());
    const int seekLen = std::max(1, stretch.seekLength());

    std::vector<float> blkInL(static_cast<size_t>(seekLen));
    std::vector<float> blkInR(static_cast<size_t>(seekLen));
    const int seekEnd = clampedStart + inLat;
    for (int i = 0; i < seekLen; ++i) {
        const int srcIdx = seekEnd - seekLen + i;
        blkInL[static_cast<size_t>(i)] = readSample(srcL, srcIdx);
        blkInR[static_cast<size_t>(i)] = readSample(srcR, srcIdx);
    }
    float* seekPtrs[2] = { blkInL.data(), blkInR.data() };
    stretch.seek(seekPtrs, seekLen, baseSpeed);

    int feedPos = seekEnd;
    if (outLat > 0) {
        const int warmIn = std::max(1, static_cast<int>(std::llround(outLat * baseSpeed)));
        blkInL.resize(static_cast<size_t>(warmIn));
        blkInR.resize(static_cast<size_t>(warmIn));
        for (int i = 0; i < warmIn; ++i) {
            blkInL[static_cast<size_t>(i)] = readSample(srcL, feedPos + i);
            blkInR[static_cast<size_t>(i)] = readSample(srcR, feedPos + i);
        }
        std::vector<float> discL(static_cast<size_t>(outLat));
        std::vector<float> discR(static_cast<size_t>(outLat));
        float* warmInPtrs[2] = { blkInL.data(), blkInR.data() };
        float* warmOutPtrs[2] = { discL.data(), discR.data() };
        stretch.process(warmInPtrs, warmIn, warmOutPtrs, outLat);
        feedPos += warmIn;
    }

    const int xfadeFrames = std::clamp(sampleRate * 80 / 1000, 512, 4096);
    const int totalStretchOut = overlapOutFrames + glideOutFrames;
    const int totalOutFrames = totalStretchOut + xfadeFrames + tailRawFrames;

    std::vector<float> outInterleaved(static_cast<size_t>(totalOutFrames) * 2, 0.0f);
    constexpr int kBlock = 4096;
    std::vector<float> blkOutL(kBlock);
    std::vector<float> blkOutR(kBlock);

    double fracIn = 0.0;
    float lastPitch = basePitch;
    int outWritten = 0;

    while (outWritten < totalStretchOut) {
        const int blkOut = std::min(kBlock, totalStretchOut - outWritten);
        double curSpeed = baseSpeed;
        float curPitch = basePitch;
        if (outWritten >= overlapOutFrames && glideOutFrames > 0) {
            const int midPos = outWritten + blkOut / 2 - overlapOutFrames;
            const double t = std::clamp(static_cast<double>(midPos) / static_cast<double>(glideOutFrames), 0.0, 1.0);
            const double eased = t * t * (3.0 - 2.0 * t);
            curSpeed = baseSpeed + (1.0 - baseSpeed) * eased;
            curPitch = static_cast<float>(basePitch + (1.0f - basePitch) * static_cast<float>(eased));
        }
        if (std::fabs(curPitch - lastPitch) > 0.0005f) {
            stretch.setTransposeFactor(curPitch, tonalityLimit);
            lastPitch = curPitch;
        }

        const double wantIn = static_cast<double>(blkOut) * curSpeed + fracIn;
        const int blkIn = std::max(1, static_cast<int>(std::llround(wantIn)));
        fracIn = wantIn - static_cast<double>(blkIn);

        blkInL.resize(static_cast<size_t>(blkIn));
        blkInR.resize(static_cast<size_t>(blkIn));
        for (int i = 0; i < blkIn; ++i) {
            blkInL[static_cast<size_t>(i)] = readSample(srcL, feedPos + i);
            blkInR[static_cast<size_t>(i)] = readSample(srcR, feedPos + i);
        }
        feedPos += blkIn;

        float* inPtrs[2] = { blkInL.data(), blkInR.data() };
        float* outPtrs[2] = { blkOutL.data(), blkOutR.data() };
        stretch.process(inPtrs, blkIn, outPtrs, blkOut);

        for (int i = 0; i < blkOut; ++i) {
            const size_t dst = static_cast<size_t>(outWritten + i) * 2;
            outInterleaved[dst] = safeOut(blkOutL[static_cast<size_t>(i)]);
            outInterleaved[dst + 1] = safeOut(blkOutR[static_cast<size_t>(i)]);
        }
        outWritten += blkOut;
    }

    if (std::fabs(1.0f - lastPitch) > 1e-5f) {
        stretch.setTransposeFactor(1.0f, tonalityLimit);
    }
    const int rawJoinFrame = std::clamp(feedPos - inLat - outLat, 0, inTotalFrames);

    constexpr double kHalfPi = 1.5707963267948966;
    int xfDone = 0;
    while (xfDone < xfadeFrames) {
        const int blk = std::min(kBlock, xfadeFrames - xfDone);
        blkInL.resize(static_cast<size_t>(blk));
        blkInR.resize(static_cast<size_t>(blk));
        for (int i = 0; i < blk; ++i) {
            blkInL[static_cast<size_t>(i)] = readSample(srcL, feedPos + i);
            blkInR[static_cast<size_t>(i)] = readSample(srcR, feedPos + i);
        }
        feedPos += blk;

        float* inPtrs[2] = { blkInL.data(), blkInR.data() };
        float* outPtrs[2] = { blkOutL.data(), blkOutR.data() };
        stretch.process(inPtrs, blk, outPtrs, blk);

        for (int i = 0; i < blk; ++i) {
            const double p = static_cast<double>(xfDone + i + 1) / static_cast<double>(xfadeFrames);
            const float wetGain = static_cast<float>(std::cos(p * kHalfPi));
            const float dryGain = static_cast<float>(std::sin(p * kHalfPi));
            const int rawIdx = rawJoinFrame + xfDone + i;
            const float l = blkOutL[static_cast<size_t>(i)] * wetGain + readSample(srcL, rawIdx) * dryGain;
            const float r = blkOutR[static_cast<size_t>(i)] * wetGain + readSample(srcR, rawIdx) * dryGain;
            const size_t dst = static_cast<size_t>(outWritten + i) * 2;
            outInterleaved[dst] = safeOut(l);
            outInterleaved[dst + 1] = safeOut(r);
        }
        xfDone += blk;
        outWritten += blk;
    }

    const int tailSrcStart = rawJoinFrame + xfadeFrames;
    for (int i = 0; i < tailRawFrames; ++i) {
        const int rawIdx = tailSrcStart + i;
        const size_t dst = static_cast<size_t>(outWritten + i) * 2;
        outInterleaved[dst] = std::clamp(readSample(srcL, rawIdx), -0.999f, 0.999f);
        outInterleaved[dst + 1] = std::clamp(readSample(srcR, rawIdx), -0.999f, 0.999f);
    }

    if (outConsumedSrcFrames != nullptr && env->GetArrayLength(outConsumedSrcFrames) >= 1) {
        const jint endFrameInBuf = static_cast<jint>(std::clamp(tailSrcStart + tailRawFrames, 0, inTotalFrames));
        env->SetIntArrayRegion(outConsumedSrcFrames, 0, 1, &endFrameInBuf);
    }

    const jsize outLen = static_cast<jsize>(outInterleaved.size());
    jfloatArray result = env->NewFloatArray(outLen);
    if (result == nullptr) return nullptr;
    env->SetFloatArrayRegion(result, 0, outLen, outInterleaved.data());
    return result;
}

}
