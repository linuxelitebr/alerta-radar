"""Trajetos fictícios para a medição: linhas retas que ligam radares vizinhos nas áreas com mais radares da base aberta."""
import collections
import math

METERS_PER_DEGREE = 111_195.0
ROUTES, STOPS = 8, 30
# Paradas mais próximas que isso fariam o carro girar no lugar; mais distantes, rodar sem avisos.
MIN_HOP, MAX_HOP = 300, 5_000


def read_cameras(path):
    with open(path, encoding="utf-8") as lines:
        rows = [line.split(",") for line in lines if not line.startswith("#")]
    return [(float(row[1]), float(row[0])) for row in rows if len(row) > 2 and row[2].startswith("Radar")]


def distance(a, b):
    x = (b[1] - a[1]) * math.cos(math.radians(a[0]))
    return math.hypot(b[0] - a[0], x) * METERS_PER_DEGREE


def route(start, near):
    path, left = [start], [point for point in near if point != start]
    while len(path) < STOPS:
        options = [point for point in left if MIN_HOP <= distance(path[-1], point) <= MAX_HOP]
        if not options:
            break
        path.append(min(options, key=lambda point: distance(path[-1], point)))
        left.remove(path[-1])
    return path


def build(csv):
    """Uma linha por trajeto, no formato do Motorista.java. O resultado só muda se a base mudar."""
    areas = collections.defaultdict(list)
    for lat, lon in read_cameras(csv):
        areas[math.floor(lat * 5), math.floor(lon * 5)].append((lat, lon))
    densest = sorted(areas.items(), key=lambda item: (-len(item[1]), item[0]))
    routes = [path for _, near in densest if len(path := route(min(near), near)) == STOPS][:ROUTES]
    return "\n".join(" ".join(f"{lat:.5f} {lon:.5f}" for lat, lon in path) for path in routes) + "\n"
