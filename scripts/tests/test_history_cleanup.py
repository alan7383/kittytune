"""Run the actual Android DAO startup cleanup in a synthetic SQLite database."""
import pathlib
import re
import sqlite3
import unittest


SOURCE = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/com/alananasss/kittytune"
DAO = SOURCE / "data/local/AppDatabase.kt"
ROUTE = SOURCE / "domain/HistoryRoute.kt"


def cleanup_queries():
    source = DAO.read_text(encoding="utf-8")
    match = re.search(
        r'@Query\("([^"]+)"\)\s+suspend fun deleteGeneratedMixHistory\(',
        source,
    )
    if match is None:
        # Keep the fixture executable on the original code to show the regression.
        return [
            (sql, ()) for sql in re.findall(
                r'@Query\("([^"]+)"\)\s+suspend fun delete(?:Mix|Wave)History\(',
                source,
            )
        ]
    constants = dict(re.findall(
        r'const val ((?:YOUR_MIX|MY_WAVE)_ID) = "([^"]+)"',
        ROUTE.read_text(encoding="utf-8"),
    ))
    assert set(constants) == {"YOUR_MIX_ID", "MY_WAVE_ID"}
    ids = tuple(constants.values())
    sql = match.group(1).replace(":routeIds", ",".join("?" for _ in ids))
    return [(sql, ids + ids)]


class HistoryCleanupTest(unittest.TestCase):
    def run_cleanup(self, rows):
        with sqlite3.connect(":memory:") as db:
            db.execute("CREATE TABLE play_history (id TEXT PRIMARY KEY, title TEXT NOT NULL, type TEXT NOT NULL, originalUrl TEXT)")
            db.executemany("INSERT INTO play_history VALUES (?, ?, ?, ?)", rows)
            statements = cleanup_queries()
            self.assertTrue(statements)
            for sql, args in statements:
                db.execute(sql, args)
            return {row[0] for row in db.execute("SELECT id FROM play_history")}

    def test_real_tracks_and_contexts_survive_startup(self):
        rows = [
            ("track:11", "MyWave", "TRACK", "https://soundcloud.example/artist/a-name"),
            ("track:12", "Other title", "TRACK", "https://soundcloud.example/artist/myXwave"),
            ("track:13", "Other title", "TRACK", "https://soundcloud.example/artist/your-mix"),
            ("spotify:playlist:headwave42", "Ordinary playlist", "PLAYLIST", "spotify:playlist:headwave42"),
            ("track:14", "Imported track", "TRACK", "my_wave"),
            ("playlist:15", "MyWave Chill", "PLAYLIST", None),
            ("track:16", "Ordinary", "TRACK", None),
        ]
        self.assertEqual({row[0] for row in rows}, self.run_cleanup(rows))

    def test_reserved_context_routes_are_still_removed(self):
        rows = [
            ("my_wave", "Unused display title", "PLAYLIST", None),
            ("your_mix", "Localized display text", "PLAYLIST", None),
            ("playlist:101", "My personal wave", "STATION", "my_wave"),
            ("playlist:102", "My personal mix", "PLAYLIST", "your_mix"),
            ("playlist:103", "Real other playlist", "PLAYLIST", None),
        ]
        self.assertEqual({"playlist:103"}, self.run_cleanup(rows))


if __name__ == "__main__":
    unittest.main()
