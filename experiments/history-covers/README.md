# History artwork batch reads

## Problem

Upstream `45bda323` reads at most 1000 history rows, filters synthetic mixes,
then performs a separate full `LocalPlaylist` Room query for each visible local
playlist to resolve its cover. Every collector repeats that work. Home observes
this flow and separately reads it for personalized sections, related tracks,
mixes and search categories; the History screen and media library also use it.
Thus a history dominated by local playlists can issue hundreds of queries each
time a consumer loads history or history invalidates.

The fix requests only `(id, artworkUrl, localCoverPath)` for the visible negative
playlist IDs, deduplicated and chunked at 900 SQLite parameters. It resolves every
item using the same Kotlin rules as before, and performs the flow transform on
IO. No query is made for empty history or history containing no local playlists.
The original order, 1000-row limit, mixed-source metadata, filtering and cover
fallbacks remain unchanged. No database schema migration or cache is introduced;
each emission reads current cover rows, as before. Playlist-only invalidation
behavior is also unchanged (the original flow observes history, not playlists).

This is separate from PR #125: that change batches the LibraryViewModel's online
playlist cover overrides. This one fixes the shared HistoryRepository read path.

## Verification

Run `python experiments/history-covers/run.py --output verification/history-covers`.
Use `--java-home` and `--dependency-cache` to reuse a local JDK/dependency cache.
Six JVM tests compile the actual production helper and local models, with only
Room annotation shims. The old transform is frozen as a parity oracle. Cases
cover all item types, null/empty/whitespace/missing cover values, placeholder
case sensitivity, unchanged identities, filter rules, updates/deletions, query
failure propagation, deduplication and 1000 distinct IDs crossing the bind limit.
The isolated runner does not compile Android's repository/Room integration.

Three fresh Python processes execute the actual DAO query strings against the
same in-memory SQLite fixture. Each runs five warmups followed by 25 alternating
A/B rounds at 0, 20, 350 and 1000 playlist IDs, checking equal results. Raw arrays,
median/p95 and source hashes are preserved. These are SQL component timings;
Python object costs and in-memory SQLite differ from Android Room/cursors.

Local median ranges across those processes:

| Local playlist rows | Old queries -> new | Old time | Batch time |
| ---: | ---: | ---: | ---: |
| 20 | 20 -> 1 | 0.125–0.200 ms | 0.044–0.059 ms |
| 350 | 350 -> 1 | 2.46–3.05 ms | 0.70–0.88 ms |
| 1000 | 1000 -> 2 | 6.78–10.37 ms | 1.93–2.55 ms |

The count reduction is deterministic. Absolute local SQLite savings are modest;
Android's asynchronous Room query costs need the emulator experiment before
claiming a perceptible screen improvement. The workflow compiles Android/Wear,
runs the six unit tests, and tests the actual projection/helper on an API 35
emulator with 1000 history playlist entries (including missing rows and updates),
logging three alternating rounds and asserting 1000 -> 2 query counts and equal
output. All test databases are disposable in-memory databases.

## Limits

This removes queries and full-row hydration; it is not just moving the same work
off Main. It does not establish a whole-app RAM reduction or faster cold startup.
Benefits depend on the number of local playlists in history and concurrent
history consumers. A user with only track history gets no SQL speedup here.
No physical device, release frame timing, app PSS or end-to-end startup/navigation
measurement is available. The retained Home cache JSON is another candidate but
has not been modified or claimed as an improvement in this branch.

Android results are pending until the workflow completes. Keep the change out of
review-ready state until those checks pass and the gain is assessed honestly.
