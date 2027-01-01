#!/usr/bin/env python3
"""Compara a medição do medir.py com os limites. Memória fora do limite reprova; CPU só avisa.

Uso: conferir.py medicao.json
"""
import json
import os
import pathlib
import statistics
import sys

# De onde saíram: docs/DESEMPENHO.md.
MAX_MB = {"java": 15, "nativo": 22, "pss": 50}
MAX_GROWTH_MB = {"java": 0.3, "nativo": 0.4, "pss": 3}
MAX_THREAD_GROWTH = 3
MAX_THREADS = 55
MAX_SCREENS = 1
CPU_WARNING = 1.30

NAMES = {"java": "Java em uso", "nativo": "Nativa em uso", "pss": "Total (PSS)"}
PHASES = {"trajeto": "no trajeto", "ciclos": "ao ligar e desligar", "mapa": "ao abrir e fechar o mapa"}


def growth(samples, key):
    """Diferença entre o fim e o começo. A mediana de cada metade ignora uma leitura isolada fora da curva."""
    values = [sample[key] for sample in samples]
    half = len(values) // 2
    return statistics.median(values[-half:]) - statistics.median(values[:half])


def check_memory(memory):
    """Devolve as linhas da tabela e os problemas encontrados."""
    rows, problems = [], []

    def compare(what, value, limit, unit=" MB"):
        ok = value <= limit
        shown = f"{value:.2f}{unit}" if unit else f"{value:g}"
        rows.append((what, shown, f"{limit:g}{unit}", "ok" if ok else "**fora**"))
        if not ok:
            problems.append(f"{what}: {shown}, limite {limit:g}{unit}")

    samples = [sample for phase in PHASES for sample in memory[phase]]
    for key, limit in MAX_MB.items():
        compare(f"{NAMES[key]}, máximo", max(sample[key] for sample in samples), limit)
    # Pega o que se esgota antes de crescer: o Android limita os sons abertos por app.
    compare("Threads, máximo", max(sample["threads"] for sample in samples), MAX_THREADS, "")
    for phase, where in PHASES.items():
        for key, limit in MAX_GROWTH_MB.items():
            compare(f"{NAMES[key]}, crescimento {where}", growth(memory[phase], key), limit)
        compare(f"Threads, crescimento {where}", growth(memory[phase], "threads"), MAX_THREAD_GROWTH, "")
    compare("Telas abertas ao mesmo tempo", max(sample["telas"] for sample in samples), MAX_SCREENS, "")
    return rows, problems


def check_cpu(cpu):
    rows, warnings = [], []
    if "anterior" not in cpu:
        return rows, warnings
    for mode, name in {"tela": "com a tela ligada", "fundo": "em segundo plano"}.items():
        # A menor de cada versão é a rodada em que a máquina menos atrapalhou.
        old, new = (min(cpu[version][mode]) for version in ("anterior", "novo"))
        ratio = new / old
        worse = ratio > CPU_WARNING
        rows.append((f"CPU por posição, {name}", f"{new:.1f} ms", f"{old:.1f} ms",
                     f"{100 * (ratio - 1):+.0f}%{' **atenção**' if worse else ''}"))
        if worse:
            warnings.append(f"A CPU {name} subiu {100 * (ratio - 1):.0f}%: de {old:.1f} para {new:.1f} ms por posição")
    return rows, warnings


def table(header, rows):
    return "\n".join("| " + " | ".join(row) + " |" for row in [header, ["---"] * len(header), *rows]) + "\n"


def main(path):
    result = json.loads(pathlib.Path(path).read_text(encoding="utf-8"))
    memory, problems = check_memory(result["memoria"])
    cpu, warnings = check_cpu(result["cpu"])
    report = "### Memória\n\n" + table(["Medida", "Valor", "Limite", ""], memory)
    if cpu:
        report += "\n### CPU, só aviso\n\n" + table(["Medida", "Esta versão", "Anterior", ""], cpu)
    print(report)
    if summary := os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(summary, "a", encoding="utf-8") as file:
            file.write(report)
    for text in warnings:
        print(f"::warning title=CPU::{text}")
    for text in problems:
        print(f"::error title=Memória::{text}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
