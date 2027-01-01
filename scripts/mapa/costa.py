"""Transforma a linha da costa do OpenStreetMap em polígonos de mar."""
import numpy
import shapely
from shapely import STRtree, box, set_precision
from shapely.geometry import LineString, Point
from shapely.ops import linemerge, nearest_points, polygonize, unary_union

# Uma costa cortada mais curta que isto, em graus, é um resto de ilha: não separa mar de terra.
LONG = 1.0


def sea(coast, bounds):
    """No OpenStreetMap, a terra fica à esquerda da linha da costa, e o mar à direita."""
    area = box(*bounds)
    lines = [line for line in coast if line.intersects(area)]
    if not lines:
        return []
    noded = unary_union([set_precision(line, 1e-7) for line in [*lines, *loose_ends(lines, area)]] + [area.exterior])
    pieces = [piece for piece in polygonize(noded) if area.covers(piece.representative_point())]
    votes = sum(side * count(pieces, probes(lines, side)) for side in (1, -1))
    return [piece for piece, vote in zip(pieces, votes) if vote > 0]


def loose_ends(lines, area):
    """O arquivo de um país corta a costa na fronteira. Sem levá-la até a borda, ela não fecharia o mar."""
    merged = linemerge(lines) if len(lines) > 1 else lines[0]
    for line in getattr(merged, "geoms", [merged]):
        if line.length < LONG or line.is_closed:
            continue
        for end in (Point(line.coords[0]), Point(line.coords[-1])):
            if area.contains(end):
                yield LineString([end, nearest_points(end, area.exterior)[1]])


def probes(lines, side):
    """Um ponto logo à direita (1) ou à esquerda (-1) do meio de cada trecho."""
    found = []
    for line in lines:
        points = shapely.get_coordinates(line)
        step = numpy.diff(points, axis=0)
        length = numpy.hypot(step[:, 0], step[:, 1])
        used = length > 1e-5
        normal = numpy.column_stack((step[:, 1], -step[:, 0]))[used] / length[used, None]
        found.append((points[:-1] + points[1:])[used] / 2 + side * 1e-6 * normal)
    return shapely.points(numpy.concatenate(found))


def count(pieces, points):
    """Procura a partir do polígono, que o GEOS prepara uma vez: pelo ponto, o mar inteiro seria percorrido a cada um."""
    piece, _ = STRtree(points).query(pieces, predicate="contains")
    return numpy.bincount(piece, minlength=len(pieces))
