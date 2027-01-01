import os
import pathlib
import subprocess
import tempfile
import unittest

HERE = pathlib.Path(__file__).resolve().parent
LINE = "{};Nome;2026-12-31;10;{};{}-2026-12-31.mapa\n"

# Um GitHub de mentira: guarda as chamadas e lista os releases, do mais novo para o mais antigo.
FAKE_GH = """#!/usr/bin/env bash
echo "$*" >> "$LOG"
case "$*" in
  "release create"*) exit "$CRIAR" ;;
  "release list"*) printf 'mapas-2026-10-01-1\\n' ;;
esac
"""


class PublishTest(unittest.TestCase):
    def publish(self, create="0", remote=None):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        root = pathlib.Path(temporary.name)
        maps, tools = root / "mapas", root / "bin"
        remote = remote or root / "remoto.git"
        maps.mkdir()
        tools.mkdir()
        (tools / "gh").write_text(FAKE_GH)
        (tools / "gh").chmod(0o755)
        for code in ("br", "sp"):
            (maps / f"{code}-2026-12-31.mapa").write_text("mapa")
        (maps / "mapas.csv").write_text("".join(LINE.format(c.upper(), "ab" * 32, c) for c in ("br", "sp")), encoding="utf-8")
        if not remote.exists():
            subprocess.run(["git", "init", "-q", "--bare", str(remote)], check=True)
        variables = {
            "GITHUB_RUN_NUMBER": "7", "GH_REPO": "a/b", "MAPAS_REMOTO": str(remote), "CRIAR": create,
            "LOG": str(root / "log"), "PATH": f"{tools}:{os.environ['PATH']}",
        }
        result = subprocess.run(
            [HERE / "publicar.sh", str(maps)], env={**os.environ, **variables}, capture_output=True, text=True
        )
        self.output = result.stdout + result.stderr
        return result.returncode, remote, (root / "log").read_text()

    def show(self, remote, *args):
        return subprocess.run(["git", "-C", str(remote), *args], capture_output=True, text=True).stdout

    def test_files_go_with_the_release_and_the_list_points_to_it(self):
        """Um release publicado é imutável: não aceita arquivos depois."""
        code, remote, log = self.publish()
        self.assertEqual(code, 0, self.output)
        create = next(line for line in log.splitlines() if line.startswith("release create"))
        self.assertIn("release create mapas-2026-12-31-7 ./br-2026-12-31.mapa ./sp-2026-12-31.mapa --prerelease --latest=false", create)
        self.assertNotIn("upload", log)
        self.assertNotIn("--target", log)
        files = [line.split(";")[5] for line in self.show(remote, "show", "mapas:mapas.csv").splitlines()]
        self.assertEqual(files, ["mapas-2026-12-31-7/br-2026-12-31.mapa", "mapas-2026-12-31-7/sp-2026-12-31.mapa"])
        self.assertIn("release delete mapas-2026-10-01-1 --yes --cleanup-tag", log)

    def test_second_edition_replaces_the_list(self):
        _, remote, _ = self.publish()
        code, _, _ = self.publish(remote=remote)
        self.assertEqual(code, 0, self.output)
        self.assertEqual(self.show(remote, "rev-list", "--count", "mapas").strip(), "1")

    def test_failed_release_keeps_the_list(self):
        code, remote, log = self.publish(create="1")
        self.assertNotEqual(code, 0)
        self.assertEqual(self.show(remote, "branch"), "")
        self.assertNotIn("delete", log)


if __name__ == "__main__":
    unittest.main()
