#!/usr/bin/env python3
"""Percorre rodovias de referência com as bases antigas e as novas e barra a atualização que piora os avisos.

Se o problema some com os radares oficiais anteriores, só eles ficam para trás. Senão, a base nova do
OpenStreetMap passa a contar como fora do normal e espera uma revisão.
"""
import argparse
import json
import pathlib
import shutil
import subprocess

ROOT = pathlib.Path(__file__).resolve().parents[2]
OFFICIAL = ROOT / "dados" / "oficiais.csv"
REPORT = ROOT / "core" / "build" / "trechos.txt"
OFFICIAL_NOTES = "- Radares oficiais"
# Avisos de radar fora da pista percorrida, somados os trechos: quantos a mais ainda são normais.
MAX_MORE, MAX_MORE_SHARE = 5, 0.10


def drive(previous):
    """As linhas do relatório, ou None se o teste falhou."""
    REPORT.unlink(missing_ok=True)
    command = ["./gradlew", ":core:test", "--tests", "*ReferenceRoutesTest", f"-PbasesAnteriores={previous}"]
    done = subprocess.run(command, cwd=ROOT, check=False).returncode == 0
    return REPORT.read_text(encoding="utf-8").splitlines() if done else None


def problems(lines):
    if lines is None:
        return ["O teste dos trechos falhou: um radar da pista ficou sem aviso, ou o teste não rodou. Veja o log."]
    rows = [line.split(";") for line in lines]
    found = [
        f"{name}: [este radar](https://www.openstreetmap.org/?mlat={latitude}&mlon={longitude}#map=17/{latitude}/{longitude}) sumiu."
        for kind, name, latitude, longitude in rows
        if kind == "perdido"
    ]
    before, after = (sum(int(row[place]) for row in rows if row[0] == "avisos") for place in (2, 3))
    if after - before > max(MAX_MORE, before * MAX_MORE_SHARE):
        found.append(f"Avisos de radar fora da pista foram de {before} para {after}.")
    return found


def listed(items):
    return "\n".join(f"- {item}" for item in items)


def verify(result, previous, run=drive):
    """Devolve o resultado da comparação com o que os trechos mostraram."""
    found = problems(run(previous))
    if not found:
        return {**result, "relatorio": result["relatorio"] + "\n\nTrechos de referência: nenhum radar perdido."}
    old = previous / OFFICIAL.name
    if old.read_bytes() != OFFICIAL.read_bytes():
        shutil.copyfile(old, OFFICIAL)
        notes = "\n".join(line for line in result["notas"].splitlines() if not line.startswith(OFFICIAL_NOTES))
        report = f"**Os radares oficiais novos pioraram os trechos de referência. Fica a cópia anterior:**\n\n{listed(found)}"
        result = {**result, "notas": notes, "relatorio": f"{result['relatorio']}\n\n{report}"}
        found = problems(run(previous))
        if not found:
            return result
    report = f"**Fora do normal nos trechos de referência:**\n\n{listed(found)}\n\n{result['relatorio']}"
    return {**result, "situacao": "estranha", "relatorio": report}


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("anteriores", type=pathlib.Path, help="pasta com openstreetmap.csv e oficiais.csv de antes")
    parser.add_argument("json", type=pathlib.Path, help="resultado de comparar.py, que recebe o daqui")
    args = parser.parse_args()
    result = verify(json.loads(args.json.read_text(encoding="utf-8")), args.anteriores.resolve())
    print(result["relatorio"])
    args.json.write_text(json.dumps(result, ensure_ascii=False), encoding="utf-8")


if __name__ == "__main__":
    main()
