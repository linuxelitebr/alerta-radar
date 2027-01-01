#!/usr/bin/env python3
"""Gera dados/oficiais.csv com os radares que órgãos de trânsito publicam, com a fonte em cada linha.

Os dados vêm do projeto Pardal, que já junta essas fontes. Se ele sumir, mudar de formato ou trouxer algo
fora do normal, a última cópia boa continua no repositório e o resto da atualização segue sem ele.
"""
import argparse
import collections
import csv
import datetime
import http.client
import io
import json
import math
import os
import pathlib
import re
import time
import urllib.request

import atualizar_osm

OUTPUT = atualizar_osm.OUTPUT.with_name("oficiais.csv")
PROJECT = "https://github.com/murkiriel/pardal"
RAW = "https://raw.githubusercontent.com/murkiriel/pardal/main/"
Source = collections.namedtuple("Source", "name limits", defaults=[True])
# Para retirar uma fonte, apague a linha dela e rode este script: funciona mesmo sem o Pardal. O critério e as que
# ficaram de fora estão em docs/DADOS.md. limits=False: o limite divergia demais das outras bases e não é usado.
SOURCES = {
    "ANTT": Source("ANTT"),
    "DNIT": Source("DNIT"),
    "DER-SP": Source("DER-SP"),
    "DER-GO": Source("DER-GO (Goinfra)"),
    "DER-PE": Source("DER-PE"),
    "DER-SE": Source("DER-SE"),
    "SEINFRA-BA": Source("Seinfra-BA"),
    "AGETO-TO": Source("Ageto-TO"),
    "DETRAN-MA": Source("Detran-MA"),
    "CET-SP": Source("CET-SP"),
    "BHTRANS": Source("BHTrans"),
    "CURITIBA": Source("Prefeitura de Curitiba"),
    "PMF": Source("Prefeitura de Fortaleza", limits=False),
    "PCR": Source("Prefeitura do Recife"),
    "PMJP": Source("Prefeitura de João Pessoa", limits=False),
    "TRANSALVADOR": Source("Transalvador", limits=False),
    "EPTC": Source("EPTC de Porto Alegre"),
    "JOINVILLE": Source("Prefeitura de Joinville"),
    "SANTO-ANDRE": Source("Prefeitura de Santo André"),
    "MOGI-SP": Source("Prefeitura de Mogi das Cruzes"),
    "JUIZ-DE-FORA": Source("Prefeitura de Juiz de Fora", limits=False),
    "SEMTRAN-PVH": Source("Semtran de Porto Velho"),
}
COLUMNS = {"lat", "lng", "kind", "limit_kmh", "source", "active", "end_lat", "end_lng"}
KINDS = {"FIXED", "SECTION", "RED_LIGHT"}
MIN_POINTS = 4_000
# Uma fonte que perde mais que isso costuma ser erro de leitura. Abaixo de 20 radares, a conta não diz nada.
MAX_SOURCE_DROP, MIN_SOURCE = 0.5, 20
MAX_REMOVED = 0.10
MAX_ADDED = 0.20
STALE_DAYS = 90
# Radares da mesma lista mais próximos que isso são o mesmo poste, com uma linha por sentido ou faixa.
SAME_POLE_METERS = 5
# Mais longe que isso de qualquer via, a coordenada está errada. Se forem muitos, o erro é da consulta.
ROAD_METERS, MAX_OFF_ROAD, ROAD_BATCH = 60, 0.05, 250
ROADS = "motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|track"
# Limites conferidos com o radar mais próximo do OpenStreetMap. Com menos comparações, a conta não diz nada.
SAME_RADAR_METERS, MIN_SAME_LIMIT, MIN_COMPARED = 50, 0.80, 20
DATE = re.compile(r"Dados de (\d{4}-\d{2}-\d{2})")


class Refused(Exception):
    """A base nova não serve. A mensagem vai para o resumo."""


def get(name):
    request = urllib.request.Request(RAW + name, headers={"User-Agent": "alerta-radar"})
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read().decode("utf-8-sig")


def download(attempts=3, pause=30):
    for attempt in range(attempts):
        try:
            return get("brasil/radares.csv"), json.loads(get("catalogo.json"))["built_at"][:10]
        except (OSError, http.client.HTTPException, ValueError, KeyError, TypeError) as error:
            problem = error
        if attempt + 1 < attempts:
            time.sleep(pause)
    raise Refused(f"o Pardal não respondeu ({problem!r})")


def describe(kind, limit, sources):
    name = "Radar Fixo" if kind != "RED_LIGHT" else "Semaforo com Radar" if limit else "Semaforo com Camera"
    return f"{name} - {'+'.join(sources)}" + (f"@{limit}" if limit else "")


def sources_of(line):
    """As fontes de uma linha que continuam em uso."""
    return [name for name in line.partition(" - ")[2].partition("@")[0].split("+") if name in SOURCES]


