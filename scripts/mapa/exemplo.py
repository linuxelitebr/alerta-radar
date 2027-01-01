#!/usr/bin/env python3
"""Gera os mapas fictícios dos testes do app: uma rodovia, uma avenida, uma cidade, um posto, um lago e o mar."""
import pathlib

from shapely.geometry import LineString, box

import formato
import gerar

RESOURCES = pathlib.Path(__file__).resolve().parents[2] / "core/src/test/resources"


def build(folder):
    country = gerar.Cells()
    gerar.add_road(country, {"highway": "motorway", "ref": "BR-999;SP-1", "name": "Rodovia de Teste"},
                   LineString([(-46.55, -23.0), (-46.0, -23.0), (-45.45, -23.05)]))
    gerar.add_road(country, {"highway": "secondary", "name": "Avenida de Teste"}, LineString([(-46.0, -23.05), (-46.0, -22.95)]))
    gerar.add_place(country, {"place": "city", "name": "Cidade de Teste", "capital": "4"}, -46.01, -23.01)
    gerar.add_place(country, {"place": "suburb", "name": "Bairro"}, -46.03, -22.99)
    gerar.add_stations(country, [("Posto de Teste", -46.0, -23.0)])
    for level in gerar.MAX_KIND:
        country.add_area(level, gerar.WATER, box(-46.1, -23.1, -46.05, -23.05))
        country.add_area(level, gerar.SEA, box(-45.5, -24.0, -45.0, -22.0))
    gerar.write(folder / "br.mapa", "BR", "Brasil", "2026-12-28", [*gerar.MAX_KIND, gerar.STATIONS], country)
    streets = gerar.Cells()
    for row in range(5):
        streets.add_line(gerar.STREET, 5, f"R. {row + 1}", LineString([(-46.02, -23.01 + row / 200), (-45.98, -23.01 + row / 200)]))
    gerar.write(folder / "sp.mapa", "SP", "São Paulo", "2026-12-28", [gerar.STREET], streets)


if __name__ == "__main__":
    RESOURCES.mkdir(parents=True, exist_ok=True)
    build(RESOURCES)
