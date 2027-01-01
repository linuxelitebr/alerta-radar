#!/usr/bin/env python3
"""Gera o mapa do Brasil com as vias principais e um arquivo de ruas por estado, que o app baixa.

Uso: gerar.py brasil.osm.pbf --data 2026-12-28 --saida pasta [--estados SP RJ]
Precisa do osmium-tool e do pacote Python shapely 2. Como atualizar: docs/MAPA.md.
"""
import argparse
import collections
import concurrent.futures
import hashlib
import json
import math
import pathlib
import re
import subprocess
import sys

from shapely import box
from shapely.geometry import LineString, shape
from shapely.ops import linemerge, unary_union

import costa
import formato

MAIN = ["motorway", "trunk", "primary", "secondary", "tertiary"]
STREETS = ["unclassified", "residential", "living_street", "road"]
KIND = {name: kind for kind, name in enumerate(MAIN)} | {name: 5 for name in STREETS}
WATER, SEA, BORDER = 8, 9, 10
CAPITAL, CITY, TOWN, VILLAGE, FUEL = range(5)

# Visão do país, da região, das vias principais de perto e das ruas. Os postos ficam à parte: só são lidos se ligados.
COUNTRY, REGION, NEAR, STREET, STATIONS = range(5)
CELL = {COUNTRY: 2.0, REGION: 0.5, NEAR: 0.2, STREET: 0.1, STATIONS: 0.5}
# Quanto o traço pode se afastar do real, em graus: 1e-5 é cerca de 1 m.
TOLERANCE = {COUNTRY: 0.008, REGION: 0.0008, NEAR: 0.00005, STREET: 0.00004}
# A margem dos rios não precisa da precisão das ruas, e pesaria um terço do arquivo.
WATER_TOLERANCE = TOLERANCE | {NEAR: 0.0002}
MAX_KIND = {COUNTRY: 2, REGION: 3, NEAR: 4}
MIN_WATER = {COUNTRY: 0.02, REGION: 0.0005, NEAR: 0.00002}
MIN_LENGTH = {COUNTRY: 0.05, REGION: 0.004, NEAR: 0, STREET: 0}
MAX_PLACE = {COUNTRY: CITY, REGION: TOWN, NEAR: VILLAGE}
# O mesmo posto pode estar no mapa como ponto e como área. Cerca de 40 m.
SAME_STATION = 0.0004
# Só para a linha da costa: do Uruguai ao Amapá.
SEA_BOUNDS = (-54.5, -34.5, -32.0, 5.5)

SHORT = [(re.compile(rf"^{word}\b"), short) for word, short in {
    "Avenida": "Av.", "Rua": "R.", "Rodovia": "Rod.", "Travessa": "Tv.", "Estrada": "Estr.", "Alameda": "Al.",
    "Praça": "Pça.", "Viaduto": "Vd.",
}.items()]


def osmium(*args):
    subprocess.run(["osmium", *map(str, args)], check=True)


def features(path, geometries):
    command = ["osmium", "export", str(path), "-f", "geojsonseq", "-x", "print_record_separator=false",
               f"--geometry-types={geometries}"]
    # Relações quebradas na borda do recorte são normais e enchem o log.
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True) as process:
        for line in process.stdout:
            feature = json.loads(line)
            yield feature["properties"], feature["geometry"]
    if process.returncode:
        raise SystemExit(f"osmium export falhou: {path}")


def road_kind(tags):
    return KIND.get(tags.get("highway", "").removesuffix("_link"))


def short_name(name):
    for pattern, short in SHORT:
        name = pattern.sub(short, name)
    return name.replace("|", "/")[:60]


def road_ref(tags):
    return re.split("[;,]", tags.get("ref", ""))[0].replace("|", "").strip()[:12]


