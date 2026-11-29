# Disk-backed sync journal verification

The production journal previously retained every SyncEvent and its opaque JSON payload for the lifetime of the process. Application startup replays that journal even without paired devices. The new SyncJournal retains identity/kind/byte ranges and reads detached payload snapshots on demand. Outgoing exchanges select, order and limit metadata before materializing at most 500 events. Replay and likes processing request their own event kind; counters read metadata only.

This does not change sync_log.jsonl, the wire protocol, merge rules, user data, the UI, audio or native models. The index is rebuilt from the journal, with no persistent index migration. It is still O(event count) metadata: it is not a constant-memory journal. A large requested snapshot remains temporarily materialized, and a cold rebuild still scans the journal. This is independent of the earlier artist-profile cache branch.

Run:

```powershell
python experiments/sync-journal/run.py --output verification/sync-journal --java-home <jdk21> --dependency-cache <gradle-user-home>
```

The runner compiles actual production storage, models and merge policy, runs JUnit regressions, then compares the old retained-event implementation with SyncJournal in separate JVMs. Three process pairs alternate order. Fixtures contain 20,000 synthetic Unicode events with larger like payloads; all results include scope labels. Output includes cold loading time, thread allocated bytes, a forced-GC retained-heap delta and outgoing selection time. Timed operations consume and validate outputs. Index payload-read counts verify acknowledged/unrelated data is not materialized. Raw per-process logs, source hashes and revision are preserved.

Retained heap is an estimate from a synthetic component fixture, not Android PSS. JVM allocated bytes are a different metric and may increase even when retained heap decreases. Do not claim an app-wide startup/RAM percentage from this harness. The GitHub workflow separately compiles Android/Wear and runs storage instrumentation on API 35; device tests are correctness checks, not a physical-device performance benchmark.

A preliminary local process pair before the final line-separator regression used a 56,802,784-byte fixture and measured about 96.5 MB vs 5.1 MB retained heap. Cold loading was 1,370 vs 790 ms; thread allocations were 611 vs 628 MB; a ten-event outgoing delta was 3.01 vs 1.56 ms. These single-pair results are provisional: use the repeated final run's raw results, including any regressions, for review. Small/empty journals and different payloads will have different savings.

Compatibility coverage includes malformed/duplicate records, unknown event kinds, UTF-8 offsets, large multibyte records, CR/LF/CRLF boundaries, crash-truncated tails, detached snapshots, append/reopen/clear, mid-batch rollback, failed writes and outgoing equivalence with existing marks/order/limits. IOException from a missing/truncated journal is surfaced instead of silently returning a partial snapshot. Power-loss and filesystem rollback failure still require fault testing beyond the injected serialization failure.