def count(lines):
    return collections.Counter(source for line in lines for source in sources_of(line))


def collect(text):
    """As linhas do nosso formato."""
    rows = csv.DictReader(io.StringIO(text))
    missing = COLUMNS - set(rows.fieldnames or ())
    if missing:
        raise Refused(f"faltam colunas: {', '.join(sorted(missing))}")
    points = {}
    try:
        for row in rows:
            sources = [name for name in SOURCES if name in row["source"].split("+")]
            if row["active"] != "1" or not sources:
                continue
            if row["kind"] not in KINDS:
                raise Refused(f"tipo desconhecido: {row['kind']}")
            limit = int(row["limit_kmh"] or 0)
            usable = 10 <= limit <= 130 and any(SOURCES[name].limits for name in sources)
            text = describe(row["kind"], limit if usable else 0, sources)
            # Um radar de trecho mede no começo e no fim.
            places = [(row["lng"], row["lat"])] + [(row["end_lng"], row["end_lat"])] * bool(row["end_lat"])
            for longitude, latitude in places:
                longitude, latitude = float(longitude), float(latitude)
                if not (-34 < latitude < 5.5 and -74 < longitude < -28):
                    raise Refused(f"ponto fora do Brasil: {latitude}, {longitude}")
                points.setdefault((f"{longitude:.5f}", f"{latitude:.5f}"), text)
    except (ValueError, TypeError, AttributeError) as error:
        raise Refused(f"linha ilegível: {error}") from error
    return sorted(f"{longitude},{latitude},{text}" for (longitude, latitude), text in points.items())


def parse(line):
    """Latitude, longitude e limite de uma linha."""
    longitude, latitude, text = line.split(",", 2)
    return float(latitude), float(longitude), int(text.partition("@")[2] or 0)


def meters(a, b):
    return math.hypot(a[0] - b[0], (a[1] - b[1]) * math.cos(math.radians(a[0]))) * 111_195


class Nearby:
    """Os itens guardados perto de um lugar, sem percorrer a lista inteira."""
    def __init__(self):
        self.cells = collections.defaultdict(list)

    def add(self, place, item):
        self.cells[round(place[0] * 1000), round(place[1] * 1000)].append((place, item))

    def nearest(self, place, reach):
        row, column = round(place[0] * 1000), round(place[1] * 1000)
        around = [pair for y in (-1, 0, 1) for x in (-1, 0, 1) for pair in self.cells.get((row + y, column + x), ())]
        close = [(meters(place, other), item) for other, item in around if meters(place, other) <= reach]
        return min(close, key=lambda pair: pair[0])[1] if close else None


def join_repeated(lines):
    """Um ponto por poste, com todas as fontes e o menor limite."""
    kept, nearby = [], Nearby()
    for line in lines:
        place, kind = parse(line), line.split(",", 2)[2].partition(" - ")[0]
        other = nearby.nearest(place, SAME_POLE_METERS)
        if other is None or kind not in kept[other]:
            nearby.add(place, len(kept))
            kept.append(line)
            continue
        sources = [name for name in SOURCES if name in sources_of(kept[other]) + sources_of(line)]
        limit = min(filter(None, (place[2], parse(kept[other])[2])), default=0)
        start = kept[other].partition(" - ")[0]
        kept[other] = f"{start} - {'+'.join(sources)}" + (f"@{limit}" if limit else "")
    return kept


def count_roads(lines):
    """Quantas vias há perto de cada ponto, segundo o OpenStreetMap."""
    found = []
    for start in range(0, len(lines), ROAD_BATCH):
        batch = lines[start:start + ROAD_BATCH]
        around = (f"around:{ROAD_METERS},{latitude},{longitude}" for latitude, longitude, _ in map(parse, batch))
        queries = (f'way({place})["highway"~"^({ROADS})(_link)?$"];out count;' for place in around)
        counts = atualizar_osm.from_overpass("[out:json][timeout:300];" + "".join(queries))
        if len(counts) != len(batch):
            raise Refused("a conferência com as vias veio incompleta")
        found += [int(answer["tags"]["ways"]) for answer in counts]
    return found


def on_road(lines, roads):
    try:
        found = roads(lines)
    except SystemExit as error:
        raise Refused("não deu para conferir se os pontos estão em alguma via") from error
    kept = [line for line, total in zip(lines, found) if total]
    if len(kept) < len(lines) * (1 - MAX_OFF_ROAD):
        raise Refused(f"{len(lines) - len(kept)} pontos estão fora de qualquer via")
    return kept


