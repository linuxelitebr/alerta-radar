#!/usr/bin/env python3
"""As vias perto de cada ponto, para conferir coordenadas.

Usa o traçado do OpenStreetMap que o Pardal publica por estado. Nada disso vai para o repositório.
"""
import collections
import io
import math
import pathlib
import re
import urllib.request
import zipfile

URL = "https://github.com/Murkiriel/pardal/releases/latest/download/pardal-{}.zip"
STATES = "AC AL AM AP BA CE DF ES GO MA MG MS MT PA PB PE PI PR RJ RN RO RR RS SC SE SP TO".split()
CELL = 0.002  # cerca de 200 m
METERS = 111_195
COLUMNS = "limit_kmh,source,estimated,limit_low_kmh,direction_deg,highway,oneway,wkt"
PLACE = re.compile(r"(-?\d+\.\d+) (-?\d+\.\d+)")
# Em metros e graus. oneway é "1" na via de mão única, desenhada no sentido do trânsito, "0" na de mão dupla e vazio sem informação.
Road = collections.namedtuple("Road", "distance heading oneway")


class Unavailable(Exception):
    """As vias não vieram, ou vieram em outro formato."""


def download(folder):
    for state in STATES:
        request = urllib.request.Request(URL.format(state), headers={"User-Agent": "alerta-radar"})
        with urllib.request.urlopen(request, timeout=300) as response:
            (folder / f"{state}.zip").write_bytes(response.read())


def lines(folder):
    for state in STATES:
        try:
            with zipfile.ZipFile(folder / f"{state}.zip") as archive, archive.open(f"{state}/limites_trechos.csv") as file:
                text = io.TextIOWrapper(file, encoding="utf-8-sig")
                if next(text, "").strip() != COLUMNS:
                    raise Unavailable(f"as vias de {state} mudaram de formato")
                yield from text
        except (OSError, KeyError, zipfile.BadZipFile) as error:
            raise Unavailable(f"as vias de {state} não abriram ({error!r})") from error


def cell(latitude, longitude):
    return math.floor(latitude / CELL), math.floor(longitude / CELL)


def cells_along(start, end):
    """As células por onde o segmento passa."""
    steps = int(max(abs(start[0] - end[0]), abs(start[1] - end[1])) / CELL) + 1
    return {
        cell(start[0] + (end[0] - start[0]) * step / steps, start[1] + (end[1] - start[1]) * step / steps)
        for step in range(steps + 1)
    }


def measure(place, start, end):
    """Distância do ponto ao segmento e rumo do segmento."""
    east = METERS * math.cos(math.radians(place[0]))
    x, y = (start[1] - place[1]) * east, (start[0] - place[0]) * METERS
    dx, dy = (end[1] - start[1]) * east, (end[0] - start[0]) * METERS
    along = max(0, min(1, -(x * dx + y * dy) / (dx * dx + dy * dy)))
    return math.hypot(x + along * dx, y + along * dy), math.degrees(math.atan2(dx, dy)) % 360


def near(places, folder, reach):
    """Para cada lugar (latitude, longitude), as vias a até [reach] metros, da mais próxima à mais distante."""
    around = collections.defaultdict(list)
    for index, place in enumerate(places):
        row, column = cell(*place)
        for y in (-1, 0, 1):
            for x in (-1, 0, 1):
                around[row + y, column + x].append(index)
    found = [set() for _ in places]
    for line in lines(pathlib.Path(folder)):
        head, _, wkt = line.partition("LINESTRING")
        points = [(float(latitude), float(longitude)) for longitude, latitude in PLACE.findall(wkt)]
        oneway = head.split(",")[6]
        for start, end in zip(points, points[1:]):
            if start == end:
                continue
            for index in {index for key in cells_along(start, end) for index in around.get(key, ())}:
                distance, heading = measure(places[index], start, end)
                if distance <= reach:
                    found[index].add(Road(distance, heading, oneway))
    return [sorted(roads) for roads in found]
