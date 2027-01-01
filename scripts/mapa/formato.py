"""Formato .mapa: índice de células e, em cada uma, traços e nomes compactados. Quem lê é MapFile.kt, em core.

Cabeçalho, em big-endian:
    "ARMP", versão (1 byte), sigla, nome e data (2 bytes de tamanho + UTF-8)
    quantidade de níveis (1 byte); de cada um: número (1 byte) e lado da célula em 1e-5 grau (4 bytes)
    quantidade de células (4 bytes); de cada uma, em ordem: nível (1), coluna (2), linha (2) e tamanho (4)
Depois vêm as células, na mesma ordem, cada uma em zlib:
    nomes; traços (tipo, nome, pontos); lugares (tipo, nome, posição)
Os números da célula são varints. As posições são diferenças em 1e-5 grau, a partir do canto sudoeste da célula.
"""
import struct
import zlib

MAGIC = b"ARMP"
VERSION = 1
UNIT = 1e-5


def zigzag(value):
    return value * 2 if value >= 0 else -value * 2 - 1


def varint(out, value):
    while value > 127:
        out.append(value & 127 | 128)
        value >>= 7
    out.append(value)


def units(degrees):
    return round(degrees / UNIT)


def encode_cell(origin, lines, places):
    """lines: (tipo, nome, [(lon, lat)]); places: (tipo, nome, lon, lat). origin em 1e-5 grau."""
    names, body = {"": 0}, bytearray()

    def name_index(name):
        return names.setdefault(name, len(names))

    shapes = []
    for kind, name, points in lines:
        unit_points = []
        for lon, lat in points:
            point = units(lon), units(lat)
            if not unit_points or unit_points[-1] != point:
                unit_points.append(point)
        if len(unit_points) >= 2:
            shapes.append((kind, name, unit_points))
    varint(body, len(shapes))
    for kind, name, points in shapes:
        varint(body, kind)
        varint(body, name_index(name))
        varint(body, len(points))
        x, y = origin
        for px, py in points:
            varint(body, zigzag(px - x))
            varint(body, zigzag(py - y))
            x, y = px, py
    varint(body, len(places))
    for kind, name, lon, lat in places:
        varint(body, kind)
        varint(body, name_index(name))
        varint(body, zigzag(units(lon) - origin[0]))
        varint(body, zigzag(units(lat) - origin[1]))

    head = bytearray()
    varint(head, len(names) - 1)
    for name in list(names)[1:]:
        text = name.encode()
        varint(head, len(text))
        head += text
    return zlib.compress(bytes(head + body), 9)


def text(value):
    data = value.encode()
    return struct.pack(">H", len(data)) + data


def write(path, code, name, date, levels, cells):
    """levels: {número: lado da célula em 1e-5 grau}; cells: {(nível, coluna, linha): bytes de encode_cell}."""
    with open(path, "wb") as file:
        file.write(MAGIC + bytes([VERSION]) + text(code) + text(name) + text(date))
        file.write(bytes([len(levels)]) + b"".join(struct.pack(">Bi", *level) for level in sorted(levels.items())))
        order = sorted(cells)
        file.write(struct.pack(">i", len(order)))
        for key in order:
            file.write(struct.pack(">Bhhi", *key, len(cells[key])))
        for key in order:
            file.write(cells[key])


def read_header(path):
    """Sigla, nome e data."""
    with open(path, "rb") as file:
        if file.read(5) != MAGIC + bytes([VERSION]):
            raise ValueError(f"{path} não é um mapa")
        return tuple(file.read(struct.unpack(">H", file.read(2))[0]).decode() for _ in range(3))
