"""python3 -m unittest discover -s scripts/osm"""
import contextlib
import datetime
import io
import json
import os
import pathlib
import sys
import tempfile
import unittest
from unittest import mock

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))

import atualizar_oficiais as official  # noqa: E402

HEADER = "lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg\n"
TODAY = datetime.date(2027, 2, 1)


def row(index=0, source="ANTT", kind="FIXED", limit="60", active="1", end=",", latitude=None):
    return f"{latitude or -10 - index / 1000},-50.0,{kind},{limit},{source},{active},{end},90\n"


# As duas pistas de uma rodovia, com o ponto na de rumo 90, o mesmo de row().
ROADS = [official.vias.Road(5, 90, "1"), official.vias.Road(20, 270, "1")]
FIVE = ["ANTT", "DER-SP", "DNIT", "CET-SP", "BHTRANS"]


def table(count=850, extra="", start=0):
    """[count] radares fictícios de cada órgão."""
    rows = [
        row(start + number * len(FIVE) + place, source)
        for number in range(count)
        for place, source in enumerate(FIVE)
    ]
    return HEADER + "".join(rows) + extra


class CollectTest(unittest.TestCase):
    def lines(self, *rows):
        return official.collect(HEADER + "".join(rows))

    def test_sources_and_active(self):
        rows = [row(1), row(2, "ANTT+OSM"), row(3, "OSM"), row(4, "INMETRO+OSM"), row(5, "DETRAN-DF"), row(6, active="0")]
        self.assertEqual(2, len(self.lines(*rows)))

    def test_kinds_and_limits(self):
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - ANTT rumo 90@60"], self.lines(row()))
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - ANTT rumo 90"], self.lines(row(limit="")))
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - ANTT rumo 90"], self.lines(row(limit="300")))
        self.assertEqual(["-50.00000,-10.00000,Semaforo com Camera - ANTT rumo 90"], self.lines(row(kind="RED_LIGHT", limit="")))
        self.assertEqual(["-50.00000,-10.00000,Semaforo com Radar - ANTT rumo 90@60"], self.lines(row(kind="RED_LIGHT")))

    def test_source_is_kept_and_untrusted_limit_is_not(self):
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - DNIT+DER-GO rumo 90@60"], self.lines(row(source="DER-GO+DNIT+OSM")))
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - DER-SP+CET-SP@60"], self.lines(row(source="CET-SP+DER-SP")))
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - PMF"], self.lines(row(source="PMF")))

    def test_section_has_both_ends(self):
        self.assertEqual(2, len(self.lines(row(kind="SECTION", end="-10.5,-50.1"))))

    def test_refused(self):
        bodies = ["", "<html>", "lat,lng\n1,2\n", HEADER + row(kind="NOVO"), HEADER + row(latitude="48.8"), HEADER + row(latitude="x")]
        for body in bodies:
            with self.subTest(body[:40]), self.assertRaises(official.Refused):
                official.collect(body)


class QualityTest(unittest.TestCase):
    def test_same_pole_becomes_one_point(self):
        near, far = "-50.00003,-10.00000,Radar Fixo - ", "-50.00010,-10.00000,Radar Fixo - "
        lines = ["-50.00000,-10.00000,Radar Fixo - DNIT@80", near + "ANTT@60", far + "ANTT@60"]
        self.assertEqual(["-50.00000,-10.00000,Radar Fixo - ANTT+DNIT@60", lines[2]], official.join_repeated(lines))
        self.assertEqual([near + "ANTT@60"], official.join_repeated([near + "ANTT@60", near + "ANTT"]))
        light = "-50.00000,-10.00000,Semaforo com Camera - ANTT"
        self.assertEqual(2, len(official.join_repeated([light, near + "ANTT@60"])))

    def test_limits_that_do_not_match_the_map(self):
        lines = [f"-50.00000,-10.{number:03}00,Radar Fixo - {source}@60" for number, source in enumerate(["ANTT"] * 20 + ["DNIT"] * 19)]
        different = [line.replace("@60", "@80") for line in lines]
        map_lines = [line.replace(" - ANTT", "").replace(" - DNIT", "") for line in different]
        official.check_limits(different, map_lines)
        with self.assertRaisesRegex(official.Refused, "ANTT: só 15 de 20"):
            official.check_limits(different[:15] + lines[15:20] + lines[20:], map_lines)
        official.check_limits(different[:16] + lines[16:], map_lines)

    def test_points_off_the_road_leave(self):
        lines = [f"-50.00000,-10.{number:03}00,Radar Fixo - ANTT" for number in range(40)]
        self.assertEqual(lines[2:], official.on_road(lines, [[]] * 2 + [["via"]] * 38))
        with self.assertRaisesRegex(official.Refused, "3 pontos"):
            official.on_road(lines, [[]] * 3 + [["via"]] * 37)

    def test_heading_needs_the_road(self):
        road = official.vias.Road
        own, other = road(5, 90, "1"), road(17, 271, "1")
        self.assertTrue(official.is_certain(92, [own, other]))
        doubts = {
            "sem via": [],
            "só a própria pista": [own],
            "pista contrária": [road(5, 270, "1"), road(17, 90, "1")],
            "pistas coladas": [own, road(12, 270, "1")],
            "mão dupla": [road(5, 90, "0"), other],
            "mão dupla ao lado": [own, road(9, 90, "0"), other],
            "longe": [road(40, 90, "1"), road(60, 270, "1")],
        }
        for name, roads in doubts.items():
            with self.subTest(name):
                self.assertFalse(official.is_certain(92, roads))
        line = "-50.00000,-10.00000,Radar Fixo - ANTT"
        lines = [f"{line} rumo 92@60", f"{line} rumo 92", f"{line}@60"]
        self.assertEqual(lines, official.keep_certain_headings(lines, [[own, other]] * 3))
        self.assertEqual([f"{line}@60", line, f"{line}@60"], official.keep_certain_headings(lines, [[own]] * 3))

    def test_pole_with_two_headings_has_none(self):
        line = "-50.00000,-10.00000,Radar Fixo - ANTT"
        for other, joined in ((" rumo 90", " rumo 90"), (" rumo 270", ""), ("", "")):
            self.assertEqual([line + joined + "@60"], official.join_repeated([f"{line} rumo 90@60", f"{line}{other}@60"]))

    def test_without_the_roads_nothing_changes(self):
        with mock.patch.object(official.vias, "download", side_effect=OSError("404")):
            self.assertRaises(official.Refused, official.find_roads, [])
        with mock.patch.object(official.vias, "download"):
            self.assertRaises(official.Refused, official.find_roads, [])


class UpdateTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.path = pathlib.Path(folder.name) / "oficiais.csv"
        self.map = self.path.with_name("openstreetmap.csv")
        self.map.write_text("# Mapa\n-50.0,-10.0,Radar Fixo@60\n")
        self.update(table(), "2027-01-10")
        self.before = self.path.read_text(encoding="utf-8")

    def update(self, text, date="2027-01-31", today=TODAY, roads=lambda lines: [ROADS] * len(lines)):
        return official.update(self.path, lambda: (text, date), today, roads, self.map)

    def assert_kept(self, result, reason, old=False):
        report, notes, is_old = result
        self.assertIn("fica a cópia de 2027-01-10", report)
        self.assertIn(reason, report)
        self.assertIsNone(notes)
        self.assertEqual(old, is_old)
        self.assertEqual(self.before, self.path.read_text(encoding="utf-8"))

    def test_writes_the_app_format(self):
        self.assertEqual("2027-01-10", official.read(self.path)[1])
        self.assertEqual(4250, len(official.read(self.path)[0]))

    def test_normal_and_same(self):
        report, notes, _ = self.update(table(extra=row(9000)))
        self.assertIn("4251 pontos; 1 entraram", report)
        self.assertIn("4251 pontos", notes)
        self.assertIsNone(self.update(table(extra=row(9000)))[1])

    def test_off_road_points_are_reported(self):
        report, notes, _ = self.update(table(extra=row(9000)), roads=lambda lines: [[]] + [ROADS] * (len(lines) - 1))
        self.assertIn("4250 pontos; 1 entraram", report)
        self.assertIn("1 ficaram de fora", report)
        self.assertNotIn("ficaram de fora", notes)

    def test_bad_data_keeps_the_copy(self):
        self.assert_kept(self.update("<html>"), "faltam colunas")
        self.assert_kept(self.update(table(700)), "só 3500 pontos")
        self.assert_kept(self.update(table(start=500)), "sumiram")
        self.assert_kept(self.update(table(1100)), "entraram")
        self.assert_kept(self.update(table(), "2027-01-09"), "mais antigos")
        self.assert_kept(self.update(table(850).replace(",DNIT,", ",ANTT,")), "DNIT caiu de 850 para 0")

    def test_removed_source_leaves_even_without_the_project(self):
        self.update(table(extra=row(9000, "DNIT+ANTT")))
        with mock.patch.dict(official.SOURCES):
            del official.SOURCES["DNIT"]
            self.update("<html>")
            lines = official.read(self.path)[0]
            self.assertEqual(3401, len(lines))
            self.assertNotIn("DNIT", self.path.read_text(encoding="utf-8").split("\n", 4)[1])
            self.assertIn("3401 pontos", self.update(table(extra=row(9000, "DNIT+ANTT")))[0])

    def test_project_gone(self):
        def gone():
            with mock.patch.object(official, "get", side_effect=OSError("404")):
                return official.download(pause=0)

        self.assert_kept(official.update(self.path, gone, TODAY), "não respondeu")
        self.assert_kept(official.update(self.path, gone, datetime.date(2027, 6, 1)), "não respondeu", old=True)

    def test_main_adds_to_the_comparison_and_never_fails(self):
        folder = self.path.parent
        comparison, output = folder / "comparacao.json", folder / "saida"
        comparison.write_text(json.dumps({"situacao": "normal", "notas": "- OSM.", "relatorio": "Tabela"}))
        arguments = ["x", "--json", str(comparison)]
        patches = (
            mock.patch.object(official, "OUTPUT", self.path),
            mock.patch.object(official, "get", side_effect=OSError("404")),
            mock.patch.object(official.time, "sleep"),
            mock.patch.object(sys, "argv", arguments),
            mock.patch.dict(os.environ, {"GITHUB_OUTPUT": str(output)}),
        )
        with contextlib.ExitStack() as stack, contextlib.redirect_stdout(io.StringIO()):
            for patch in patches:
                stack.enter_context(patch)
            official.main()
        result = json.loads(comparison.read_text())
        self.assertEqual("- OSM.", result["notas"])
        self.assertIn("Tabela\n\nRadares oficiais: fica a cópia", result["relatorio"])
        self.assertIn("parados=", output.read_text())


if __name__ == "__main__":
    unittest.main()
