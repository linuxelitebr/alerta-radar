"""python3 -m unittest discover -s scripts/osm"""
import collections
import os
import pathlib
import random
import subprocess
import sys
import tempfile
import unittest

HERE = pathlib.Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]

import atualizar_osm  # noqa: E402
import comparar  # noqa: E402
import versao  # noqa: E402
from comparar import BUMP, CAMERA, TOLL, Point  # noqa: E402

BASE = comparar.read(HERE.parents[1] / "dados" / "openstreetmap.csv")
CAMERAS = [point for point in BASE if point.kind == CAMERA]
ORDINARY = [Point(-10 - index / 100, -50.0, CAMERA, 60) for index in range(80)]


def without(points):
    gone = set(points)
    return [point for point in BASE if point not in gone]


class CompareTest(unittest.TestCase):
    def status(self, after):
        return comparar.compare(BASE, after)["situacao"]

    def assert_strange(self, after, text):
        result = comparar.compare(BASE, after)
        self.assertEqual("estranha", result["situacao"])
        self.assertIn(text, result["relatorio"])

    def test_same_small_and_normal(self):
        self.assertEqual("igual", self.status(BASE))
        self.assertEqual("pequena", self.status(BASE + ORDINARY[:10]))
        self.assertEqual("normal", self.status(BASE + ORDINARY))

    def test_many_removed(self):
        self.assert_strange(without(random.Random(1).sample(CAMERAS, 300)), "Radares: 300 saíram")

    def test_region_removed(self):
        totals = collections.Counter(map(comparar.cell, CAMERAS))
        region = next(region for region, total in totals.items() if 20 <= total <= 60)
        gone = [point for point in CAMERAS if comparar.cell(point) == region]
        self.assertLess(len(gone) / len(CAMERAS), comparar.MAX_REMOVED[CAMERA])
        self.assert_strange(without(gone), "nesta região")

    def test_checkpoints(self):
        for name, (box, limit) in comparar.CHECKPOINTS.items():
            here = [point for point in CAMERAS if comparar.inside(point, box)]
            self.assertGreater(len(here), limit * 5)
            self.assertNotEqual("estranha", self.status(without(here[:limit])))
            self.assert_strange(without(here[: limit + 1]), name)

    def test_region_import(self):
        points = [Point(-10.5 + index / 1_000, -50.5, CAMERA, 60) for index in range(200)]
        self.assert_strange(BASE + points, "entraram 200")

    def test_outside_brazil_and_unknown(self):
        self.assert_strange(BASE + [Point(48.8, 2.3, CAMERA, 50)], "fora do Brasil")
        self.assert_strange(BASE + [Point(-10.0, -50.0, "Outro", 0)], "desconhecido")

    def test_limits_changed(self):
        chosen = set(random.Random(1).sample(CAMERAS, 400))
        self.assert_strange([point._replace(limit=30) if point in chosen else point for point in BASE], "mudaram de limite")

    def test_moved_is_not_removed(self):
        before = [Point(-10.0, -50.0, CAMERA, 60), Point(-10.0004, -50.0, CAMERA, 60), Point(-11.0, -50.0, CAMERA, 60)]
        after = [Point(-10.0001, -50.0, CAMERA, 60), Point(-10.0005, -50.0, CAMERA, 80), Point(-11.01, -50.0, CAMERA, 60)]
        change = comparar.changes(before, after)[CAMERA]
        self.assertEqual((2, 1, 1, 1), (len(change.moved), len(change.removed), len(change.added), len(change.limits)))
        # Tipos diferentes no mesmo lugar não formam par.
        change = comparar.changes([before[0]], [before[0]._replace(kind=BUMP)])
        self.assertEqual((1, 1, 0), (len(change[CAMERA].removed), len(change[BUMP].added), len(change[TOLL].added)))


