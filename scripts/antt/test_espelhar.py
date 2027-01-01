"""python3 -m unittest discover -s scripts/antt"""
import contextlib
import datetime
import http.client
import io
import json
import pathlib
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import espelhar  # noqa: E402

DAY = datetime.date(2026, 5, 1)
URL = espelhar.HOST + "dataset/radar/resource/b/download/radares.csv"
HEADER = "concessionaria;rodovia;uf;km_m;sentido;situacao;latitude;longitude;velocidade_leve\n"


def table(rows=600, latitude="-22,5", encoding="utf-8"):
    line = f"Concessão Fictícia;BR-000;RJ;1,5;Crescente;Ativo;{latitude};-43,5;80\n"
    return (HEADER + line * rows).encode(encoding)


def resource(name="Dados dos Radares", created="2026-04-28T10:00:00", url=URL, kind="CSV", modified=None):
    return {"name": name, "created": created, "last_modified": modified, "url": url, "format": kind}


def catalog(*resources):
    return json.dumps({"result": {"resources": resources}}).encode()


class CatalogTest(unittest.TestCase):
    def test_newest_csv(self):
        old = resource(created="2026-03-28T10:00:00", url=espelhar.HOST + "a.csv")
        dictionary = resource(name="Dicionário de Dados", created="2026-06-01T10:00:00")
        pdf = resource(created="2026-07-01T10:00:00", kind="PDF")
        self.assertEqual(("2026-04-28", URL), espelhar.newest(catalog(old, resource(), dictionary, pdf)))

    def test_refused(self):
        outside = catalog(resource(url="https://exemplo.com/radares.csv"))
        for body in (b"<html>", b"[]", b"{}", catalog(), catalog({"name": "x"}), outside):
            with self.subTest(body=body), self.assertRaises(espelhar.Invalid):
                espelhar.newest(body)


class ValidationTest(unittest.TestCase):
    def test_accepted(self):
        for body in (table(), table(encoding="latin-1"), table().replace(b",", b".").replace(b";", b",")):
            self.assertEqual(600, espelhar.count(body))

    def test_refused(self):
        bodies = {
            "vazio": b"",
            "página de erro": b"<html><body>Erro</body></html>",
            "poucas linhas": table(100),
            "sem coordenada": table(latitude=""),
            "fora do Brasil": table(latitude="48,8"),
            "coluna faltando": table().replace(b"sentido", b"outra", 1),
        }
        for name, body in bodies.items():
            with self.subTest(name), self.assertRaises(espelhar.Invalid):
                espelhar.count(body)


class SaveTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.folder = pathlib.Path(temporary.name)
        self.save(table())

    def save(self, body, updated="2026-04-28", days=0):
        return espelhar.save(self.folder, body, updated, URL, DAY + datetime.timedelta(days))

    def source(self):
        return json.loads((self.folder / "fonte.json").read_text(encoding="utf-8"))

    def history(self):
        return sorted(path.name for path in (self.folder / "historico").iterdir())

    def test_first_copy(self):
        self.assertEqual(table(), (self.folder / "radares.csv").read_bytes())
        self.assertEqual(["radares-2026-04-28.csv"], self.history())
        self.assertEqual(600, self.source()["radares"])
        self.assertIn("ANTT", self.source()["fonte"])

    def test_same_file_is_not_committed_every_day(self):
        self.assertIsNone(self.save(table(), days=6))
        self.assertIsNotNone(self.save(table(), days=7))
        self.assertEqual("2026-05-08", self.source()["conferido_em"])
        self.assertEqual(1, len(self.history()))

    def test_new_file_keeps_the_old_one(self):
        self.save(table(700), "2026-06-28", days=60)
        self.assertEqual(700, self.source()["radares"])
        self.assertEqual(["radares-2026-04-28.csv", "radares-2026-06-28.csv"], self.history())

    def test_changed_with_the_same_date(self):
        self.save(table(700), days=3)
        self.assertEqual(table(), (self.folder / "historico/radares-2026-04-28.csv").read_bytes())
        self.assertEqual(2, len(self.history()))

    def test_bad_file_changes_nothing(self):
        before = self.source()
        for body, updated in ((b"", "2026-06-28"), (table(479 + 20), "2026-06-28"), (table(700), "2026-03-28")):
            with self.subTest(len(body)), self.assertRaises(espelhar.Invalid):
                self.save(body, updated, days=60)
            self.assertEqual(table(), (self.folder / "radares.csv").read_bytes())
            self.assertEqual(before, self.source())

    def test_large_drop(self):
        self.save(table(1000), "2026-06-28")
        with self.assertRaisesRegex(espelhar.Invalid, "caiu de 1000 para 799"):
            self.save(table(799), "2026-07-28")
        self.save(table(800), "2026-07-28")


class RunTest(unittest.TestCase):
    def run_main(self, folder, answers):
        arguments = ["espelhar.py", str(folder), "--tentativas", "3", "--pausa", "0"]
        out, err = io.StringIO(), io.StringIO()
        with mock.patch.object(sys, "argv", arguments), mock.patch.object(espelhar, "get", side_effect=answers):
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                espelhar.main()
        return out.getvalue(), err.getvalue()

    def test_retries_until_it_answers(self):
        failures = [ConnectionResetError("caiu"), catalog(resource()), http.client.IncompleteRead(b"")]
        with tempfile.TemporaryDirectory() as folder:
            out, _ = self.run_main(folder, [*failures, catalog(resource()), table()])
            self.assertEqual("radares da ANTT de 2026-04-28, 600 linhas\n", out)

    def test_offline_keeps_the_copy_and_warns_late(self):
        with tempfile.TemporaryDirectory() as name:
            folder = pathlib.Path(name)
            self.assertIn("::warning::", self.run_main(folder, [OSError()] * 3)[1])
            self.assertEqual([], list(folder.iterdir()))
            today = datetime.datetime.now(datetime.timezone.utc).date()
            espelhar.save(folder, table(), "2026-04-28", URL, today - datetime.timedelta(30))
            self.run_main(folder, [OSError()] * 3)
            source = folder / "fonte.json"
            source.write_text(source.read_text().replace(str(today - datetime.timedelta(30)), "2026-01-01"))
            with self.assertRaisesRegex(SystemExit, "não responde desde 2026-01-01"):
                self.run_main(folder, [OSError()] * 3)

    def test_invalid_answer_fails(self):
        with tempfile.TemporaryDirectory() as folder, self.assertRaisesRegex(SystemExit, "recusado"):
            self.run_main(folder, [catalog(resource()), b"<html>"])


if __name__ == "__main__":
    unittest.main()