class Cells:
    """Junta o que cai em cada célula. Traços longos são cortados na borda, para sumirem só fora da tela."""

    def __init__(self):
        self.lines = collections.defaultdict(lambda: collections.defaultdict(list))
        self.areas = collections.defaultdict(lambda: collections.defaultdict(list))
        self.places = collections.defaultdict(list)

    @staticmethod
    def span(level, geometry):
        side = CELL[level]
        west, south, east, north = (math.floor(round(value / side, 9)) for value in geometry.bounds)
        return west, south, east, north

    def pieces(self, level, geometry, margin=0.0):
        """Corta ao meio até sobrar uma célula: recortar cada uma do mar inteiro levaria horas."""
        side = CELL[level]
        pending = [(geometry, self.span(level, geometry))]
        while pending:
            part, (west, south, east, north) = pending.pop()
            if part.is_empty:
                continue
            if (west, south) == (east, north):
                yield (level, west, south), part
                continue
            if east - west >= north - south:
                middle = (west + east) // 2
                halves = (west, south, middle, north), (middle + 1, south, east, north)
            else:
                middle = (south + north) // 2
                halves = (west, south, east, middle), (west, middle + 1, east, north)
            for half in halves:
                window = box(half[0] * side - margin, half[1] * side - margin,
                             (half[2] + 1) * side + margin, (half[3] + 1) * side + margin)
                pending.append((part.intersection(window), half))

    def add_line(self, level, kind, name, line):
        for key, piece in self.pieces(level, line):
            for part in getattr(piece, "geoms", [piece]):
                if part.geom_type == "LineString":
                    self.lines[key][kind, name].append(part)

    def add_area(self, level, kind, area):
        # A sobra evita um fio visível entre células vizinhas.
        for key, piece in self.pieces(level, area, CELL[level] / 400):
            self.areas[key][kind].append(piece)

    def add_place(self, level, kind, name, weight, lon, lat):
        key = level, math.floor(lon / CELL[level]), math.floor(lat / CELL[level])
        self.places[key].append((kind, -weight, name, lon, lat))

    def encode(self):
        result = {}
        for key in {*self.lines, *self.areas, *self.places}:
            level, column, row = key
            shapes = []
            for kind, areas in self.areas[key].items():
                shapes += [(kind, "", ring) for ring in rings(areas, WATER_TOLERANCE[level] if kind == WATER else TOLERANCE[level])]
            # As vias mais importantes por último: ficam por cima.
            for (kind, name), lines in sorted(self.lines[key].items(), reverse=True):
                merged = linemerge(lines) if len(lines) > 1 else lines[0]
                for line in getattr(merged, "geoms", [merged]):
                    if line.length >= MIN_LENGTH[level] or touches_edge(line, key):
                        shapes.append((kind, name, line.simplify(TOLERANCE[level], preserve_topology=False).coords))
            places = [(kind, name, lon, lat) for kind, _, name, lon, lat in sorted(self.places[key])]
            if shapes or places:
                origin = formato.units(column * CELL[level]), formato.units(row * CELL[level])
                result[key] = formato.encode_cell(origin, shapes, places)
        return result


def touches_edge(line, key):
    """Um pedaço curto na borda continua na célula vizinha: sem ele, a via teria um buraco."""
    level, column, row = key
    side = CELL[level]
    return any(
        min(abs(x - column * side), abs(x - (column + 1) * side), abs(y - row * side), abs(y - (row + 1) * side)) < 1e-9
        for x, y in (line.coords[0], line.coords[-1])
    )


def rings(areas, tolerance):
    """A união evita que dois desenhos sobrepostos se anulem: o app preenche pela regra par-ímpar."""
    merged = unary_union([area if area.is_valid else area.buffer(0) for area in areas]).simplify(tolerance)
    for polygon in getattr(merged, "geoms", [merged]):
        if polygon.geom_type == "Polygon":
            yield from (ring.coords for ring in (polygon.exterior, *polygon.interiors))


def add_road(cells, tags, line):
    kind = road_kind(tags)
    link = tags["highway"].endswith("_link")
    name, ref = short_name(tags.get("name", "")), road_ref(tags)
    for level, limit in MAX_KIND.items():
        if kind <= limit and not (link and level < NEAR):
            # "sigla|nome": de longe só cabe a sigla.
            cells.add_line(level, kind, (f"{ref}|" if ref else "") + (name if level == NEAR else ""), line)


def add_place(cells, tags, lon, lat):
    kind = {"city": CITY, "town": TOWN, "village": VILLAGE, "suburb": VILLAGE}.get(tags.get("place"))
    if kind is None or "name" not in tags:
        return
    if tags.get("capital") in ("yes", "4") or tags.get("admin_level") == "4":
        kind = CAPITAL
    population = re.sub(r"\D", "", tags.get("population", "")) or "0"
    for level, limit in MAX_PLACE.items():
        if kind <= limit:
            cells.add_place(level, kind, tags["name"][:40], int(population), lon, lat)


