# Effects control and equalizer responsiveness

Base: upstream 24d585e5278d403576e34abd58aa1c1a52e0f85c.

Dragging a creative-effect slider synchronously calls MusicManager.applyEffects
and FxDeck.applyEffects for both decks. Previously all 87 control setters ran
every time. Many disabled effects reset their delay buffers; other unchanged
filters rebuild coefficients. FxDeck now sends only the changed parameters,
while fully initializing a new deck. It keeps setter order and all DSP formulas.
Configure/flush remain responsible for stream format and state changes.

The equalizer Canvas also recomputed every band's RBJ coefficients for each of
129 curve points and 16 dots on every redraw. EqualizerCurveData computes the
same polynomial terms once per settings snapshot and remembers the sampled
response independently of canvas size/colors. Canvas geometry, frequency grid,
clamping, stroke/fill and DSP processing are unchanged. The original response
function remains the numerical reference.

## Separate sample-rate correctness fix

FxAudioProcessor.onConfigureEffect used the existing inputAudioFormat field to
build bass/muffled coefficients. Media3 assigns the incoming format to that field
only during flush, so restoring effects or changing rate could use the previous
rate. The hook now passes the incoming rate explicitly. The formula and existing
clamping are unchanged; the intended response now matches setting the same
parameters after configuration. The dedicated format regression failed at 48 kHz
before this correction and passes through 48/96/44.1/48 kHz after it. This is a
correctness fix, not part of the claimed control microbenchmark speedup.

## Focused validation

The host runner compiles actual AudioProcessors, PlayerEffectsAudioProcessor,
EqualizerAudioProcessor, FxDeck, EqualizerCurveData and PlayerModels with Kotlin
2.4.21 and official Media3 1.11.1 lifecycle sources. Small Android platform
shims are used; this does not replace Android compilation. LegacyFxDeck is
generated from the fixed base commit for an independent old control wrapper.
Both wrappers use the same current DSP kernels, isolating the update strategy.

Fifteen JUnit tests cover the existing pipeline regressions plus individual
enable/reapply behavior for all 32 effect switches, continuous parameter edits,
disable/re-enable, oscillator/delay/filter continuity, rate changes and flush.
Curve values match the old formula bit-for-bit in 34,800 comparisons, including
short/flat gain lists and 1/44.1/48/96 kHz sample rates.

Two microbenchmarks alternate old/new order, warm both paths and use 15 rounds
in each of three fresh JVMs. Control workload changes 8D speed while other
effects retain their settings; each operation updates both decks. Curve workload
constructs the same 145 sampled responses for changing gains. Raw CSVs,
source hashes, logs, medians and nearest-rank p95 are retained in the artifact.
Timing samples are round averages, not per-interaction latency percentiles.

Windows / Java 21 local medians from 45 timed rounds:

| Workload | Before | After |
| --- | ---: | ---: |
| Parameter update, both decks | 88.74 us | 0.19 us |
| Construct equalizer curve data | 183.10 us | 52.85 us |

These are component costs on the host JVM, not hundreds-fold faster app claims.
The control path saved less than 0.1 ms per update on this host. Unchanged
redraws now reuse curve samples rather than rebuilding the response. No physical
Android device is available, so perceived frame-time, audio underrun, battery
and whole-app RAM improvements are unmeasured.

Run with a JDK 21 JAVA_HOME:

```
python experiments/effects-control/run.py --output verification/effects-control
```

Optional `--tests-only` skips both timing workloads. Existing compiler dependency
cache and Media3 source JAR can be supplied explicitly. The focused GitHub workflow
runs this harness and compiles only the Android app with the existing pipeline
unit tests; it does not run the previous multi-hour emulator profile experiment.

## Separate profile experiment

Do not treat the profile branch as ready: the existing 30 reopening traces still
show asymmetric EGL/program creation (10/10 vs 7/10). Those results remain
confounded despite equal rehearsal counts. No speculative graphics-cache reset
or appearance-changing rendering workaround was introduced into this app fix.
