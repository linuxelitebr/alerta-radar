#!/usr/bin/env python3
"""Guarda uma cópia do CSV de radares da ANTT, que costuma ficar fora do ar.

Só troca a cópia por um arquivo que passe na validação. Como funciona: docs/DADOS.md.
"""
import argparse
import csv
import datetime
import http.client
import io
import json
import pathlib
import sys
import time
import urllib.request

HOST = "https://dados.antt.gov.br/"
CATALOG = HOST + "api/3/action/package_show?id=radar"
PAGE = HOST + "dataset/radar"
COLUMNS = {"rodovia", "uf", "km_m", "sentido", "situacao", "latitude", "longitude", "velocidade_leve"}
MIN_ROWS = 500
MIN_LOCATED = 0.9
MAX_DROP = 0.2
MAX_BYTES = 20_000_000
STALE_DAYS = 30
REFRESH_DAYS = 7


class Invalid(Exception):
    """A ANTT respondeu, mas com algo que não dá para usar."""


def get(url):
    request = urllib.request.Request(url, headers={"User-Agent": "alerta-radar"})
    with urllib.request.urlopen(request, timeout=60) as response:
        body = response.read(MAX_BYTES + 1)
    if len(body) > MAX_BYTES:
        raise Invalid("arquivo grande demais")
    return body


def newest(catalog):
    """O CSV mais novo do conjunto, sem contar o dicionário de dados."""
    try:
        resources = json.loads(catalog)["result"]["resources"]
        files = [
            (item.get("last_modified") or item["created"], item["url"])
            for item in resources
            if item["format"].upper() == "CSV" and "dicion" not in item["name"].lower()
        ]
    except (ValueError, KeyError, TypeError, AttributeError) as error:
        raise Invalid(f"catálogo em formato inesperado: {error!r}") from error
    if not files:
        raise Invalid("o catálogo não tem nenhum CSV")
    updated, url = max(files)
    if not url.startswith(HOST):
        raise Invalid(f"endereço fora do site da ANTT: {url}")
    return updated[:10], url


def number(text):
    try:
        return float(text.strip().replace(",", "."))
    except (ValueError, AttributeError):
        return None


def count(body):
    """Quantos radares o arquivo tem. Recusa página de erro, arquivo cortado e colunas trocadas."""
    try:
        text = body.decode("utf-8-sig")
    except UnicodeDecodeError:
        text = body.decode("latin-1")
    first = text.split("\n", 1)[0]
    rows = csv.DictReader(io.StringIO(text), delimiter=max(";,\t", key=first.count))
    missing = COLUMNS - {(name or "").strip().lower() for name in rows.fieldnames or ()}
    if missing:
        raise Invalid(f"faltam colunas: {', '.join(sorted(missing))}")
    rows.fieldnames = [name.strip().lower() for name in rows.fieldnames]
    total = located = 0
    for row in rows:
        total += 1
        latitude, longitude = number(row["latitude"]), number(row["longitude"])
        located += latitude is not None and longitude is not None and -34 < latitude < 6 and -74 < longitude < -34
    if total < MIN_ROWS:
        raise Invalid(f"só {total} linhas")
    if located < total * MIN_LOCATED:
        raise Invalid(f"só {located} de {total} linhas têm coordenada no Brasil")
    return total


def days_since(date, today):
    return (today - datetime.date.fromisoformat(date)).days


def save(folder, body, updated, url, today):
    """Grava a cópia e diz o que mudou."""
    source = folder / "fonte.json"
    before = json.loads(source.read_text(encoding="utf-8")) if source.exists() else None
    current = folder / "radares.csv"
    if before and current.read_bytes() == body:
        if days_since(before["conferido_em"], today) < REFRESH_DAYS:
            return None
        message = "confere a cópia da ANTT"
    else:
        total = count(body)
        if before and updated < before["atualizado_em"]:
            raise Invalid(f"o arquivo, de {updated}, é mais antigo que a cópia, de {before['atualizado_em']}")
        if before and total < before["radares"] * (1 - MAX_DROP):
            raise Invalid(f"caiu de {before['radares']} para {total} radares")
        history = folder / "historico"
        history.mkdir(parents=True, exist_ok=True)
        dated = history / f"radares-{updated}.csv"
        if dated.exists() and dated.read_bytes() != body:
            dated = history / f"radares-{updated}-baixado-{today}.csv"
        dated.write_bytes(body)
        current.write_bytes(body)
        before = {"radares": total, "atualizado_em": updated, "arquivo": url}
        message = f"radares da ANTT de {updated}, {total} linhas"
    record = {
        "fonte": "Agência Nacional de Transportes Terrestres (ANTT), Dados dos Radares",
        "pagina": PAGE,
        "licenca": "Creative Commons Atribuição",
        **{key: before[key] for key in ("arquivo", "atualizado_em", "radares")},
        "conferido_em": today.isoformat(),
    }
    source.write_text(json.dumps(record, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return message


def download(attempts, pause):
    for attempt in range(attempts):
        try:
            updated, url = newest(get(CATALOG))
            return get(url), updated, url
        # HTTPException cobre o corte no meio da transferência.
        except (OSError, http.client.HTTPException) as error:
            print(f"Tentativa {attempt + 1}: {error!r}", file=sys.stderr, flush=True)
        if attempt + 1 < attempts:
            time.sleep(pause)
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("pasta", type=pathlib.Path, help="onde fica a cópia")
    parser.add_argument("--tentativas", type=int, default=4)
    parser.add_argument("--pausa", type=float, default=300, help="segundos entre as tentativas")
    args = parser.parse_args()
    today = datetime.datetime.now(datetime.timezone.utc).date()
    try:
        found = download(args.tentativas, args.pausa)
        if found:
            print(save(args.pasta, *found, today) or "")
            return
    except Invalid as error:
        raise SystemExit(f"::error::Arquivo da ANTT recusado, a cópia anterior continua: {error}") from error
    print("::warning::A ANTT não respondeu. A cópia anterior continua.", file=sys.stderr)
    source = args.pasta / "fonte.json"
    if source.exists():
        checked = json.loads(source.read_text(encoding="utf-8"))["conferido_em"]
        if days_since(checked, today) > STALE_DAYS:
            raise SystemExit(f"::error::A ANTT não responde desde {checked}.")


if __name__ == "__main__":
    main()
