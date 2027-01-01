#!/usr/bin/env python3
"""Decide o que fazer com a base nova do OpenStreetMap e, se for o caso, prepara a versão de correção."""
import argparse
import datetime
import json
import os
import pathlib
import re
import subprocess

ROOT = pathlib.Path(__file__).resolve().parents[2]
GRADLE = "app/build.gradle.kts"
CHANGELOG = "CHANGELOG.md"
UNRELEASED = "## [Não publicado]"
TAG = re.compile(r"v(\d+)\.(\d+)\.(\d+)")
CODE = re.compile(r"versionCode = (\d+)")
NAME = re.compile(r'versionName = "([^"]+)"')
# Mudanças nestes arquivos não alteram o APK.
HARMLESS = re.compile(r"(docs|scripts|samples|\.github)/|[^/]+\.md$|LICENSE$|\.git|(app|core)/src/(test|androidTest)/|dados/(openstreetmap|oficiais)\.csv$")


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, check=True, capture_output=True, text=True).stdout


def tags(*args):
    found = [tag for tag in git("tag", *args).split() if TAG.fullmatch(tag)]
    return sorted(found, key=lambda tag: tuple(map(int, TAG.fullmatch(tag).groups())))


def app_files(paths):
    return [path for path in paths if path and not HARMLESS.match(path)]


def unreleased_notes(changelog):
    _, found, rest = changelog.partition(UNRELEASED + "\n")
    return rest.split("\n## [", 1)[0].strip() if found else ""


def reasons_to_wait(tag, gradle, changelog, changed, released):
    """Por que a main não pode virar versão sozinha. Vazio: nada além dos dados mudou desde a última."""
    found = []
    name = NAME.search(gradle).group(1)
    if f"v{name}" != tag:
        found.append(f"A versão da `main` é {name}, mas a última tag é {tag}.")
    if not released:
        found.append(f"A tag {tag} não tem uma versão publicada.")
    if app_files(changed):
        found.append(f"Há mudanças no app ainda não publicadas: {len(app_files(changed))} arquivos.")
    if unreleased_notes(changelog):
        found.append("O CHANGELOG tem itens em \"Não publicado\".")
    return found


def decide(status, mode, accept, reasons):
    """Devolve lancar, pr, nada ou parar."""
    if status == "igual":
        return "nada"
    if status == "estranha" and not accept:
        return "parar"
    if accept or mode == "pr":
        return "pr"
    if status == "pequena":
        return "nada"
    return "pr" if reasons else "lancar"


def next_version(gradle, used_codes):
    major, minor, patch = map(int, NAME.search(gradle).group(1).split("."))
    code = max([int(CODE.search(gradle).group(1)), *used_codes]) + 1
    return f"{major}.{minor}.{patch + 1}", code


def bump(gradle, name, code):
    return NAME.sub(f'versionName = "{name}"', CODE.sub(f"versionCode = {code}", gradle, count=1), count=1)


def add_release(changelog, name, date, notes):
    # Um "Não publicado" vazio continua no topo.
    start = re.search(r"^## \[(?!Não publicado)", changelog, re.MULTILINE).start()
    return f"{changelog[:start]}## [{name}] - {date}\n\n### Mudado\n\n{notes}\n\n{changelog[start:]}"


def add_unreleased(changelog, notes):
    if UNRELEASED not in changelog:
        start = changelog.index("## [")
        return f"{changelog[:start]}{UNRELEASED}\n\n### Mudado\n\n{notes}\n\n{changelog[start:]}"
    start = changelog.index(UNRELEASED) + len(UNRELEASED)
    end = changelog.find("\n## [", start)
    end = len(changelog) if end < 0 else end
    section = changelog[start:end]
    if "### Mudado\n\n" in section:
        section = section.replace("### Mudado\n\n", f"### Mudado\n\n{notes}\n", 1)
    else:
        section = f"{section.rstrip()}\n\n### Mudado\n\n{notes}\n"
    return changelog[:start] + section + changelog[end:]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("comparacao", help="JSON gravado por comparar.py")
    parser.add_argument("--modo", choices=("lancar", "pr"), default="lancar")
    parser.add_argument("--aceitar", action="store_true", help="abre o pull request mesmo com a base fora do normal")
    parser.add_argument("--publicada", action="store_true", help="a última tag tem uma versão publicada")
    parser.add_argument("--resumo", required=True, help="grava aqui o resumo em Markdown")
    args = parser.parse_args()

    comparison = json.loads(pathlib.Path(args.comparacao).read_text(encoding="utf-8"))
    gradle, changelog = ((ROOT / path).read_text(encoding="utf-8") for path in (GRADLE, CHANGELOG))
    tag = tags("--merged", "HEAD")[-1]
    changed = git("diff", "--name-only", tag, "HEAD").splitlines()
    reasons = reasons_to_wait(tag, gradle, changelog, changed, args.publicada)
    action = decide(comparison["situacao"], args.modo, args.aceitar, reasons)

    codes = [int(CODE.search(git("show", f"{old}:{GRADLE}")).group(1)) for old in tags()]
    name, code = next_version(gradle, codes)
    if action == "lancar" and f"v{name}" in tags():
        raise SystemExit(f"A tag v{name} já existe.")
    text = {
        "lancar": f"Lança a versão {name}, só com os pontos novos do OpenStreetMap.",
        "pr": "Atualiza os pontos do OpenStreetMap. Os pontos saem na próxima versão.",
        "nada": "A base mudou pouco ou nada. Fica para o mês seguinte.",
        "parar": "A base nova está fora do normal. Nada foi publicado.",
    }[action]
    if action == "pr" and reasons:
        text += "\n\nNão virou versão sozinha porque:\n\n" + "\n".join(f"- {reason}" for reason in reasons)
    pathlib.Path(args.resumo).write_text(f"{text}\n\n{comparison['relatorio']}\n", encoding="utf-8")

    if action == "lancar":
        date = datetime.date.today().isoformat()
        (ROOT / GRADLE).write_text(bump(gradle, name, code), encoding="utf-8")
        (ROOT / CHANGELOG).write_text(add_release(changelog, name, date, comparison["notas"]), encoding="utf-8")
    elif action == "pr":
        (ROOT / CHANGELOG).write_text(add_unreleased(changelog, comparison["notas"]), encoding="utf-8")
    outputs = f"acao={action}\nversao={name}\n"
    print(outputs)
    if "GITHUB_OUTPUT" in os.environ:
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as file:
            file.write(outputs)


if __name__ == "__main__":
    main()