def fuel_station(tags):
    """Nome a mostrar, ou None se não é um posto aberto ao público. A marca diz mais ao motorista que a razão social."""
    if tags.get("amenity") != "fuel" or tags.get("access") in ("private", "no"):
        return None
    name = tags.get("brand") or tags.get("name") or tags.get("operator") or ""
    return re.sub(r"^Posto (de )?(combustíve(l|is)|gasolina)$", "", name.strip(), flags=re.IGNORECASE)[:40]


def add_stations(cells, stations):
    """stations: (nome, lon, lat). De dois no mesmo lugar, fica o que tem nome."""
    kept = collections.defaultdict(list)
    for name, lon, lat in sorted(stations, key=lambda station: (not station[0], station)):
        column, row = math.floor(lon / SAME_STATION), math.floor(lat / SAME_STATION)
        near = (other for dx in (-1, 0, 1) for dy in (-1, 0, 1) for other in kept[column + dx, row + dy])
        if any(math.hypot(lon - x, lat - y) < SAME_STATION for x, y in near):
            continue
        kept[column, row].append((lon, lat))
        cells.add_place(STATIONS, FUEL, name, 0, lon, lat)


def country(source, borders, output, date):
    cells, coast, stations = Cells(), [], []
    for tags, geometry in features(source, "linestring,polygon,point"):
        station = fuel_station(tags)
        if station is not None:
            if geometry["type"] != "LineString":
                center = shape(geometry).centroid
                stations.append((station, center.x, center.y))
        elif geometry["type"] == "Point":
            add_place(cells, tags, *geometry["coordinates"])
        elif tags.get("natural") == "coastline":
            # As ilhas, que são linhas fechadas, vêm também como área.
            if geometry["type"] == "LineString":
                coast.append(shape(geometry))
        elif road_kind(tags) is not None and geometry["type"] == "LineString":
            add_road(cells, tags, LineString(geometry["coordinates"]))
        elif tags.get("natural") == "water" and geometry["type"] != "LineString":
            area = shape(geometry)
            for level, minimum in MIN_WATER.items():
                if area.area >= minimum:
                    cells.add_area(level, WATER, area.simplify(WATER_TOLERANCE[level]))
    add_stations(cells, stations)
    print(f"{len(coast)} trechos de costa, {len(stations)} postos", flush=True)
    sea = costa.sea(coast, SEA_BOUNDS)
    for level in MAX_KIND:
        for area in sea:
            cells.add_area(level, SEA, area.simplify(TOLERANCE[level]))
    land = unary_union([state.boundary for state in borders]).difference(unary_union(sea))
    for line in getattr(linemerge(land), "geoms", [land]):
        for level in (COUNTRY, REGION):
            cells.add_line(level, BORDER, "", line)
    write(output / "br.mapa", "BR", "Brasil", date, [*MAX_KIND, STATIONS], cells)


def state(source, code, name, output, date):
    cells = Cells()
    for tags, geometry in features(source, "linestring"):
        if tags.get("highway") in STREETS:
            cells.add_line(STREET, 5, short_name(tags.get("name", "")), LineString(geometry["coordinates"]))
    write(output / f"{code.lower()}.mapa", code, name, date, [STREET], cells)


def write(path, code, name, date, levels, cells):
    encoded = cells.encode()
    formato.write(path, code, name, date, {level: formato.units(CELL[level]) for level in levels}, encoded)
    sizes = collections.Counter()
    for (level, _, _), data in encoded.items():
        sizes[level] += len(data)
    print(f"{path.name}: {path.stat().st_size / 1e6:.1f} MB, {len(encoded)} células,",
          {level: round(size / 1e6, 2) for level, size in sorted(sizes.items())}, flush=True)


def catalog(output):
    """Troca o nome dos arquivos por um com a data, para uma edição nova não misturar com a anterior, e faz a lista."""
    lines = []
    for path in sorted(output.glob("??.mapa")):
        code, name, date = formato.read_header(path)
        target = path.rename(output / f"{path.stem}-{date}.mapa")
        digest = hashlib.sha256(target.read_bytes()).hexdigest()
        lines.append(f"{code};{name};{date};{target.stat().st_size};{digest};{target.name}\n")
    (output / "mapas.csv").write_text("".join(lines), encoding="utf-8")


