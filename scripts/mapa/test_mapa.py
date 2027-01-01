import pathlib
import struct
import tempfile
import unittest
import zlib

from shapely.geometry import LineString, Point, box

import costa
import exemplo
import formato
import gerar


class Format(unittest.TestCase):
    def test_zigzag_and_varint(self):
        out = bytearray()
        for value in (0, -1, 1, 63, -64, 64, 300000):
            formato.varint(out, formato.zigzag(value))
        self.assertEqual(out.hex(), "000102" + "7e" + "7f" + "8001" + "c0cf24")

    def test_repeated_points_are_dropped(self):
        data = zlib.decompress(formato.encode_cell((0, 0), [(1, "", [(0, 0), (1e-6, 0)]), (1, "", [(0, 0), (1e-5, 0)])], []))
        self.assertEqual(data[:2], b"\x00\x01")

    def test_sample_of_the_app_is_up_to_date(self):
        """Mudou o formato? Rode exemplo.py e confira o leitor em MapFile.kt."""
        with tempfile.TemporaryDirectory() as folder:
            exemplo.build(pathlib.Path(folder))
            for name in ("br.mapa", "sp.mapa"):
                self.assertEqual(self.content(pathlib.Path(folder, name)), self.content(exemplo.RESOURCES / name))

    def content(self, path):
        """Descompactado: o zlib de outra máquina pode gerar bytes diferentes."""
        data = path.read_bytes()
        header = formato.read_header(path)
        position = 5 + sum(2 + len(text.encode()) for text in header)
        position += 1 + 5 * data[position]
        count, = struct.unpack_from(">i", data, position)
        index = [struct.unpack_from(">Bhhi", data, position + 4 + 9 * i) for i in range(count)]
        position += 4 + 9 * count
        cells = {}
        for *key, size in index:
            cells[tuple(key)] = zlib.decompress(data[position:position + size])
            position += size
        self.assertEqual(position, len(data))
        return header, cells


class Cut(unittest.TestCase):
    def test_long_line_is_cut_at_the_edges(self):
        cells = gerar.Cells()
        cells.add_line(gerar.STREET, 5, "", LineString([(0.05, 0.05), (0.35, 0.05)]))
        self.assertEqual(sorted(cells.lines), [(3, 0, 0), (3, 1, 0), (3, 2, 0), (3, 3, 0)])
        total = sum(line.length for cell in cells.lines.values() for lines in cell.values() for line in lines)
        self.assertAlmostEqual(total, 0.3)

    def test_negative_coordinates(self):
        cells = gerar.Cells()
        cells.add_line(gerar.STREET, 5, "", LineString([(-46.05, -23.05), (-46.04, -23.04)]))
        self.assertEqual(list(cells.lines), [(3, -461, -231)])

    def test_roads_by_level(self):
        cells = gerar.Cells()
        gerar.add_road(cells, {"highway": "tertiary", "name": "Rua Um"}, LineString([(0.01, 0.01), (0.02, 0.01)]))
        gerar.add_road(cells, {"highway": "motorway_link"}, LineString([(0.01, 0.01), (0.02, 0.01)]))
        self.assertEqual({key[0] for key in cells.lines}, {gerar.NEAR})
        gerar.add_road(cells, {"highway": "trunk", "ref": "BR-101;BR-116", "name": "Avenida Brasil"},
                       LineString([(0.01, 0.01), (0.02, 0.01)]))
        self.assertIn((1, "BR-101|"), cells.lines[gerar.COUNTRY, 0, 0])
        self.assertIn((1, "BR-101|Av. Brasil"), cells.lines[gerar.NEAR, 0, 0])

    def test_overlapping_areas_become_one(self):
        rings = list(gerar.rings([box(0, 0, 2, 2), box(1, 1, 3, 3)], 1e-5))
        self.assertEqual(len(rings), 1)


class Stations(unittest.TestCase):
    def test_public_stations_only(self):
        self.assertIsNone(gerar.fuel_station({"amenity": "fuel", "access": "private"}))
        self.assertIsNone(gerar.fuel_station({"place": "city", "name": "Cidade"}))
        self.assertEqual(gerar.fuel_station({"amenity": "fuel"}), "")
        self.assertEqual(gerar.fuel_station({"amenity": "fuel", "name": "Posto de Combustível"}), "")
        self.assertEqual(gerar.fuel_station({"amenity": "fuel", "name": "Posto do Zé"}), "Posto do Zé")
        self.assertEqual(gerar.fuel_station({"amenity": "fuel", "name": "Posto do Zé", "brand": "Shell"}), "Shell")

    def test_same_station_twice(self):
        cells = gerar.Cells()
        gerar.add_stations(cells, [("", -46.0, -23.0), ("Shell", -46.0001, -23.0001), ("Ipiranga", -46.001, -23.0)])
        names = sorted(name for places in cells.places.values() for _, _, name, _, _ in places)
        self.assertEqual(names, ["Ipiranga", "Shell"])
        self.assertEqual({key[0] for key in cells.places}, {gerar.STATIONS})


class Coast(unittest.TestCase):
    bounds = (0, 0, 10, 10)

    def test_sea_is_on_the_right(self):
        north = costa.sea([LineString([(5, -1), (5, 4)]), LineString([(5, 4), (5, 11)])], self.bounds)
        self.assertEqual([piece.contains(Point(8, 5)) for piece in north], [True])
        south = costa.sea([LineString([(5, 11), (5, -1)])], self.bounds)
        self.assertEqual([piece.contains(Point(2, 5)) for piece in south], [True])

    def test_island_is_not_sea(self):
        # Anti-horário: a terra fica à esquerda, dentro.
        island = LineString([(7, 4), (8, 4), (8, 5), (7, 5), (7, 4)])
        sea = costa.sea([LineString([(5, -1), (5, 11)]), island], self.bounds)
        self.assertEqual(len(sea), 1)
        self.assertFalse(sea[0].contains(Point(7.5, 4.5)))
        self.assertTrue(sea[0].contains(Point(9, 9)))

    def test_no_coast(self):
        self.assertEqual(costa.sea([], self.bounds), [])


if __name__ == "__main__":
    unittest.main()
