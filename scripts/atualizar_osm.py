#!/usr/bin/env python3
"""Gera dados/openstreetmap.csv com radares, lombadas e pedágios do Brasil, do OpenStreetMap.

Sem argumentos, baixa os dados do Overpass. Também aceita arquivos GeoJSON com os mesmos pontos:
para um ponto repetido, vale o primeiro arquivo; radares saem só do primeiro que tiver radares.
"""
import argparse
import datetime
import json
import pathlib
import re
import sys
import time
import urllib.request

OUTPUT = pathlib.Path(__file__).resolve().parent.parent / "dados" / "openstreetmap.csv"
# O principal às vezes recusa as máquinas do GitHub Actions; o segundo é mais lento, com os mesmos dados.
SERVERS = ("https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter")
MAX_DELAY = datetime.timedelta(days=3)
QUERY = """[out:json][timeout:600];
area["ISO3166-1"="BR"]["boundary"="administrative"]->.br;
(node(area.br)["highway"~"^(speed_camera|toll_gantry)$"];
 node(area.br)["traffic_calming"~"^(bump|hump|table|cushion|mini_bumps)$"];
 node(area.br)["barrier"="toll_booth"];);
out body;"""
BUMPS = {"bump", "hump", "table", "cushion", "mini_bumps"}


def describe(tags):
    if tags.get("highway") == "speed_camera":
        limit = re.match(r"\s*(\d+)", tags.get("maxspeed", ""))
        limit = int(limit.group(1)) if limit else 0
        return f"Radar Fixo@{limit}" if 10 <= limit <= 130 else "Radar Fixo"
    if tags.get("barrier") == "toll_booth" or tags.get("highway") == "toll_gantry":
        return "Pedagio"
    return "Lombada" if tags.get("traffic_calming") in BUMPS else None


def from_geojson(path):
    for feature in json.loads(pathlib.Path(path).read_text(encoding="utf-8"))["features"]:
        if feature["geometry"]["type"] == "Point":
            longitude, latitude = feature["geometry"]["coordinates"][:2]
            yield longitude, latitude, feature["properties"]


def as_point(node):
    return node["lon"], node["lat"], node.get("tags", {})


def ask(server, query):
    request = urllib.request.Request(server, query.encode(), {"User-Agent": "alerta-radar"})
    with urllib.request.urlopen(request, timeout=900) as response:
        answer = json.load(response)
    # O Overpass responde 200 mesmo quando desiste no meio.
    if "remark" in answer:
        raise ValueError(f"resposta incompleta: {answer['remark']}")
    updated = datetime.datetime.fromisoformat(answer["osm3s"]["timestamp_osm_base"])
    if datetime.datetime.now(datetime.timezone.utc) - updated > MAX_DELAY:
        raise ValueError(f"dados parados em {updated}")
    return answer["elements"]


def from_overpass(query=QUERY, attempts=2, pause=60):
    """Os elementos da resposta do Overpass."""
    for attempt in range(attempts):
        for server in SERVERS:
            try:
                return ask(server, query)
            except (OSError, ValueError, KeyError) as error:
                print(f"{server}: {error}", file=sys.stderr, flush=True)
        if attempt + 1 < attempts:
            time.sleep(pause)
    raise SystemExit("Nenhum servidor do OpenStreetMap respondeu. Nada gravado.")


def collect(sources):
    points, has_cameras = {}, False
    for source in sources:
        cameras = False
        for longitude, latitude, tags in source:
            text = describe(tags)
            if text is None or (text.startswith("Radar") and has_cameras):
                continue
            cameras = cameras or text.startswith("Radar")
            # Cinco casas dão cerca de 1 m, e o arquivo fica menor.
            points.setdefault((f"{longitude:.5f}", f"{latitude:.5f}", text.split("@")[0]), text)
        has_cameras = has_cameras or cameras
    return sorted(f"{longitude},{latitude},{text}" for (longitude, latitude, _), text in points.items())


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("arquivos", nargs="*", help="GeoJSON já baixados")
    parser.add_argument("--data", default=datetime.date.today().isoformat(), help="data dos dados, no cabeçalho")
    args = parser.parse_args()
    lines = collect([from_geojson(path) for path in args.arquivos] or [map(as_point, from_overpass())])
    counts = {name: sum(name in line for line in lines) for name in ("Radar Fixo", "Lombada", "Pedagio")}
    # Uma resposta parcial não pode substituir a base boa.
    if counts["Radar Fixo"] < 9_000 or counts["Lombada"] < 80_000 or counts["Pedagio"] < 900:
        raise SystemExit(f"Poucos pontos, nada gravado: {counts}")
    header = (
        f"# © colaboradores do OpenStreetMap, https://www.openstreetmap.org/copyright. Dados de {args.data}\n"
        "# Licença ODbL 1.0: https://opendatacommons.org/licenses/odbl/1-0/. Gerado por scripts/atualizar_osm.py\n"
    )
    OUTPUT.write_text(header + "\n".join(lines) + "\n", encoding="utf-8")
    print(f"{OUTPUT.name}: {counts}")


if __name__ == "__main__":
    main()