def prepare(source, work):
    """Separa as vias principais e recorta os estados. Renumerar antes poupa vários GB de memória no recorte."""
    osmium("tags-filter", source, "r/ISO3166-2=BR-*", "-o", work / "limites.osm.pbf", "-O")
    highways = [f"{kind},{kind}_link" for kind in MAIN]
    osmium("tags-filter", source, "w/highway=" + ",".join(highways + STREETS), "wr/natural=water,coastline",
           "n/place=city,town,village,suburb", "nwr/amenity=fuel", "-o", work / "filtro.osm.pbf", "-O")
    osmium("renumber", work / "filtro.osm.pbf", "-o", work / "tudo.osm.pbf", "-O")
    states = {}
    for tags, geometry in features(work / "limites.osm.pbf", "polygon"):
        code = tags.get("ISO3166-2", "")[3:]
        if tags.get("admin_level") == "4" and len(code) == 2:
            states[code] = tags["name"], geometry
    if len(states) != 27:
        raise SystemExit(f"Esperava 27 estados, vieram {len(states)}: {sorted(states)}")
    brazil = unary_union([shape(geometry).simplify(0.002).buffer(0.01) for _, geometry in states.values()])
    extracts = {"BR": brazil.__geo_interface__} | {code: geometry for code, (_, geometry) in states.items()}
    config = []
    for code, geometry in extracts.items():
        (work / f"{code}.geojson").write_text(json.dumps({"type": "Feature", "properties": {}, "geometry": geometry}))
        config.append({"output": f"{code}.osm.pbf", "polygon": {"file_name": f"{code}.geojson", "file_type": "geojson"}})
    (work / "recortes.json").write_text(json.dumps({"extracts": config}))
    osmium("extract", "-c", work / "recortes.json", "-s", "complete_ways", "-d", work, work / "tudo.osm.pbf", "-O")
    osmium("tags-filter", work / "BR.osm.pbf", "w/highway=" + ",".join(highways), "wr/natural=water",
           "n/place=city,town,village,suburb", "nwr/amenity=fuel", "-o", work / "principais.osm.pbf", "-O")
    # A costa vem do arquivo inteiro: cortada no limite do Brasil, ela não fecharia o mar.
    osmium("tags-filter", work / "tudo.osm.pbf", "w/natural=coastline", "-o", work / "costa.osm.pbf", "-O")
    osmium("merge", work / "principais.osm.pbf", work / "costa.osm.pbf", "-o", work / "pais.osm.pbf", "-O")
    (work / "nomes.json").write_text(json.dumps({code: name for code, (name, _) in states.items()}))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origem", type=pathlib.Path)
    parser.add_argument("--data", required=True, help="dia dos dados, AAAA-MM-DD")
    parser.add_argument("--saida", type=pathlib.Path, required=True)
    parser.add_argument("--estados", nargs="*", help="só estes; o padrão é todos")
    parser.add_argument("--processos", type=int, default=3)
    parser.add_argument("--pular-recorte", action="store_true", help="reaproveita os recortes da vez anterior")
    args = parser.parse_args()
    work = args.saida / "trabalho"
    work.mkdir(parents=True, exist_ok=True)
    if not args.pular_recorte:
        prepare(args.origem, work)
    names = json.loads((work / "nomes.json").read_text())
    borders = [shape(json.loads((work / f"{code}.geojson").read_text())["geometry"]) for code in names]
    chosen = names if args.estados is None else args.estados
    with concurrent.futures.ProcessPoolExecutor(args.processos) as pool:
        jobs = [pool.submit(country, work / "pais.osm.pbf", borders, args.saida, args.data)]
        # Os maiores primeiro, para não sobrar um sozinho no fim.
        for code in sorted(chosen, key=lambda code: -(work / f"{code}.osm.pbf").stat().st_size):
            jobs.append(pool.submit(state, work / f"{code}.osm.pbf", code, names[code], args.saida, args.data))
        for job in concurrent.futures.as_completed(jobs):
            job.result()
    catalog(args.saida)


if __name__ == "__main__":
    sys.exit(main())
