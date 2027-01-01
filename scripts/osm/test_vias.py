"""python3 -m unittest discover -s scripts/osm"""
import pathlib
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import vias  # noqa: E402

NORTH = '60,OSM,0,,,trunk,1,"LINESTRING(-50.00000 -10.01000, -50.00000 -9.99000)"\n'
SOUTH = '60,OSM,0,,,trunk,1,"LINESTRING(-50.00020 -9.99000, -50.00020 -10.01000)"\n'


class ViasTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = pathlib.Path(folder.name)
        for state in vias.STATES:
            self.save(state, NORTH + SOUTH if state == "SP" else "")

    def save(self, state, rows, header=vias.COLUMNS):
        with zipfile.ZipFile(self.folder / f"{state}.zip", "w") as archive:
            archive.writestr(f"{state}/limites_trechos.csv", f"{header}\n{rows}")

    def test_nearest_first_with_heading(self):
        close, far = vias.near([(-10.0, -49.99995), (-10.0, -49.99)], self.folder, 100)
        self.assertEqual([(5, 0, "1"), (27, 180, "1")], [(round(road.distance), round(road.heading), road.oneway) for road in close])
        self.assertEqual([], far)

    def test_missing_or_changed(self):
        self.save("SP", NORTH, "outro,formato")
        self.assertRaises(vias.Unavailable, vias.near, [], self.folder, 100)
        (self.folder / "SP.zip").write_text("<html>")
        self.assertRaises(vias.Unavailable, vias.near, [], self.folder, 100)
        (self.folder / "SP.zip").unlink()
        self.assertRaises(vias.Unavailable, vias.near, [], self.folder, 100)


if __name__ == "__main__":
    unittest.main()
