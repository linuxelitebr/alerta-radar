"""python3 -m unittest discover -s scripts/osm"""
import pathlib
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import trechos  # noqa: E402

GOOD = ["avisos;Dutra;40;44", "avisos;SP-075;0;0"]
LOST = GOOD + ["perdido;Dutra;-22.7;-43.8"]
RESULT = {"situacao": "normal", "notas": "- OSM.\n- Radares oficiais atualizados: 3.", "relatorio": "Tabela"}


class ProblemsTest(unittest.TestCase):
    def test_limits(self):
        self.assertEqual([], trechos.problems(GOOD))
        self.assertIn("sumiu", trechos.problems(LOST)[0])
        self.assertIn("40 para 46", trechos.problems(["avisos;Dutra;40;46"])[0])
        self.assertEqual([], trechos.problems(["avisos;Dutra;100;110"]))
        self.assertIn("falhou", trechos.problems(None)[0])


class VerifyTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.previous = pathlib.Path(folder.name) / "antes"
        self.previous.mkdir()
        (self.previous / "oficiais.csv").write_text("velho")
        self.official = pathlib.Path(folder.name) / "oficiais.csv"
        self.official.write_text("novo")
        patch = mock.patch.object(trechos, "OFFICIAL", self.official)
        patch.start()
        self.addCleanup(patch.stop)

    def verify(self, *reports):
        run = mock.Mock(side_effect=reports)
        result = trechos.verify(RESULT, self.previous, run)
        self.assertEqual(len(reports), run.call_count)
        return result

    def test_good(self):
        result = self.verify(GOOD)
        self.assertEqual(("normal", RESULT["notas"]), (result["situacao"], result["notas"]))
        self.assertEqual("novo", self.official.read_text())

    def test_bad_official_points_stay_behind(self):
        result = self.verify(LOST, GOOD)
        self.assertEqual(("normal", "- OSM."), (result["situacao"], result["notas"]))
        self.assertIn("sumiu", result["relatorio"])
        self.assertEqual("velho", self.official.read_text())

    def test_bad_map_waits_for_review(self):
        self.assertEqual("estranha", self.verify(LOST, LOST)["situacao"])
        self.official.write_text("velho")
        self.assertEqual("estranha", self.verify(None)["situacao"])


if __name__ == "__main__":
    unittest.main()
