#!/usr/bin/env python3
"""Verify the catalog snapshot formatter without logging in to a server."""

from pathlib import Path
import runpy
import stat
import tempfile
import unittest


class CatalogSnapshotTest(unittest.TestCase):
    def test_editorial_score_and_private_output(self):
        script = Path(__file__).resolve().parents[2] / "bin/refresh-catalog-lists"
        snapshot = runpy.run_path(str(script))
        weights = {"story": ".25", "characters": ".20", "craft": ".15",
                   "depth": ".20", "worldBuilding": ".10", "originality": ".10"}
        self.assertEqual(snapshot["WEIGHTS"], weights)
        score = dict.fromkeys(weights, 0)
        score.update(story=10, depth=10)
        self.assertEqual(snapshot["rating"]({"installments": [{"score": score}]}), "4.5")
        self.assertEqual(snapshot["rating"]({"installments": [{"score": {"story": 10}}]}), "—")
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "lists"
            snapshot["write_files"](output, {"fixture.md": "synthetic private snapshot"})
            self.assertEqual(stat.S_IMODE(output.stat().st_mode), 0o700)
            self.assertEqual(stat.S_IMODE((output / "fixture.md").stat().st_mode), 0o600)


if __name__ == "__main__":
    unittest.main()
