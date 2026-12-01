# Library UI worker verification

## Problem and scope

Upstream `45bda323` parses uploads JSON in `LibraryViewModel` construction,
serializes the full uploads list on Main after edits, rebuilds library cards and
evaluates search/sort on Main. The uploads grid also performs filter/sort during
composition and calls `indexOf(track)` for every visible cell. Local cover probes
run on Main; online cover overrides perform a Room lookup per playlist.

The change captures immutable list/map references on Main, computes cancellable
results on Default, and publishes completed references on Main. Pending rebuilds
are conflated; obsolete display results are rejected, including when a snapshot
notification has not arrived yet. Drag feedback reorders the current visible
references immediately. Destination navigation never displays the previous
folder's cards. Existing layouts, matching rules, stable sorting, pins, canonical
keys, manual ordering and full playlist track payloads are preserved.

Upload persistence has one process-owned IO worker, with ordered reads and
coalesced writes. Its lifetime survives leaving a ViewModel. The JSON array in
preferences migrates to a UTF-8 streaming file, committed by a same-directory
atomic replacement after `fd.sync`. Failed migration retains the old preference.
The file includes a random session identifier stored in `library_prefs`; clearing
those preferences on logout invalidates old disk data and pending results. Logout also queues an empty snapshot through the same writer to erase the old payload. Guest
clearing writes an empty snapshot, so interrupted preference cleanup cannot revive
old uploads. This is a cache, not a change to the authoritative remote library.

Online processing and local cover probes run on IO. Cover overrides use one Room
snapshot per refresh. Each loading coroutine owns its date formatter, including
the likes hydration coroutine; the former shared `SimpleDateFormat` was unsafe.

## Reproducible checks

```sh
python3 experiments/library-ui-worker/run.py --output verification/library-ui-worker
```

Requires Java 21; optional `--java-home` and `--dependency-cache` reuse local
toolchains. `--skip-benchmarks` runs component checks only. The runner compiles the
actual production presentation, worker, cache and domain sources. The only shims
are Android resource IDs, Room annotations and an unrelated Spotify ID helper;
this is not compilation of the full Android ViewModel or Compose screen.

The frozen pre-change functions in `LegacyLibraryPresentation.kt` are the parity
oracle. Tests cover filter/sort/folder/ownership combinations, system playlist
deduplication, folder counts, pins, stable ties, uploads privacy and nulls,
stale-result rejection, worker/caller dispatch, edit/delete/restore races,
ordered cache operations, session changes, streaming migration and write failure.

The GitHub workflow separately compiles Android and Wear debug variants, runs
these unit tests in Gradle, and runs API 35 emulator checks against real Compose
snapshots, Main dispatch, Room and filesystem operations. The Room experiment
compares 350 individual lookups with one snapshot, verifies identical results
(including absent/null/empty overrides), and logs three alternating A/B rounds.
All fixtures use disposable test storage, not a user's app data.

## Preliminary local measurements and limits

Three fresh JVM processes, 15 measured alternating rounds per size after warmup:

| Synthetic cards | Old synchronous selection, median | Worker completion, median | Caller allocations, old -> worker |
| ---: | ---: | ---: | ---: |
| 1,000 | 1.85 ms | 2.98 ms | 21,928 -> 5,944 bytes |
| 10,000 | 8.50 ms | 9.18 ms | 216,928 -> 5,944 bytes |
| 30,000 | 11.05 ms | 12.05 ms | 600,168 -> 5,944 bytes |

This frees the caller while calculation runs; it **does not make the calculation
itself faster**. Dispatch adds latency, particularly for small libraries. Caller
allocations move to a worker; they are **not reductions in total allocations or
whole-app RAM**. Windows thread CPU samples are quantized (15.625 ms), so their
zero medians cannot establish a percentage CPU saving. Preserve the raw arrays;
Linux CI results can be assessed separately, not pooled with Windows.

The streaming cache removes the retained preference JSON string after migration;
no whole-app PSS improvement has been measured. Initial migration still must read
the old preferences. Existing small settings remain SharedPreferences-backed.
No physical device was available for release frame-time, TTID/TTFD or PSS
measurements. Those are required before promising an overall speedup.

## Review focus / remaining validation

- Android compilation must validate ViewModel integration and Compose imports.
- Emulator checks must validate API 26+ NIO atomic replacement on Android (CI is API 35).
- Manual drag, rapid back/forward navigation and account switching need a physical-device pass.
- No changes to the VK library's separate display path, pagination limits, player,
  audio pipeline, font rendering or UI design are included.
- Full source hashes and raw benchmark arrays are written to the output directory;
  CI artifacts retain logs and JSON, not downloaded dependencies or class files.

## Final preflight and review

28 JVM tests passed on the final implementation before publishing. The focused
second-model review identified three required fixes: release obfuscation of the
new Gson envelope, physical cache erasure at logout, and cancellation between
acquiring the hydration flag and starting its child. These are addressed by an
explicit R8 keep plus stable field annotations, serial logout erasure, and a
try/finally enclosing acquisition and inline hydration. Regression tests cover
logout write ordering and cancellation immediately after acquisition. The
reviewer stopped before an overall approval; full Android and emulator validation
remain CI gates, and no PR is marked ready based only on this component preflight.
