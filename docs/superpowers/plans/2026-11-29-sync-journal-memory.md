# Disk-backed sync journal implementation plan

> **For agentic workers:** Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Stop retaining every sync event payload for the lifetime of the Android process and stop decoding acknowledged events for every exchange.

**Architecture:** Keep the existing append-only UTF-8 JSONL journal as the authority. Retain only event identity, origin, sequence, kind and byte ranges in an in-memory index; materialize payloads from disk only for the requested event kinds or the outgoing delta. Preserve snapshots as detached lists, duplicate handling, merge ordering, contiguous marks, durable writes and rollback.

**Tech Stack:** Kotlin/JVM, Gson, java.io; existing Android/Room integration unchanged.

**Spec:** User approval in this chat: reduce RAM and speed startup/navigation with the same appearance/behavior; start tests and Android compilation on GitHub, then stop when they start.

## Global constraints

- Preserve sync_log.jsonl and desktop wire compatibility; no journal migration or deletion.
- Keep all disk work at the existing IO call sites; UI event counts must use index metadata after initialization.
- Preserve the complete payload, Unicode and event order; never substitute summary tracks for playback/library data.
- Component heap measurements are not Android PSS or whole-app performance claims.
- Keep the previous artist-cache work separate. Do not add Rust or speculative UI changes.

## Tasks

- [x] Add pure JVM journal regression tests for UTF-8 byte offsets, duplicate/corrupt lines, interrupted tails, snapshots, append/reload/clear, delta equivalence and failed writes; confirm missing implementation fails.
- [x] Extract durable journal storage and replace SyncLog's retained full events with a metadata index. Load only requested kinds during replay and likes processing; select/sort/limit outgoing records before reading payloads.
- [x] Compare actual production storage with the retained-list baseline using synthetic large payloads: separate process retained-heap samples, allocation/timing, delta reads, and byte-identical decoded results. Retain raw outputs.
- [x] Review compatibility and run focused checks. Add GitHub workflow for component regressions/benchmarks, full Android/Wear debug compilation and targeted Android storage checks.
- [ ] Publish the isolated change through the official GitHub connection, confirm the workflow has started on the exact commit, record a checkpoint and stop without waiting for results or opening a review PR.

Verification ledger: 31 focused JVM regressions passed. Fresh-context review found one introduced Main-thread seeding path; SyncSettingsScreen now dispatches that work to IO. Preliminary separate-JVM retained-heap observations are recorded in experiments/sync-journal/README.md; repeated final local/GitHub benchmarks and Android compilation/device checks remain pending.