def check_limits(lines, map_lines):
    """Recusa a fonte cujos limites não batem com os do OpenStreetMap."""
    nearby = Nearby()
    for line in map_lines:
        if ",Radar Fixo@" in line:
            nearby.add(parse(line), parse(line)[2])
    compared, same = collections.Counter(), collections.Counter()
    for line in lines:
        place = parse(line)
        limit = place[2] and nearby.nearest(place, SAME_RADAR_METERS)
        if limit:
            compared.update(sources_of(line))
            same.update(sources_of(line) if limit == place[2] else ())
    for source, total in compared.items():
        if total >= MIN_COMPARED and same[source] < total * MIN_SAME_LIMIT:
            raise Refused(f"{SOURCES[source].name}: só {same[source]} de {total} limites batem com o OpenStreetMap")


def read(path):
    """Linhas e data da cópia guardada."""
    if not path.exists():
        return [], None
    lines = path.read_text(encoding="utf-8").splitlines()
    return [line for line in lines if not line.startswith("#")], DATE.search(lines[0]).group(1)


def check(lines, before):
    """Recusa o que parece erro da fonte. Devolve quantos pontos entraram e saíram."""
    now = count(lines)
    for source, total in count(before).items():
        if total >= MIN_SOURCE and now[source] < total * (1 - MAX_SOURCE_DROP):
            raise Refused(f"{SOURCES[source].name} caiu de {total} para {now[source]} radares")
    if len(lines) < MIN_POINTS:
        raise Refused(f"só {len(lines)} pontos")
    added, removed = len(set(lines) - set(before)), len(set(before) - set(lines))
    if before and removed > len(before) * MAX_REMOVED:
        raise Refused(f"{removed} de {len(before)} pontos sumiram ou mudaram")
    if before and added > len(before) * MAX_ADDED:
        raise Refused(f"{added} pontos entraram ou mudaram, e havia {len(before)}")
    return added, removed


def write(path, lines, date):
    path.write_text(
        f"# Radares oficiais reunidos pelo Pardal, {PROJECT}. Dados de {date}\n"
        f"# Fontes: {', '.join(source.name for source in SOURCES.values())}\n"
        "# Parte confirmada com © colaboradores do OpenStreetMap, https://www.openstreetmap.org/copyright\n"
        "# Licença ODbL 1.0: https://opendatacommons.org/licenses/odbl/1-0/. Gerado por scripts/atualizar_oficiais.py\n"
        + "\n".join(lines) + "\n",
        encoding="utf-8",
    )


def update(path, fetch, today, roads=count_roads, map_path=atualizar_osm.OUTPUT):
    """Devolve a frase do resumo, a do CHANGELOG (ou None) e se a cópia ficou velha."""
    stored, date = read(path)
    before = [line for line in stored if sources_of(line)]
    if len(before) < len(stored):
        write(path, before, date)
    try:
        text, new_date = fetch()
        if date and new_date < date:
            raise Refused(f"os dados são de {new_date}, mais antigos que os nossos")
        every = join_repeated(collect(text))
        check_limits(every, map_path.read_text(encoding="utf-8").splitlines())
        lines = on_road(every, roads)
        added, removed = check(lines, before)
    except Refused as error:
        old = not date or (today - datetime.date.fromisoformat(date)).days > STALE_DAYS
        return f"Radares oficiais: fica a cópia de {date}, porque {error}.", None, old
    write(path, lines, new_date)
    old = (today - datetime.date.fromisoformat(new_date)).days > STALE_DAYS
    if not added and not removed:
        return f"Radares oficiais: {len(lines)} pontos, sem mudança. Dados de {new_date}.", None, old
    discarded = f" {len(every) - len(lines)} ficaram de fora, longe de qualquer via." if len(lines) < len(every) else ""
    text = f"{len(lines)} pontos; {added} entraram ou mudaram e {removed} saíram ou mudaram"
    return f"Radares oficiais: {text}.{discarded} Dados de {new_date}.", f"- Radares oficiais atualizados: {text}.", old


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--arquivo", type=pathlib.Path, help="radares.csv já baixado, em vez da internet")
    parser.add_argument("--data", default=datetime.date.today().isoformat(), help="data dos dados do --arquivo")
    parser.add_argument("--json", type=pathlib.Path, help="resultado de scripts/osm/comparar.py, para somar o resumo")
    args = parser.parse_args()
    local = args.arquivo and (lambda: (args.arquivo.read_text(encoding="utf-8-sig"), args.data))
    report, notes, old = update(OUTPUT, local or download, datetime.date.today())
    print(report)
    if args.json:
        result = json.loads(args.json.read_text(encoding="utf-8"))
        result["relatorio"] += "\n\n" + report
        result["notas"] += "\n" + notes if notes else ""
        args.json.write_text(json.dumps(result, ensure_ascii=False), encoding="utf-8")
    if "GITHUB_OUTPUT" in os.environ:
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
            output.write(f"parados={str(old).lower()}\n")


if __name__ == "__main__":
    main()
