#!/usr/bin/env python3
"""Compara duas bases do OpenStreetMap (CSV) e diz se a nova pode ser publicada sem revisão.

O mapa é aberto: alguém pode apagar ou importar pontos por engano. Os limites abaixo saíram das mudanças
reais de março a dezembro de 2026; veja docs/PUBLICACAO.md.
"""
import argparse
import collections
import json
import math
import pathlib

CAMERA, BUMP, TOLL = "Radar Fixo", "Lombada", "Pedagio"
PLURALS = {CAMERA: "Radares", BUMP: "Lombadas", TOLL: "Pedágios"}
SAME_POINT_METERS = 100
CELL_DEGREES = 1

# Frações do total anterior de cada tipo, por comparação. Ao lado, o maior valor em um mês.
MAX_REMOVED = {CAMERA: 0.02, BUMP: 0.01, TOLL: 0.05}  # 1,6%, 0,1% e 2,2%
MAX_ADDED = {CAMERA: 0.10, BUMP: 0.06, TOLL: 0.10}  # 7,8%, 2,2% e 4,6%
MAX_MOVED = {CAMERA: 0.04, BUMP: 0.02, TOLL: 0.15}  # 1,4%, 0,5% e 6,6%
MAX_NEW_LIMITS = 0.02  # 0,5%
# Por quadrado de 1 grau (cerca de 110 km). O mínimo evita alarme onde há poucos pontos.
MAX_REMOVED_IN_CELL = 0.20
MIN_REMOVED_IN_CELL = {CAMERA: 10, BUMP: 60, TOLL: 10}
MAX_ADDED_IN_CELL = {CAMERA: 150, BUMP: 2_000, TOLL: 40}
# Trechos com muitos radares em sequência: (sul, norte, oeste, leste) e quantos radares podem sair.
CHECKPOINTS = {
    "Serra das Araras": ((-22.78, -22.62, -43.95, -43.75), 2),
    "Belo Horizonte": ((-20.06, -19.77, -44.07, -43.85), 8),
}
# O mesmo retângulo do OpenDatabaseTest.
BRAZIL = (-34.0, 5.5, -74.0, -28.0)
# Menos que isso não justifica uma versão. O mês mais parado teve 94.
MIN_CAMERA_CHANGES = 50

Point = collections.namedtuple("Point", "latitude longitude kind limit")
Changes = collections.namedtuple("Changes", "before after added removed moved limits")


def read(path):
    points = []
    for line in pathlib.Path(path).read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            longitude, latitude, text = line.split(",", 2)
            kind, _, limit = text.partition("@")
            points.append(Point(float(latitude), float(longitude), kind, int(limit or 0)))
    return points


def meters(a, b):
    north = (a.latitude - b.latitude) * 111_195
    east = (a.longitude - b.longitude) * 111_195 * math.cos(math.radians(a.latitude))
    return math.hypot(north, east)


def inside(point, box):
    south, north, west, east = box
    return south <= point.latitude <= north and west <= point.longitude <= east


def cell(point):
    return math.floor(point.latitude / CELL_DEGREES), math.floor(point.longitude / CELL_DEGREES)


def match_moved(removed, added):
    """Forma pares entre pontos que sumiram e surgiram perto, do mais próximo ao mais distante."""
    def bucket(point):
        return round(point.latitude * 500), round(point.longitude * 500)

    nearby = collections.defaultdict(list)
    for index, point in enumerate(added):
        nearby[bucket(point)].append(index)
    pairs = []
    for old, point in enumerate(removed):
        row, column = bucket(point)
        for y in (row - 1, row, row + 1):
            for x in (column - 1, column, column + 1):
                for new in nearby.get((y, x), ()):
                    distance = meters(point, added[new])
                    if distance <= SAME_POINT_METERS:
                        pairs.append((distance, old, new))
    moved, used_old, used_new = [], set(), set()
    for _, old, new in sorted(pairs):
        if old not in used_old and new not in used_new:
            used_old.add(old)
            used_new.add(new)
            moved.append((removed[old], added[new]))
    return (
        moved,
        [point for index, point in enumerate(removed) if index not in used_old],
        [point for index, point in enumerate(added) if index not in used_new],
    )


def changes(before, after):
    """As mudanças de cada tipo. Um ponto que andou pouco conta como deslocado, não como saída e entrada."""
    result = {}
    for kind in PLURALS:
        old = {point[:2]: point for point in before if point.kind == kind}
        new = {point[:2]: point for point in after if point.kind == kind}
        moved, removed, added = match_moved(
            [old[key] for key in sorted(old.keys() - new.keys())], [new[key] for key in sorted(new.keys() - old.keys())]
        )
        kept = [(old[key], new[key]) for key in old.keys() & new.keys()] + moved
        limits = [pair for pair in kept if pair[0].limit != pair[1].limit]
        result[kind] = Changes(len(old), len(new), added, removed, moved, limits)
    return result


