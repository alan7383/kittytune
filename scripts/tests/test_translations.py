import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import check_translations as validator


class TranslationValidationTest(unittest.TestCase):
    def test_validation_rejects_a_deleted_catalog_and_an_english_fallback(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            res = root / validator.RES
            (res / "values").mkdir(parents=True)
            (res / "values-fr").mkdir()
            (res / "values/strings.xml").write_text('<resources><string name="count">%1$d tracks</string></resources>')
            (res / "values-fr/strings.xml").write_text('<resources><string name="count"> "%1$d tracks" </string></resources>')
            before = {f"{validator.RES}/{folder}/strings.xml": {"count": string} for folder, string in [
                ("values", "%1$d tracks"), ("values-fr", "%1$d titres"), ("values-de", "%1$d Titel")
            ]}
            with patch.object(validator, "ROOT", root), \
                    patch.object(validator, "git_strings", side_effect=lambda ref, path: before[path]), \
                    patch.object(validator.subprocess, "check_output", return_value="\n".join(before).encode()):
                _, errors = validator.check("HEAD")
            self.assertIn("values-fr/count: existing translation replaced by English", errors)
            self.assertIn("values-de/count: existing translation replaced by English", errors)

    def test_validation_rejects_removed_or_broken_plurals(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            res = root / validator.RES
            (res / "values").mkdir(parents=True)
            (res / "values-fr").mkdir()
            (res / "values-ru").mkdir()
            (res / "values/strings.xml").write_text(
                '<resources><plurals name="tracks"><item quantity="one">%1$d track</item>'
                '<item quantity="other">%1$d tracks</item></plurals></resources>'
            )
            (res / "values-fr/strings.xml").write_text("<resources></resources>")
            (res / "values-ru/strings.xml").write_text(
                '<resources><plurals name="tracks"><item quantity="one">трек</item></plurals></resources>'
            )
            before_strings = {
                f"{validator.RES}/{folder}/strings.xml": {}
                for folder in ("values", "values-fr", "values-ru")
            }
            before_plurals = {
                f"{validator.RES}/values/strings.xml": {"tracks": {"one": "%1$d track", "other": "%1$d tracks"}},
                f"{validator.RES}/values-fr/strings.xml": {"tracks": {"one": "%1$d titre", "other": "%1$d titres"}},
                f"{validator.RES}/values-ru/strings.xml": {"tracks": {"one": "%1$d трек", "other": "%1$d треков"}},
            }
            with patch.object(validator, "ROOT", root), \
                    patch.object(validator, "git_strings", side_effect=lambda ref, path: before_strings[path]), \
                    patch.object(validator, "git_plurals", side_effect=lambda ref, path: before_plurals[path]), \
                    patch.object(validator.subprocess, "check_output", return_value="\n".join(before_strings).encode()):
                _, errors = validator.check("HEAD")
            self.assertIn("values-fr/tracks: existing plural translation removed", errors)
            self.assertIn("values-ru/tracks[one]: format arguments differ from English", errors)
