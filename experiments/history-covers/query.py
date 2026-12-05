"""Actual DAO SQL, synthetic SQLite workload. Python allocations are not Android RAM."""
import gc
import json
import re
import sqlite3
import statistics
import time
import tracemalloc
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
source = (ROOT/'app/src/main/java/com/alananasss/kittytune/data/local/AppDatabase.kt').read_text(encoding='utf-8')
old = re.search(r'@Query\("([^"]+)"\)\s*suspend fun getPlaylist\(', source)[1]
new = re.search(r'@Query\("([^"]+)"\)\s*suspend fun getHistoryPlaylistArtwork\(', source)[1]
db = sqlite3.connect(':memory:')
db.execute('CREATE TABLE downloaded_playlists(id INTEGER PRIMARY KEY,title TEXT,artist TEXT,artworkUrl TEXT,trackCount INTEGER,isUserCreated INTEGER,localCoverPath TEXT,permalinkUrl TEXT,isAlbum INTEGER,addedAt INTEGER,isDownloaded INTEGER)')
db.executemany('INSERT INTO downloaded_playlists VALUES(?,?,?,?,?,?,?,?,?,?,?)', [
    (-i, f'Playlist {i}', 'Artist', 'https://example.invalid/art/' + str(i), 50, 1,
     '/covers/' + str(i) if i % 3 else None, 'https://example.invalid/playlists/' + str(i), 0, i, 0)
    for i in range(1, 1501)])
results = []
for count in (0, 20, 350, 1000):
    ids = list(range(-1, -count-1, -1))
    def legacy():
        rows = [db.execute(old, {'playlistId': i}).fetchone() for i in ids]
        return [(r[0], r[3], r[6]) for r in rows]
    def batched():
        rows = []
        for offset in range(0, len(ids), 900):
            chunk = ids[offset:offset+900]
            sql = new.replace(':playlistIds', ','.join('?' for _ in chunk))
            rows.extend(db.execute(sql, chunk).fetchall())
        by_id = {r[0]:r for r in rows}
        return [by_id[i] for i in ids]
    assert legacy() == batched()
    for _ in range(5): legacy(); batched()
    samples = {'legacy':[], 'batched':[]}
    for iteration in range(25):
        for name, run in ([('legacy',legacy),('batched',batched)] if iteration % 2 == 0 else [('batched',batched),('legacy',legacy)]):
            start = time.perf_counter_ns(); run(); samples[name].append((time.perf_counter_ns()-start)/1e6)
    results.append({'history_playlist_rows':count,'queries_before':count,'queries_after':(count+899)//900,'raw_ms':samples,
        'median_ms':{k:statistics.median(v) for k,v in samples.items()},'p95_ms':{k:sorted(v)[23] for k,v in samples.items()}})
print(json.dumps({'scope':'in-memory Python SQLite component; query timing only, not Android or app RAM','results':results},indent=2))