def problems(before, after, by_kind):
    found = []
    outside = sum(not inside(point, BRAZIL) for point in after)
    if outside:
        found.append(f"{outside} pontos fora do Brasil.")
    unknown = sum(point.kind not in PLURALS for point in after)
    if unknown:
        found.append(f"{unknown} pontos de tipo desconhecido.")
    for kind, change in by_kind.items():
        name, total = PLURALS[kind], max(change.before, 1)
        for label, amount, limit in (
            ("saíram", len(change.removed), MAX_REMOVED[kind]),
            ("entraram", len(change.added), MAX_ADDED[kind]),
            ("mudaram de lugar", len(change.moved), MAX_MOVED[kind]),
            ("mudaram de limite", len(change.limits), MAX_NEW_LIMITS),
        ):
            if amount > limit * total:
                found.append(f"{name}: {amount} {label} ({percent(amount / total)}; o máximo é {percent(limit)}).")
        found += region_problems(before, kind, change)
    for name, (box, limit) in CHECKPOINTS.items():
        lost = sum(inside(point, box) for point in by_kind[CAMERA].removed)
        if lost > limit:
            found.append(f"{name}: saíram {lost} radares (o máximo é {limit}).")
    return found


def region_problems(before, kind, change):
    totals = collections.Counter(cell(point) for point in before if point.kind == kind)
    removed = collections.Counter(map(cell, change.removed))
    added = collections.Counter(map(cell, change.added))
    for region, amount in sorted(removed.items()):
        if amount >= MIN_REMOVED_IN_CELL[kind] and amount > MAX_REMOVED_IN_CELL * totals[region]:
            yield f"{PLURALS[kind]}: saíram {amount} de {totals[region]} {where(region)}."
    for region, amount in sorted(added.items()):
        if amount > MAX_ADDED_IN_CELL[kind]:
            yield f"{PLURALS[kind]}: entraram {amount} {where(region)}, onde havia {totals[region]}."


def where(region):
    latitude, longitude = ((value + 0.5) * CELL_DEGREES for value in region)
    return f"[nesta região](https://www.openstreetmap.org/#map=9/{latitude}/{longitude})"


def percent(value):
    return f"{value:.1%}".replace(".", ",")


def number(value):
    return f"{value:,}".replace(",", ".")


def is_small(by_kind):
    change = by_kind[CAMERA]
    return len(change.added) + len(change.removed) + len(change.moved) + len(change.limits) < MIN_CAMERA_CHANGES


def table(by_kind):
    lines = ["| | Antes | Agora | Entraram | Saíram | Mudaram de lugar | Mudaram de limite |", "|---|--:|--:|--:|--:|--:|--:|"]
    for kind, change in by_kind.items():
        amounts = [change.before, change.after, *(len(items) for items in change[2:])]
        lines.append(f"| {PLURALS[kind]} | " + " | ".join(map(number, amounts)) + " |")
    return "\n".join(lines)


def notes(by_kind):
    """O texto do CHANGELOG, que também vira a nota da versão."""
    parts = []
    for kind, change in by_kind.items():
        text = f"{PLURALS[kind].lower()}: {number(len(change.added))} a mais e {number(len(change.removed))} a menos"
        if kind == CAMERA:
            text += f", {number(len(change.limits))} com limite corrigido"
        parts.append(text)
    return (
        "- Pontos do OpenStreetMap atualizados (© colaboradores do OpenStreetMap, ODbL 1.0). "
        + "; ".join(parts).capitalize()
        + "."
    )


def compare(before, after):
    by_kind = changes(before, after)
    found = problems(before, after, by_kind)
    if set(before) == set(after):
        status = "igual"
    else:
        status = "estranha" if found else "pequena" if is_small(by_kind) else "normal"
    report = table(by_kind)
    if found:
        report = "**Fora do normal:**\n\n" + "\n".join(f"- {item}" for item in found) + "\n\n" + report
    return {"situacao": status, "notas": notes(by_kind), "relatorio": report}


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("anterior")
    parser.add_argument("nova")
    parser.add_argument("--json", help="grava o resultado neste arquivo")
    args = parser.parse_args()
    result = compare(read(args.anterior), read(args.nova))
    print(f"Mudança {result['situacao']}\n\n{result['relatorio']}")
    if args.json:
        pathlib.Path(args.json).write_text(json.dumps(result, ensure_ascii=False), encoding="utf-8")


if __name__ == "__main__":
    main()
