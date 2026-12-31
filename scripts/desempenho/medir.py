#!/usr/bin/env python3
"""Mede RAM e CPU do app num emulador com root e grava um JSON, que o conferir.py compara com os limites.

Uso: medir.py --novo app.apk [--anterior app-anterior.apk] --saida medicao.json
O app é desinstalado antes: não use num aparelho com pontos marcados.
"""
import argparse
import json
import pathlib
import time

import aparelho
import rotas

DATABASE = pathlib.Path(__file__).resolve().parents[2] / "dados" / "openstreetmap.csv"
# Posições por segundo real. Cada posição vale 1 s de trajeto, então a CPU por posição não muda com a pressa.
RATE = 10
CPU_ROUNDS, CPU_POSITIONS = 2, 150
DRIVE_SAMPLES, DRIVE_POSITIONS, DRIVE_RATE = 6, 400, 20
CYCLE_SAMPLES, CYCLES_PER_SAMPLE = 4, 2


def open_app(phone, apk):
    phone.install(apk)
    phone.turn_on()
    phone.settle()
    # O começo gasta mais: compilação do código, fontes, primeiro aviso.
    phone.drive(100, RATE)


def measure_cpu(phone, apks):
    """Alterna as versões, para uma lentidão passageira da máquina não pesar só numa delas."""
    results = {name: {"tela": [], "fundo": []} for name in apks}
    for turn in range(CPU_ROUNDS):
        for name in list(apks)[:: -1 if turn % 2 else 1]:
            open_app(phone, apks[name])
            results[name]["tela"].append(phone.drive(CPU_POSITIONS, RATE, turn))
            phone.home()
            results[name]["fundo"].append(phone.drive(CPU_POSITIONS, RATE, turn))
            print(name, {mode: values[-1] for mode, values in results[name].items()}, flush=True)
    return results


def cycle(phone, times):
    """Desliga, fecha, abre e liga de novo."""
    for turn in range(times):
        phone.turn_off()
        phone.close()
        phone.turn_on()
        phone.drive(10, RATE, turn)


def measure_memory(phone, apk):
    open_app(phone, apk)
    drive, cycles = [], []
    phone.drive(DRIVE_POSITIONS, DRIVE_RATE)
    for _ in range(DRIVE_SAMPLES):
        phone.drive(DRIVE_POSITIONS, DRIVE_RATE)
        drive.append(phone.memory())
        print("trajeto", drive[-1], flush=True)
    # Os primeiros ciclos ainda criam threads e caches que depois são reaproveitados.
    cycle(phone, 2 * CYCLES_PER_SAMPLE)
    for _ in range(CYCLE_SAMPLES):
        cycle(phone, CYCLES_PER_SAMPLE)
        cycles.append(phone.memory())
        print("ciclos", cycles[-1], flush=True)
    return {"trajeto": drive, "ciclos": cycles}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--novo", required=True)
    parser.add_argument("--anterior")
    parser.add_argument("--saida", required=True)
    args = parser.parse_args()

    begin = time.monotonic()
    phone = aparelho.Phone(rotas.build(DATABASE))
    result = {"memoria": measure_memory(phone, args.novo)}
    print(f"memória: {time.monotonic() - begin:.0f} s", flush=True)
    versions = {"novo": args.novo}
    if args.anterior:
        versions = {"anterior": args.anterior, **versions}
    result["cpu"] = measure_cpu(phone, versions)
    result["segundos"] = round(time.monotonic() - begin)
    pathlib.Path(args.saida).write_text(json.dumps(result, indent=1), encoding="utf-8")
    print(json.dumps(result), flush=True)


if __name__ == "__main__":
    main()