class DownloadTest(unittest.TestCase):
    def test_second_server(self):
        calls = []

        def ask(server, _):
            calls.append(server)
            if server == atualizar_osm.SERVERS[0]:
                raise OSError("recusado")
            return ["pontos"]

        original, atualizar_osm.ask = atualizar_osm.ask, ask
        try:
            self.assertEqual(["pontos"], atualizar_osm.from_overpass())
            self.assertEqual(list(atualizar_osm.SERVERS), calls)
            atualizar_osm.ask = lambda *_: (_ for _ in ()).throw(ValueError("incompleta"))
            with self.assertRaises(SystemExit):
                atualizar_osm.from_overpass(pause=0)
        finally:
            atualizar_osm.ask = original


GRADLE = 'versionCode = 14\n        versionName = "0.9.0"\n'
CHANGES = "# Mudanças\n\n## [0.9.0] - 2026-12-31\n\n### Mudado\n\n- Antigo.\n"


class VersionTest(unittest.TestCase):
    def test_decide(self):
        cases = {
            ("normal", "lancar", False, ()): "lancar",
            ("normal", "lancar", False, ("motivo",)): "pr",
            ("normal", "pr", False, ()): "pr",
            ("pequena", "lancar", False, ()): "nada",
            ("pequena", "pr", False, ()): "pr",
            ("igual", "pr", True, ()): "nada",
            ("estranha", "lancar", False, ()): "parar",
            ("estranha", "pr", False, ()): "parar",
            ("estranha", "lancar", True, ()): "pr",
        }
        for case, action in cases.items():
            self.assertEqual(action, versao.decide(*case), case)

    def test_reasons(self):
        def reasons(tag="v0.9.0", changelog=CHANGES, changed=(), released=True):
            return len(versao.reasons_to_wait(tag, GRADLE, changelog, changed, released))

        harmless = ["README.md", "docs/DADOS.md", ".github/workflows/ci.yml", "scripts/osm/versao.py", "dados/openstreetmap.csv",
                    "core/src/test/kotlin/A.kt", "app/src/androidTest/java/A.kt"]
        self.assertEqual(0, reasons(changed=harmless))
        for path in ("app/src/main/res/values/strings.xml", "core/build.gradle.kts", "gradle/libs.versions.toml",
                     "dados/comunidade.csv"):
            self.assertEqual(1, reasons(changed=[path]), path)
        self.assertEqual(1, reasons(tag="v0.8.0"))
        self.assertEqual(1, reasons(released=False))
        self.assertEqual(1, reasons(changelog=versao.add_unreleased(CHANGES, "- Novo.")))

    def test_version(self):
        self.assertEqual(("0.9.1", 15), versao.next_version(GRADLE, [13, 14]))
        self.assertEqual(("0.9.1", 21), versao.next_version(GRADLE, [20]))
        self.assertEqual('versionCode = 15\n        versionName = "0.9.1"\n', versao.bump(GRADLE, "0.9.1", 15))

    def test_changelog(self):
        released = versao.add_release(CHANGES, "0.9.1", "2027-02-01", "- Pontos.")
        self.assertTrue(released.startswith("# Mudanças\n\n## [0.9.1] - 2027-02-01\n\n### Mudado\n\n- Pontos.\n\n## [0.9.0]"))
        once = versao.add_unreleased(CHANGES, "- Um.")
        self.assertEqual("### Mudado\n\n- Um.", versao.unreleased_notes(once))
        self.assertEqual("### Mudado\n\n- Dois.\n- Um.", versao.unreleased_notes(versao.add_unreleased(once, "- Dois.")))
        fixed = once.replace("### Mudado\n\n- Um.", "### Corrigido\n\n- Erro.")
        twice = versao.add_unreleased(fixed, "- Um.")
        self.assertEqual("### Corrigido\n\n- Erro.\n\n### Mudado\n\n- Um.", versao.unreleased_notes(twice))
        self.assertIn("- Um.\n\n## [0.9.0]", twice)


