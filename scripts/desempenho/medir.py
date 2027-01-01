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

ROOT = pathlib.Path(__file__).resolve().parents[2]
DATABASE = ROOT / "dados" / "openstreetmap.csv"
# Fictícios e pequenos: aqui importa se algo fica preso na memória, e não o tamanho do mapa.
MAPS = ROOT / "core/src/test/resources/br.mapa", ROOT / "core/src/test/resources/sp.mapa"
# Posições por segundo real. Cada posição vale 1 s de trajeto, então a CPU por posição não muda com a pressa.
RATE = 10
CPU_ROUNDS, CPU_POSITIONS = 2, 150
DRIVE_SAMPLES, DRIVE_POSITIONS, DRIVE_RATE = 6, 400, 20
CYCLE_SAMPLES, CYCLES_PER_SAMPLE = 4, 2
MAP_SAMPLES, MAPS_PER_SAMPLE = 4, 2
# As primeiras idas ao mapa enchem caches do Android, em degraus, até um patamar: não é vazamento.
MAP_WARM_UP = 6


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


def measure_map(phone):
    """Lê a memória já fora do mapa. Com ele na tela, só informa: o tamanho depende do lugar e dos mapas baixados."""
    samples, opened = [], []
    phone.turn_off()
    phone.close()
    phone.open()
    for _ in range(MAP_WARM_UP):
        phone.browse_map()
    for _ in range(MAP_SAMPLES):
        for _ in range(MAPS_PER_SAMPLE - 1):
            phone.browse_map()
        phone.browse_map(lambda: opened.append(phone.memory()))
        samples.append(phone.memory())
        print("mapa", samples[-1], "aberto", opened[-1], flush=True)
    return samples


def measure_memory(phone, apk, maps):
    open_app(phone, apk)
    drive, cycles = [], []
    phone.drive(DRIVE_POSITIONS, DRIVE_RATE)
    for _ in range(DRIVE_SAMPLES):
        phone.drive(DRIVE_POSITIONS, DRIVE_RATE)
        drive.append(phone.memory())
        print("trajeto", drive[-1], flush=True)
    # Daqui em diante há mapa baixado, e os alertas também leem as vias dele.
    phone.turn_off()
    phone.close()
    phone.put_maps(*maps)
    phone.turn_on()
    # Os primeiros ciclos ainda criam threads e caches que depois são reaproveitados.
    cycle(phone, 2 * CYCLES_PER_SAMPLE)
    for _ in range(CYCLE_SAMPLES):
        cycle(phone, CYCLES_PER_SAMPLE)
        cycles.append(phone.memory())
        print("ciclos", cycles[-1], flush=True)
    return {"trajeto": drive, "ciclos": cycles, "mapa": measure_map(phone)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--novo", required=True)
    parser.add_argument("--anterior")
    parser.add_argument("--saida", required=True)
    parser.add_argument("--mapas", nargs="*", type=pathlib.Path, default=MAPS)
    args = parser.parse_args()

    begin = time.monotonic()
    phone = aparelho.Phone(rotas.build(DATABASE))
    result = {"memoria": measure_memory(phone, args.novo, args.mapas)}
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