# Um GitHub de mentira: responde às chamadas de publicar.sh e faz o merge no repositório local.
FAKE_GH = """#!/usr/bin/env bash
echo "$*" >> "$LOG"
case "$*" in
  *rules/branches/main*) printf 'build\\nemulador (30)\\n' ;;
  *check-runs*) printf 'build\\tsuccess\\noutro\\tfailure\\nemulador (30)\\t%s\\n' "$TESTES" ;;
  *commits/main*) if [ -n "$MUDOU" ]; then echo outro; else git -C "$REMOTE" rev-parse main; fi ;;
  *"PUT repos/a/b/pulls/7/merge"*)
    sha=$(git -C "$REMOTE" -c user.name=a -c user.email=a@example.com commit-tree -p main -m merge "base-osm/atualizar^{tree}")
    git -C "$REMOTE" update-ref refs/heads/main "$sha"; echo "$sha" ;;
  *"POST repos/a/b/pulls"*) echo 7 ;;
  *releases/tags*) if [ -n "$FALHOU" ]; then exit 1; fi; echo url ;;
  *release.yml/runs*) echo 1 ;;
esac
"""


class PublishTest(unittest.TestCase):
    def publish(self, action="lancar", **env):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        root = pathlib.Path(temporary.name)
        remote, work, tools = root / "remote.git", root / "work", root / "bin"
        tools.mkdir()
        (tools / "gh").write_text(FAKE_GH)
        (tools / "gh").chmod(0o755)
        (root / "resumo.md").write_text("Resumo")

        def git(*args, cwd=work):
            identity = ["-c", "user.name=a", "-c", "user.email=a@example.com"]
            return subprocess.run(["git", *identity, *args], cwd=cwd, check=True, capture_output=True, text=True).stdout.strip()

        git("init", "-q", "--bare", "-b", "main", str(remote), cwd=root)
        git("clone", "-q", str(remote), str(work), cwd=root)
        git("switch", "-q", "-C", "main")
        files = [work / path for path in ("dados/openstreetmap.csv", "dados/oficiais.csv", "CHANGELOG.md", "app/build.gradle.kts")]
        for file in files:
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text("antes")
        git("add", ".")
        git("commit", "-qm", "inicio")
        git("push", "-q", "origin", "main")
        for file in files:
            file.write_text("depois")
        base = git("rev-parse", "HEAD")
        variables = {
            "ACAO": action, "VERSAO": "0.9.1", "BASE": base, "RESUMO": str(root / "resumo.md"), "GH_TOKEN": "x",
            "GITHUB_REPOSITORY": "a/b", "PAUSA": "0", "REMOTE": str(remote), "LOG": str(root / "log"), "TESTES": "success",
            "MUDOU": "", "FALHOU": "", "PATH": f"{tools}:{os.environ['PATH']}",
        }
        result = subprocess.run(
            [HERE / "publicar.sh"], cwd=work, env={**os.environ, **variables, **env}, capture_output=True, text=True
        )
        self.output = result.stdout + result.stderr
        merged = git("rev-parse", "main", cwd=remote) != base
        return result.returncode, merged, git("tag", cwd=remote), (root / "log").read_text()

    def test_release(self):
        code, merged, tag, _ = self.publish()
        self.assertEqual((0, True, "v0.9.1"), (code, merged, tag), self.output)

    def test_only_pull_request(self):
        code, merged, tag, log = self.publish("pr")
        self.assertEqual((0, False, ""), (code, merged, tag), self.output)
        self.assertIn("POST repos/a/b/pulls", log)

    def test_stops_before_merge(self):
        for env in ({"TESTES": "failure"}, {"MUDOU": "1"}):
            code, merged, tag, _ = self.publish(**env)
            self.assertEqual((1, False, ""), (code, merged, tag), self.output)

    def test_release_failed(self):
        code, _, tag, _ = self.publish(FALHOU="1")
        self.assertEqual((1, "v0.9.1"), (code, tag))
        self.assertIn("a versão não saiu", self.output)


if __name__ == "__main__":
    unittest.main()
