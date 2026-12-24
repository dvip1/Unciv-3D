"""Generates resources/models3d/city.glb: buildings of cities by era. blender --background --factory-startup --python make_cities.py

What stands where is up to CityPlan.kt. Conventions as in make_models.py. Fronts face -y, except that harbours reach out into the water along -y.
"""
import math, os, sys
sys.path.append(os.path.dirname(os.path.abspath(__file__)))
import make_models
from make_models import *

def T(x, y, z): return Matrix.Translation((x, y, z))
def R(degrees): return Matrix.Rotation(math.radians(degrees), 4, 'Z')

BEAM = (.13, .085, .055, 0)
STRAW = [(.62, .49, .29, 0), (.55, .43, .25, 0)]
MUD = [(.62, .46, .31, 0), (.70, .54, .38, 0)]
SLATE = [(.22, .23, .26, 0), (.27, .25, .25, 0), (.20, .21, .23, 0)]
PASTEL = [(.84, .66, .42, 0), (.80, .54, .40, 0), (.86, .77, .60, 0), (.72, .66, .52, 0)]
BRICK = [(.46, .185, .125, 0), (.52, .23, .15, 0), (.40, .20, .15, 0)]
CONCRETE = [(.40, .385, .355, 0), (.47, .44, .385, 0), (.33, .33, .32, 0)]
ROOFING = (.21, .205, .195, 0)
GLASS = [(.12, .20, .27, 0), (.15, .24, .29, 0), (.10, .16, .23, 0)]
PALE = (.56, .57, .56, 0)
LAWN = (.060, .098, .028, 0)
PAVEMENT = (.36, .35, .325, 0)
COPPER = (.22, .40, .33, 0)
IRON = (.16, .155, .15, 0)
WINDOW = (.060, .070, .085, 0)

SIMPLE = False  # while making models for far away, which leave out what is smaller than a pixel there
class Build(Build):
    def tube(self, points, radii, sides, *more):
        if SIMPLE and max(radii) < .01: points, radii, sides = [points[0], points[-1]], [sorted(radii)[len(radii) // 2]] * 2, 4
        super().tube(points, radii, max(sides // 2, 5) if SIMPLE and sides > 5 else sides, *more)
    def box(self, m, w, d, h, *more, **named):
        if not SIMPLE or max(w, d, h) > .0145 and sorted((w, d, h))[1] > .0045: super().box(m, w, d, h, *more, **named)
make_models.Build = Build

def opening(b, m, x, y, z, w, h, *more):
    if not SIMPLE or w * h > .0006: make_models.opening(b, m, x, y, z, w, h, *more)

def shade(c, f): return (c[0] * f, c[1] * f, c[2] * f, c[3])

def pitched(b, m, w, d, h, rise, cell, roof, wall_cell, wall, over=.006, thick=.005, hip=0.0):
    """Roof along local y on walls of height h. hip moves the ends of the ridge inwards."""
    a, y = w / 2, d / 2
    slope = rise / a
    e, z, Y, top = a + over, h - over * slope, y + over, h + rise
    if not hip:
        for s in (-1, 1):
            p = [m @ Vector(q) for q in ((-a, s * y, h), (a, s * y, h), (0, s * y, top))]
            b.wall(p if s < 0 else [p[1], p[0], p[2]], wall_cell, wall)
    r = Y - hip
    t = UP * thick
    edge = shade(roof, .55)
    for s in (-1, 1):
        q = [Vector((s * e, -s * Y, z)) + t, Vector((s * e, s * Y, z)) + t, Vector((0, s * r, top)) + t, Vector((0, -s * r, top)) + t]
        b.wall([m @ v for v in q], cell, roof, .15)
        b.wall([m @ v for v in (q[0] - t, q[1] - t, q[1], q[0])], PLANKS, edge)
        if hip:
            q = [Vector((-s * e, s * Y, z)) + t, Vector((s * e, s * Y, z)) + t, Vector((0, s * r, top)) + t]
            if s > 0: q = [q[1], q[0], q[2]]
            else: q = [q[1], q[0], q[2]]
            b.wall([m @ v for v in q], cell, roof, .15)
            b.wall([m @ v for v in (q[0] - t, q[1] - t, q[1], q[0])], PLANKS, edge)
        else:
            for k in (-1, 1):  # verges
                g = [Vector((k * e, s * Y, z)), Vector((0, s * Y, top)), Vector((0, s * Y, top)) + t, Vector((k * e, s * Y, z)) + t]
                if s * k > 0: g = [g[1], g[0], g[3], g[2]]
                b.wall([m @ v for v in g], PLANKS, edge)

def panes(b, m, w, d, z, storeys, step, across=(2, 2), size=(.008, .012), color=WINDOW, sides=(1, 2)):
    """Windows on all four sides, or on fewer"""
    if SIMPLE: return
    for storey in range(storeys):
        at = z + storey * step
        for s in (-1, 1):
            if 1 in sides:
                for k in range(across[1]): opening(b, m, s * w / 2, ((k + .5) / across[1] - .5) * d * .9, at, *size, s, color)
            if 2 in sides:
                for k in range(across[0]): opening(b, m, ((k + .5) / across[0] - .5) * w * .9, s * d / 2, at, *size, 2 * s, color)

def lot(b, w=.108, d=.108, color=PAVEMENT): b.box(T(0, 0, -.02), w, d, .025, COBBLE, color)

def dome(b, m, radius, squash, cell, color, sides=12, rings=4, lantern=True):
    if SIMPLE: sides, rings = min(sides, 8), 3
    def at(i, k):
        a, c = math.pi / 2 * i / rings, 2 * math.pi * k / sides
        n = Vector((math.cos(a) * math.cos(c), math.cos(a) * math.sin(c), math.sin(a)))
        return m @ Vector((n.x * radius, n.y * radius, n.z * radius * squash)), n
    for i in range(rings):
        for k in range(sides):
            q = [at(i, k), at(i, k + 1), at(i + 1, k + 1), at(i + 1, k)]
            if i == rings - 1: q = q[:3]
            b.face([v for v, _ in q], [(k / sides, 1 - i / rings), ((k + 1) / sides, 1 - i / rings), ((k + 1) / sides, 1 - (i + 1) / rings), (k / sides, 1 - (i + 1) / rings)][:len(q)], cell, color, [n for _, n in q])
    if lantern:
        t = m @ Vector((0, 0, radius * squash))
        b.tube([t - UP * .003, t + UP * .018], [radius * .16] * 2, 6, PLASTER, PALE); b.cone(t + UP * .018, radius * .20, .020, 6, cell, color)

# ---------------------------------------------------------------- ancient

def hut(b, m=Matrix.Identity(4), r=.032, h=.032):
    c = m @ Vector((0, 0, 0))
    b.tube([c - UP * .01, c + UP * h], [r, r * .96], 10, DIRT, b.rnd.choice(MUD))
    b.cone(c + UP * (h - .008), r * 1.42, r * 1.55, 10, THATCH, b.rnd.choice(STRAW))
    b.cone(c + UP * (h + r * 1.1), r * .34, r * .62, 6, THATCH, shade(STRAW[1], .7))
    opening(b, m, 0, -r * 1.02, 0, .015, .024, -2)

def hut_pair():
    b = Build(1); hut(b, T(-.012, .008, 0)); hut(b, T(.040, -.022, 0) @ R(30), .021, .024)
    for i in range(5): b.box(T(-.055 + i * .010, -.036 + .003 * i, 0), .003, .003, .014, PLANKS, BEAM)
    return b

def long_hut(w=.052, d=.098, h=.030, seed=2):
    b = Build(seed); m = Matrix.Identity(4)
    b.box(m, w, d, h, DIRT, MUD[0], top=False); pitched(b, m, w, d, h, w * .82, THATCH, STRAW[0], PLANKS, BEAM, .011, .010)
    opening(b, m, 0, -d / 2, 0, .015, .026, -2)
    for s in (-1, 1): b.box(T(0, s * (d / 2 + .010), h + w * .78), .004, .004, .022, PLANKS, BEAM)
    return b

def mud_house():
    b = Build(3); m = Matrix.Identity(4)
    for x, y, w, d, h, c in ((0, 0, .070, .062, .040, MUD[1]), (.014, .010, .038, .036, .068, MUD[0])):
        k = T(x, y, 0); b.box(k, w, d, h, PLASTER, c, taper=.95)
        for s in (-1, 1):
            b.box(k @ T(s * w * .45, 0, h), .005, d * .93, .006, PLASTER, c); b.box(k @ T(0, s * d * .45, h), w * .93, .005, .006, PLASTER, c)
    for i in range(4): b.box(T(-.026 + i * .017, -.034, .032), .004, .010, .004, PLANKS, BEAM)
    opening(b, m, -.012, -.0305, 0, .013, .025, -2); opening(b, m, .012, -.0300, .016, .007, .008, -2)
    b.box(T(-.045, .012, 0) @ R(12), .022, .034, .022, PLANKS, shade(STRAW[1], .8), taper=.9)
    return b

def raised_store():
    b = Build(4)
    for x in (-1, 1):
        for y in (-1, 1): b.box(T(x * .018, y * .022, 0), .005, .005, .022, PLANKS, BEAM)
    b.box(T(0, 0, .022), .046, .056, .026, PLANKS, (.40, .30, .19, 0)); pitched(b, T(0, 0, .022), .046, .056, .026, .034, THATCH, STRAW[1], PLANKS, BEAM, .010, .008)
    for i in range(5): b.box(T(0, -.030 - i * .005, .018 - i * .0045), .010, .004, .003, PLANKS, BEAM)
    return b

def great_hall():
    """Chieftain's hall on a mound, with carved posts and a fire place in front"""
    b = Build(5); wood = (.36, .25, .15, 0)
    b.tube([(0, 0, -.01), (0, 0, .012), (0, 0, .020)], [.142, .136, .120], 18, STONE, (.62, .56, .45, 0)); b.disc((0, 0, .020), .121, 18, DIRT, (.56, .45, .31, 0))
    m = T(0, .022, .020); b.box(m, .088, .150, .040, PLANKS, wood, top=False); pitched(b, m, .088, .150, .040, .086, THATCH, STRAW[0], PLANKS, wood, .018, .013)
    opening(b, m, 0, -.075, 0, .024, .036, -2)
    for s in (-1, 1):
        for y in (-.093, .093):
            p = m @ T(0, y, .112) @ Matrix.Rotation(math.radians(38 * s), 4, 'Y'); b.box(p, .005, .005, .044, PLANKS, BEAM)
        b.box(m @ T(s * .034, -.100, 0), .010, .010, .058, BARK, (.42, .30, .20, 0)); b.box(m @ T(s * .034, -.100, .058), .015, .012, .012, PLANKS, (.55, .20, .10, 0))
        for i in range(5): b.box(m @ T(s * .049, -.06 + i * .032, 0), .005, .005, .040, PLANKS, BEAM)
    for i in range(7): a = i * .9; b.box(T(math.cos(a) * .013, -.108 + math.sin(a) * .012, .020), .006, .006, .005, ROCK, STONE_COLOR)
    return b

def palisade(radius, count):
    b = Build(6); wood = (.40, .30, .20, 0)
    if SIMPLE: count //= 4
    thick = .0175 if not SIMPLE else 2 * math.pi * radius / count
    gates = [math.radians(a) for a in (-90, 35, 155)]
    def off(a): return min(abs((a - g + math.pi) % (2 * math.pi) - math.pi) for g in gates)
    for k in range(count):
        a = 2 * math.pi * k / count
        if off(a) < .052 / radius: continue
        h = .050 + b.rnd.uniform(-.004, .006); m = R(math.degrees(a)) @ T(radius, 0, -.015) @ R(b.rnd.uniform(-12, 12))
        b.box(m, .013, thick, h + .015, BARK, shade(wood, b.rnd.uniform(.8, 1.15)), top=False)
        b.box(m @ T(0, 0, h + .015), .013, thick, .010, BARK, wood, taper=.15, top=False)
    for g in gates:
        for s in (-1, 1):
            m = R(math.degrees(g)) @ T(radius, s * .050, 0)
            for x in (-1, 1):
                for y in (-1, 1): b.box(m @ T(x * .014, y * .012, -.01), .006, .006, .092, PLANKS, BEAM)
            b.box(m @ T(0, 0, .058), .038, .034, .016, PLANKS, wood); pitched(b, m @ T(0, 0, .02), .038, .034, .062, .024, THATCH, STRAW[1], PLANKS, BEAM, .006, .006)
        b.box(R(math.degrees(g)) @ T(radius, 0, .062), .008, .070, .007, PLANKS, BEAM)
    b.occlude(.78, .12, 32); return b

# ---------------------------------------------------------------- medieval

def timbered(seed, w, d, base, upper, storeys=1, roof=None):
    b = Build(seed); m = Matrix.Identity(4); plaster = opaque(b.rnd.choice(CREAM)); roof = roof or b.rnd.choice(SLATE)
    b.box(m, w, d, base, STONE, STONE_COLOR, top=False); W, D = w + .010, d + .010
    for i in range(storeys):
        f = T(0, 0, base + i * upper); b.box(f, W, D, upper, PLASTER, plaster); b.box(f @ T(0, 0, -.003), W + .002, D + .002, .005, PLANKS, BEAM)
        for s in (-1, 1):  # frame
            for k in range(4): b.wall([f @ Vector(p) for p in [(s * (W / 2 + .0008), y, z) for y, z in ((s * (-D / 2 + k * D / 3 - .002), 0), (s * (-D / 2 + k * D / 3 + .002), 0), (s * (-D / 2 + k * D / 3 + .002), upper), (s * (-D / 2 + k * D / 3 - .002), upper))]], PLANKS, BEAM)
            for k in range(3): b.wall([f @ Vector(p) for p in [(x, s * (D / 2 + .0008), z) for x, z in ((-s * (-W / 2 + k * W / 2 - .002), 0), (-s * (-W / 2 + k * W / 2 + .002), 0), (-s * (-W / 2 + k * W / 2 + .002), upper), (-s * (-W / 2 + k * W / 2 - .002), upper))]], PLANKS, BEAM)
        panes(b, f, W, D, upper * .35, 1, 1, (2, 3), (.008, .011))
    h = base + storeys * upper
    pitched(b, m, W, D, h, W * .78, TILES, roof, PLASTER, plaster, .007, .005)
    opening(b, m, 0, -d / 2, 0, .014, base * .9, -2, (.14, .08, .045, 0)); b.box(T(W * .22, D * .22, h), .011, .011, W * .78 + .012, MASONRY, (.50, .42, .36, 0))
    return b

def church(seed=20):
    b = Build(seed); s = (.70, .64, .54, 0); roof = SLATE[0]
    b.box(T(0, .012, 0), .056, .118, .056, MASONRY, s, top=False); pitched(b, T(0, .012, 0), .056, .118, .056, .046, TILES, roof, MASONRY, s)
    b.box(T(0, .012, 0) @ R(90), .044, .116, .050, MASONRY, s, top=False); pitched(b, T(0, .030, 0) @ R(90), .044, .110, .050, .040, TILES, roof, MASONRY, s)
    t = T(0, -.062, 0); b.box(t, .042, .042, .118, MASONRY, s)
    for x in (-1, 1):
        for y in (-1, 1): b.box(t @ T(x * .018, y * .018, .118), .007, .007, .016, MASONRY, s, taper=.3)
    spire(b, t @ T(0, 0, .118), .038, .078, roof)
    opening(b, t, 0, -.021, 0, .018, .030, -2, (.14, .08, .045, 0))
    for k in (-1, 1): opening(b, t, k * .021, 0, .086, .012, .020, k); opening(b, t, 0, k * .021, .086, .012, .020, 2 * k)
    for k in (-1, 1):
        for y in (-.028, -.004, .058): opening(b, T(0, .012, 0), k * .028, y, .018, .009, .026, k)
    return b

def spire(b, m, w, h, color, cell=TILES):
    b.box(m, w, w, h, cell, color, .15, .02, False)

def keep():
    """Castle in the middle of a town: motte, great tower and a hall within a low wall"""
    b = Build(21); s = STONE_COLOR
    b.tube([(0, 0, -.01), (0, 0, .020)], [.142, .128], 16, STONE, (.52, .50, .40, 0)); b.disc((0, 0, .020), .128, 16, COBBLE, (.62, .57, .47, 0))
    def tower(x, y, w, h, roof=False):
        m = T(x, y, .018); b.box(m, w, w, h, STONE, s, .16); b.box(m @ T(0, 0, h), w + .008, w + .008, .008, STONE, s)
        for i in range(3):
            for e in (-1, 1):
                b.box(m @ T((i - 1) * (w - .004) / 2, e * w / 2, h + .008), .010, .006, .010, STONE, s)
                if i == 1: b.box(m @ T(e * w / 2, 0, h + .008), .006, .010, .010, STONE, s)
        for e in (-1, 1): opening(b, m, 0, e * w / 2, h * .62, .006, .016, 2 * e); opening(b, m, e * w / 2, 0, h * .40, .006, .016, e)
        if roof: spire(b, m @ T(0, 0, h + .008), w * .85, w * 1.1, opaque(CLAY[1]))
    tower(-.018, .030, .076, .170); b.box(T(-.018, .030, .206), .040, .040, .020, STONE, s); spire(b, T(-.018, .030, .226), .046, .046, SLATE[0])
    for x, y in ((.082, -.055), (-.086, -.060), (.080, .066)): tower(x, y, .032, .082, True)
    for (x0, y0), (x1, y1) in (((.082, -.055), (.080, .066)), ((-.086, -.060), (-.018, .030)), ((.082, -.055), (.020, -.074)), ((-.020, -.074), (-.086, -.060)), ((-.018, .066), (.080, .066))):
        a = math.degrees(math.atan2(y1 - y0, x1 - x0)); n = math.hypot(x1 - x0, y1 - y0); b.box(T((x0 + x1) / 2, (y0 + y1) / 2, .018) @ R(a), n, .012, .046, STONE, s, .16)
    b.box(T(0, -.074, .018), .044, .024, .066, MASONRY, s); opening(b, T(0, -.074, .018), 0, -.012, 0, .020, .034, -2, (.12, .07, .04, 0))
    b.box(T(.048, .012, .018), .040, .070, .038, STONE, s, top=False); pitched(b, T(.048, .012, .018), .040, .070, .038, .028, TILES, opaque(CLAY[1]), STONE, s)
    return b

# ---------------------------------------------------------------- renaissance

def townhouse(seed, w, d, storeys, color, hip):
    b = Build(seed); m = Matrix.Identity(4); step = .026; h = .008 + storeys * step; trim = (.88, .83, .72, 0); roof = opaque(b.rnd.choice(CLAY))
    b.box(m, w + .004, d + .004, .010, MASONRY, STONE_COLOR); b.box(m, w, d, h, PLASTER, color, top=False)
    for i in range(1, storeys): b.box(T(0, 0, .006 + i * step), w + .003, d + .003, .002, PLASTER, trim)
    b.box(T(0, 0, h - .003), w + .008, d + .008, .005, PLASTER, trim)
    pitched(b, m, w, d, h, w * .30, TILES, roof, PLASTER, color, .007, .004, w * .45 if hip else 0)
    panes(b, m, w, d, .012, storeys, step, (2, 3), (.0075, .014)); opening(b, m, 0, -d / 2 - .0022, 0, .013, .022, -2, (.16, .10, .06, 0))
    b.box(T(w * .2, d * .25, h), .010, .012, w * .30 + .008, MASONRY, shade(color, .7))
    return b

def duomo():
    """Domed cathedral with bell tower"""
    b = Build(30); s = (.86, .80, .70, 0); clay = opaque(CLAY[0])
    b.box(T(0, 0, -.01), .210, .250, .016, COBBLE, (.70, .64, .54, 0))
    m = T(0, 0, .006); b.box(m @ T(0, -.030, 0), .066, .150, .076, MASONRY, s, top=False); pitched(b, m @ T(0, -.030, 0), .066, .150, .076, .026, TILES, clay, MASONRY, s, .005)
    b.box(m @ T(0, -.030, 0), .110, .140, .044, MASONRY, s, top=False)
    for k in (-1, 1): b.wall([m @ Vector(p) for p in ((k * .057, -k * .072 - .030, .042), (k * .057, k * .072 - .030, .042), (k * .033, k * .072 - .030, .060), (k * .033, -k * .072 - .030, .060))], TILES, clay, .15)
    b.box(m @ T(0, .052, 0), .160, .070, .070, MASONRY, s, top=False); pitched(b, m @ T(0, .052, 0) @ R(90), .070, .160, .070, .024, TILES, clay, MASONRY, s, .004)
    b.tube([m @ Vector((0, .052, .07)), m @ Vector((0, .052, .122))], [.052, .052], 8, MASONRY, s); b.tube([m @ Vector((0, .052, .120)), m @ Vector((0, .052, .126))], [.057, .057], 8, MASONRY, s)
    dome(b, m @ T(0, .052, .126), .054, 1.12, TILES, clay, 8, 5)
    for i in range(8):
        a = (i + .5) * math.pi / 4; q = m @ T(math.cos(a) * .0485, .052 + math.sin(a) * .0485, .090) @ R(math.degrees(a)); opening(b, q, .001, 0, 0, .012, .018, 1)
    f = m @ T(0, -.105, 0); opening(b, f, 0, 0, 0, .020, .036, -2, (.16, .10, .06, 0)); opening(b, f, 0, 0, .048, .016, .016, -2)
    for k in (-1, 1): opening(b, f, k * .040, .005, 0, .012, .024, -2, (.16, .10, .06, 0))
    t = T(.078, -.086, .006); b.box(t, .034, .034, .160, MASONRY, s)
    for i in range(4):
        b.box(t @ T(0, 0, .036 + i * .040), .037, .037, .003, MASONRY, shade(s, .9))
        for k in (-1, 1): opening(b, t, k * .017, 0, .012 + i * .040, .010, .018, k); opening(b, t, 0, k * .017, .012 + i * .040, .010, .018, 2 * k)
    b.box(t @ T(0, 0, .160), .040, .040, .006, MASONRY, s); b.box(t @ T(0, 0, .166), .036, .036, .022, TILES, clay, taper=.05, top=False)
    return b

def loggia():
    """Palace around a courtyard, with arcades"""
    b = Build(31); c = PASTEL[2]; clay = opaque(CLAY[1])
    b.box(T(0, 0, -.01), .20, .19, .014, COBBLE, (.68, .62, .52, 0))
    for x, y, a, n in ((0, -.066, 90, .180), (0, .066, 90, .180), (-.070, 0, 0, .090), (.070, 0, 0, .090)):
        m = T(x, y, .004) @ R(a); b.box(m, .040, n, .066, PLASTER, c, top=False); pitched(b, m, .040, n, .066, .014, TILES, clay, PLASTER, c, .005, .004)
        k = int(n / .022)
        for s in (-1, 1):
            for i in range(k):
                y1 = ((i + .5) / k - .5) * n * .96; opening(b, m, s * .020, y1, 0, .013, .024, s); opening(b, m, s * .020, y1, .038, .007, .014, s)
    b.tube([(0, 0, .004), (0, 0, .014), (0, 0, .014), (0, 0, .024)], [.018, .018, .005, .004], 8, MASONRY, MARBLE)
    b.box(T(0, -.066, .070), .032, .034, .034, PLASTER, c); b.box(T(0, -.066, .104), .036, .038, .020, TILES, clay, taper=.05, top=False)
    return b

# ---------------------------------------------------------------- industrial

def terrace(seed, units, brick):
    """A row of brick houses along x"""
    b = Build(seed); lot(b); w = .098 / units; d = .060; h = .054; roof = b.rnd.choice(SLATE)
    for row in (-1, 1) if units == 4 else (1,):
        g = T(0, row * .027 if units == 4 else .010, .004) @ R(0 if row < 0 or units != 4 else 180); dd = .040 if units == 4 else d
        b.box(g, .098, dd, h, MASONRY, brick, .10, top=False); pitched(b, g @ R(90), dd, .098, h, dd * .42, TILES, roof, MASONRY, brick, .003, .004)
        for i in range(units):
            x = (i + .5 - units / 2) * w
            opening(b, g, x - w * .22, -dd / 2, 0, .008, .020, -2, (.12, .07, .05, 0)); opening(b, g, x + w * .2, -dd / 2, .007, .008, .012, -2); opening(b, g, x, -dd / 2, .032, .009, .013, -2)
            opening(b, g, x, dd / 2, .032, .009, .013, 2); opening(b, g, x, dd / 2, .008, .009, .013, 2)
            b.box(g @ T(x + w * .42, 0, h + dd * .30), .007, .014, .024, MASONRY, shade(brick, .8))
    return b

def tenement():
    b = Build(41); lot(b); c = BRICK[1]; m = T(0, 0, .004)
    b.box(m, .088, .080, .100, MASONRY, c, .10); b.box(m @ T(0, 0, .096), .095, .087, .006, MASONRY, (.56, .48, .37, 0), top=False); b.box(m @ T(0, 0, .096), .084, .076, .008, PLASTER, (.20, .19, .18, 0)); b.box(m, .091, .083, .008, MASONRY, STONE_COLOR)
    panes(b, m, .088, .080, .014, 4, .023, (4, 4), (.009, .013)); opening(b, m, 0, -.0402, 0, .014, .022, -2, (.12, .07, .05, 0))
    for x, y in ((-.03, .02), (.028, -.018)): b.box(m @ T(x, y, .104), .010, .016, .018, MASONRY, shade(c, .8))
    return b

def factory():
    """Halls with a saw tooth roof, boiler house and two stacks. Two lots wide."""
    b = Build(42); lot(b, .228, .228, (.40, .36, .31, 0)); c = BRICK[2]; m = T(.020, -.018, .004)
    b.box(m, .170, .150, .058, MASONRY, c, .10, top=False)
    for i in range(5):
        x = -.068 + i * .034; k = m @ T(x, 0, .058); p = [(-.017, 0), (.017, 0), (.017, .026)]
        for s in (-1, 1):
            q = [k @ Vector((u, s * .075, v)) for u, v in p]; b.wall(q if s < 0 else [q[1], q[0], q[2]], MASONRY, c)
        b.wall([k @ Vector(v) for v in ((.017, -.075, 0), (.017, .075, 0), (.017, .075, .026), (.017, -.075, .026))], METAL, (.30, .38, .40, 0), .05)
        b.wall([k @ Vector(v) for v in ((-.017, .075, 0), (-.017, -.075, 0), (.017, -.075, .026), (.017, .075, .026))], METAL, SLATE[1])
    panes(b, m, .170, .150, .016, 1, .02, (7, 6), (.014, .026)); opening(b, m, .03, -.0755, 0, .024, .034, -2, (.16, .11, .07, 0))
    b.box(T(-.080, .040, .004), .040, .090, .044, MASONRY, c, .10, top=False); pitched(b, T(-.080, .040, .004), .040, .090, .044, .014, TILES, SLATE[0], MASONRY, c)
    for y, h in ((.022, .215), (.066, .190)):
        p = Vector((-.082, y, .004)); b.tube([p, p + UP * .03, p + UP * h * .94, p + UP * h * .95, p + UP * h], [.0145, .0125, .0085, .0110, .0105], 10, MASONRY, shade(BRICK[1], 1.0)); b.disc(p + UP * (h + .0002), .0085, 8, WHITE, DARK)
    for i in range(4): b.tube([(-.085 + i * .022, -.092, .004), (-.085 + i * .022, -.092, .018)], [.009, .009], 8, PLANKS, BEAM); b.disc((-.085 + i * .022, -.092, .018), .009, 8, PLANKS, BEAM)
    return b

def town_hall():
    b = Build(43); s = (.80, .73, .61, 0); roof = SLATE[0]
    b.box(T(0, 0, -.02), .228, .228, .026, COBBLE, (.60, .56, .49, 0)); m = T(0, .024, .006)
    b.box(m, .180, .080, .080, MASONRY, s, .12); b.box(m @ T(0, 0, .078), .186, .086, .006, PLASTER, s); pitched(b, m @ R(90), .080, .180, .084, .036, TILES, roof, MASONRY, s, .004, .004, .036)
    panes(b, m, .180, .080, .014, 3, .024, (9, 4), (.008, .015))
    for x in (-1, 1): b.box(m @ T(x * .080, -.022, 0), .040, .056, .096, MASONRY, s, .12); b.box(m @ T(x * .080, -.022, .096), .044, .060, .036, TILES, roof, taper=.30); panes(b, m @ T(x * .080, -.022, 0), .040, .056, .014, 3, .026, (2, 2), (.008, .015))
    t = m @ T(0, -.036, 0); b.box(t, .046, .042, .170, MASONRY, s, .12); b.box(t @ T(0, 0, .170), .052, .048, .005, PLASTER, s); b.box(t @ T(0, 0, .175), .038, .036, .020, MASONRY, s); b.box(t @ T(0, 0, .195), .044, .042, .062, METAL, COPPER, taper=.04, top=False)
    panes(b, t, .046, .042, .040, 3, .030, (2, 2), (.007, .018)); opening(b, t, 0, -.021, 0, .020, .034, -2, (.16, .09, .05, 0))
    for k, (x, y, a) in enumerate(((0, -.0214, 0), (.0234, 0, 90), (-.0234, 0, -90), (0, .0214, 180))):
        q = t @ T(x, y, .150) @ R(a); n = 10
        for i in range(n): b.face([q @ Vector(p) for p in ((0, 0, 0), (math.cos(2 * math.pi * i / n) * .014, 0, math.sin(2 * math.pi * i / n) * .014), (math.cos(2 * math.pi * (i + 1) / n) * .014, 0, math.sin(2 * math.pi * (i + 1) / n) * .014))], [(.5, .5)] * 3, WHITE, (.92, .90, .80, 0))
        b.wall([q @ Vector(p) for p in ((-.001, -.0006, 0), (.001, -.0006, 0), (.001, -.0006, .011), (-.001, -.0006, .011))], WHITE, DARK); b.wall([q @ Vector(p) for p in ((0, -.0006, -.001), (.008, -.0006, .003), (.008, -.0006, .005), (0, -.0006, .001))], WHITE, DARK)
    for i in range(3): b.box(T(0, -.056 - i * .008, .006), .070, .010, .010 - i * .003, MASONRY, s)
    for s2 in (-1, 1): b.box(T(s2 * .070, -.075, .005), .070, .050, .003, WHITE, LAWN)
    return b

# ---------------------------------------------------------------- modern

def flat_roof(b, m, w, d, frame):
    """Gravel within a parapet"""
    if SIMPLE: b.box(m, w, d, .008, PLASTER, shade(frame, .7)); return
    b.box(m, w, d, .008, PLASTER, frame, top=False); b.box(m, w - .008, d - .008, .0082, PLASTER, frame); b.box(m, w - .010, d - .010, .0084, DIRT, ROOFING)

def bands(b, m, w, d, h, floors, frame, glass, corner=.0):
    """Walls as alternating strips of parapet and glass"""
    if SIMPLE: floors = max(floors // 3, 1)
    step = h / floors
    for i in range(floors):
        b.box(m @ T(0, 0, i * step), w, d, step * .42, PLASTER, frame, top=False); b.box(m @ T(0, 0, (i + .42) * step), w - .003, d - .003, step * .58, METAL, glass, .10, top=False)
    flat_roof(b, m @ T(0, 0, h), w, d, frame)

def piers(b, m, w, d, h, nx, ny, frame, glass, floors=0):
    """Glass behind vertical piers"""
    if SIMPLE:
        b.box(m, w, d, h, METAL, tuple((3 * f + 5 * g) / 8 for f, g in zip(frame, glass)), .09, top=False); flat_roof(b, m @ T(0, 0, h - .004), w, d, frame); return
    b.box(m, w - .005, d - .005, h, METAL, glass, .09, top=False); flat_roof(b, m @ T(0, 0, h - .004), w, d, frame)
    for s in (-1, 1):
        for i in range(nx + 1): b.box(m @ T((i / nx - .5) * (w - .004), s * (d / 2 - .002), 0), .0042, .0042, h, PLASTER, frame, top=False)
        for i in range(1, ny): b.box(m @ T(s * (w / 2 - .002), (i / ny - .5) * (d - .004), 0), .0042, .0042, h, PLASTER, frame, top=False)
    for i in range(floors): b.box(m @ T(0, 0, (i + .55) * h / max(floors, 1)), w - .0035, d - .0035, h / floors * .28, PLASTER, shade(frame, .8), top=False)

def roof_gear(b, m, w, d):
    if SIMPLE: return
    for i in range(3): b.box(m @ T(b.rnd.uniform(-.3, .3) * w, b.rnd.uniform(-.3, .3) * d, 0), b.rnd.uniform(.010, .018), b.rnd.uniform(.010, .018), b.rnd.uniform(.006, .012), METAL, CONCRETE[2])

def apartments():
    b = Build(50); lot(b); b.box(T(0, 0, .0045), .100, .100, .002, WHITE, LAWN); m = T(0, 0, .004)
    for y in (-.026, .026):
        k = m @ T(0, y, 0); bands(b, k, .090, .030, .118, 7, CONCRETE[1], GLASS[1])
        for i in range(0 if SIMPLE else 4): b.box(k @ T(-.030 + i * .020, 0, 0), .0035, .035, .120, PLASTER, shade(CONCRETE[1], .9))
        roof_gear(b, k @ T(0, 0, .124), .08, .02)
    return b

def office(seed=51, h=.170, color=CONCRETE[0]):
    b = Build(seed); lot(b); m = T(0, 0, .004); b.box(m, .096, .088, .020, MASONRY, shade(color, .8)); piers(b, m @ T(0, 0, .016), .080, .072, h, 7, 6, color, GLASS[2], 10); roof_gear(b, m @ T(0, 0, h + .020), .07, .06)
    return b

def deco():
    """Skyscraper with setbacks"""
    b = Build(52); c = (.56, .49, .385, 0); lot(b); m = T(0, 0, .004); b.box(m, .100, .096, .016, MASONRY, shade(c, .7))
    for w, z0, z1, n in ((.094, .010, .075, 8), (.076, .078, .190, 6), (.058, .190, .270, 5), (.040, .270, .315, 3)): piers(b, m @ T(0, 0, z0), w, w * .92, z1 - z0, n, n, c, GLASS[2], int((z1 - z0) / .013))
    b.box(m @ T(0, 0, .319), .026, .026, .022, METAL, (.50, .52, .52, 0), taper=.7); b.box(m @ T(0, 0, .341), .016, .016, .020, METAL, (.55, .57, .57, 0), taper=.4); b.box(m @ T(0, 0, .361), .003, .003, .050, METAL, IRON, taper=.3)
    return b

def slab():
    """Office slab on a podium"""
    b = Build(53); lot(b); m = T(0, 0, .004); bands(b, m, .098, .092, .032, 2, PALE, GLASS[0]); piers(b, m @ T(0, .008, .030), .082, .040, .205, 10, 4, (.43, .44, .43, 0), GLASS[0], 14); roof_gear(b, m @ T(0, .008, .238), .06, .02)
    return b

def bungalow(seed, flat=False):
    b = Build(seed); m = Matrix.Identity(4); c = b.rnd.choice([(.84, .80, .72, 0), (.74, .68, .58, 0), (.80, .74, .66, 0)]); roof = b.rnd.choice([(.34, .27, .24, 0), (.30, .30, .31, 0), (.48, .22, .15, 0)])
    b.box(T(0, 0, -.018), .100, .092, .020, WHITE, LAWN); b.box(T(0, 0, 0), .058, .044, .030, PLASTER, c, top=flat)
    if flat:
        b.box(T(.012, .004, .030), .034, .034, .024, PLASTER, PALE); b.box(T(-.016, 0, .030), .024, .036, .002, METAL, (.06, .09, .16, 0)); b.box(T(.012, .004, .054), .040, .040, .003, PLASTER, PALE); opening(b, T(.012, .004, .030), 0, -.017, .004, .026, .014, -2, GLASS[0])
    else:
        pitched(b, R(90), .044, .058, .030, .018, TILES, roof, PLASTER, c, .005, .004); b.box(T(.034, -.012, 0), .026, .032, .022, PLASTER, c, top=False); pitched(b, T(.034, -.012, 0), .026, .032, .022, .012, TILES, roof, PLASTER, c, .004, .004); opening(b, T(.034, -.012, 0), 0, -.016, 0, .018, .016, -2, PALE)
    panes(b, m, .058, .044, .010, 1, 1, (3, 2), (.010, .011)); b.box(T(-.034, -.034, .002), .020, .012, .008, LEAVES, (.10, .15, .05, 0)); b.box(T(.034, -.037, .002), .018, .018, .0012, COBBLE, PAVEMENT)
    return b

def capitol():
    b = Build(55); s = (.70, .665, .59, 0); b.box(T(0, 0, -.02), .228, .228, .026, COBBLE, (.62, .60, .55, 0)); m = T(0, .030, .006)
    for x in (-1, 1): b.box(T(x * .072, -.066, .005), .068, .074, .003, WHITE, LAWN)
    for i in range(4): b.box(m @ T(0, -.052 - i * .006, 0), .080, .012, .014 - i * .0035, MASONRY, s)
    b.box(m, .200, .080, .012, MASONRY, s)
    for x in (-1, 1): b.box(m @ T(x * .068, 0, .012), .062, .072, .052, PLASTER, s); b.box(m @ T(x * .068, 0, .062), .068, .078, .006, PLASTER, s); panes(b, m @ T(x * .068, 0, .012), .062, .072, .008, 2, .024, (4, 4), (.007, .014))
    b.box(m @ T(0, 0, .012), .076, .084, .062, PLASTER, s); b.box(m @ T(0, 0, .072), .082, .090, .007, PLASTER, s)
    for i in range(7): c = m @ Vector((-.033 + i * .011, -.047, .012)); b.tube([c, c + UP * .056], [.0036, .0030], 6, PLASTER, s)
    p = [m @ Vector(v) for v in ((-.040, -.052, .068), (.040, -.052, .068), (0, -.052, .086))]; b.wall(p, PLASTER, s); pitched(b, m @ T(0, -.028, 0), .076, .048, .072, .014, METAL, shade(s, .9), PLASTER, s, .002, .002)
    c = m @ Vector((0, .002, .078)); b.tube([c, c + UP * .012, c + UP * .012, c + UP * .044, c + UP * .046, c + UP * .050], [.042, .042, .034, .034, .040, .040], 14, PLASTER, s)
    for i in range(14): a = i * 2 * math.pi / 14; q = T(*(c + Vector((math.cos(a) * .0345, math.sin(a) * .0345, .016)))) @ R(math.degrees(a)); opening(b, q, 0, 0, 0, .007, .022, 1)
    dome(b, T(*(c + UP * .050)), .036, 1.15, METAL, (.62, .66, .62, 0), 14, 5)
    return b

def stadium():
    b = Build(56); lot(b, .228, .228, (.34, .34, .33, 0)); n = 24
    def at(r, a, z): return Vector((r * math.cos(a) * 1.0, r * math.sin(a) * .82, z))
    for k in range(n):
        a, c = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
        b.wall([at(.104, a, 0), at(.104, c, 0), at(.108, c, .054), at(.108, a, .054)], METAL if k % 2 else PLASTER, CONCRETE[1]); b.wall([at(.108, a, .054), at(.108, c, .054), at(.080, c, .060), at(.080, a, .060)], METAL, PALE)
        b.wall([at(.094, a, .046), at(.094, c, .046), at(.062, c, .010), at(.062, a, .010)], PLANKS, ((.16, .26, .48, 0), (.62, .60, .56, 0), (.55, .16, .12, 0))[k // 2 % 3], .05); b.wall([at(.080, c, .060), at(.080, a, .060), at(.094, a, .046), at(.094, c, .046)][::-1], METAL, CONCRETE[2])
        b.face([Vector((0, 0, .009)), at(.063, a, .009), at(.063, c, .009)], [(.5, .5)] * 3, WHITE, (.10, .20, .06, 0))
    for s in (-1, 1): b.wall([Vector(p) for p in ((s * .036 - .001, -.030, .0098), (s * .036 + .001, -.030, .0098), (s * .036 + .001, .030, .0098), (s * .036 - .001, .030, .0098))], WHITE, PALE)
    b.wall([Vector(p) for p in ((-.001, -.030, .0098), (.001, -.030, .0098), (.001, .030, .0098), (-.001, .030, .0098))], WHITE, PALE)
    return b

# ---------------------------------------------------------------- future

def curved(b, base, floors, step, shape, frame, glass, sides=12):
    """Stacked floors of an outline that may turn and shrink; shape(t) gives radius x, radius y and turn"""
    if SIMPLE: floors, step, sides = (floors + 2) // 3, step * floors / ((floors + 2) // 3), 7
    def ring(i, z, k=1.0):
        rx, ry, turn = shape(i / floors); c, s = math.cos(turn), math.sin(turn)
        for j in range(sides + 1):
            a = 2 * math.pi * j / sides; x, y = rx * k * math.cos(a), ry * k * math.sin(a); nx, ny = math.cos(a) / rx, math.sin(a) / ry
            yield base + Vector((x * c - y * s, x * s + y * c, z)), Vector((nx * c - ny * s, nx * s + ny * c, 0)).normalized()
    for i in range(floors):
        z = i * step
        for z0, z1, i0, i1, k, cell, color in ((z, z + step * .30, i, i, 1.0, PLASTER, frame), (z + step * .30, z + step, i, i + 1, .985, METAL, glass)):
            low, high = list(ring(i0, z0, k)), list(ring(i1, z1, k))
            for j in range(sides): b.face([low[j][0], low[j + 1][0], high[j + 1][0], high[j][0]], [(j / sides, 1), ((j + 1) / sides, 1), ((j + 1) / sides, .7), (j / sides, .7)], cell, color, [low[j][1], low[j + 1][1], high[j + 1][1], high[j][1]])
    top = list(ring(floors, floors * step)); c = base + UP * floors * step
    for j in range(sides): b.face([c, top[j][0], top[j + 1][0]], [(.5, .5), (.3, .3), (.6, .3)], PLASTER, ROOFING)

def twist():
    b = Build(60); lot(b, color=(.46, .47, .46, 0)); curved(b, Vector((0, 0, .004)), 18, .0165, lambda t: (.044 * (1 - .28 * t), .033 * (1 - .28 * t), t * 1.9), PALE, GLASS[1]); return b

def shell():
    b = Build(61); lot(b, color=(.46, .47, .46, 0)); curved(b, Vector((0, 0, .004)), 14, .0165, lambda t: (.046 * math.sqrt(max(1 - (t * .93) ** 2.6, .02)), .040 * math.sqrt(max(1 - (t * .93) ** 2.6, .02)), 0), (.48, .51, .52, 0), GLASS[0]); return b

def gardens():
    """Terraces full of plants"""
    b = Build(62); lot(b, color=(.46, .47, .46, 0)); m = T(0, 0, .004)
    for i in range(6):
        w = .094 - i * .010; k = m @ T((i % 2 - .5) * .006, i * .003, i * .022); b.box(k, w, w * .9, .008, PLASTER, PALE); b.box(k @ T(0, 0, .008), w - .014, (w - .014) * .9, .014, METAL, GLASS[1], .08, top=False)
        if SIMPLE: b.box(k @ T(0, 0, .0085), w - .003, w * .9 - .003, .004, LEAVES, (.10, .17, .055, 0)); continue
        for s in (-1, 1):
            b.box(k @ T(0, s * (w * .45 - .005), .008), w * .86, .007, .006, LEAVES, (.10, .17, .055, 0)); b.box(k @ T(s * (w * .5 - .005), 0, .008), .007, w * .72, .006, LEAVES, (.12, .18, .06, 0))
    b.box(m @ T(0, .015, .132), .040, .034, .004, WHITE, LAWN); return b

def needle():
    """Observation spire over a glass concourse"""
    b = Build(63); lot(b, .228, .228, (.46, .47, .46, 0)); m = T(0, 0, .004)
    b.tube([(0, 0, .006), (0, 0, .008)], [.105, .105], 24, PLASTER, PALE); b.disc((0, 0, .0085), .105, 24, WHITE, LAWN); b.disc((0, 0, .0095), .074, 24, COBBLE, (.70, .70, .68, 0))
    dome(b, T(0, 0, .009), .062, .42, METAL, GLASS[1], 18, 5, False)
    for i in range(3):
        a = i * 2 * math.pi / 3 - math.pi / 2; o = Vector((math.cos(a), math.sin(a), 0)); b.tube([o * .066, o * .030 + UP * .110, o * .009 + UP * .250], [.011, .008, .005], 6, PLASTER, PALE)
    b.tube([(0, 0, .02), (0, 0, .25)], [.010, .007], 8, METAL, (.60, .62, .62, 0))
    curved(b, Vector((0, 0, .240)), 3, .012, lambda t: (.020 + .026 * math.sin(math.pi * (.15 + t * .75)), .020 + .026 * math.sin(math.pi * (.15 + t * .75)), 0), PALE, GLASS[0], 16)
    b.tube([(0, 0, .274), (0, 0, .300), (0, 0, .420)], [.014, .006, .0015], 8, PLASTER, PALE)
    return b

def biodome():
    b = Build(64); lot(b, .228, .228, (.46, .47, .46, 0))
    for x, y, r in ((-.034, .030, .066), (.056, -.022, .046), (-.052, -.066, .032)):
        b.tube([(x, y, .004), (x, y, .012)], [r * 1.05, r * 1.05], 16, PLASTER, PALE); dome(b, T(x, y, .012), r, .74, METAL, (.36, .52, .44, 0), 14, 5, False)
    for i in range(4):  # solar panels
        for k in range(2):
            m = T(.034 + i * .021, .050 + k * .036, .006); b.box(m, .002, .002, .010, METAL, IRON); q = m @ T(0, 0, .010) @ Matrix.Rotation(math.radians(28), 4, 'X'); b.box(q, .018, .026, .002, METAL, (.055, .085, .17, 0))
    return b

# ---------------------------------------------------------------- shared

def ground(radius, kind):
    """Streets and squares. Flat, as cities stand on level ground."""
    b = Build(70)
    if kind != 'grid':
        dirt = (.33, .26, .17, 0) if kind == 'cobble' else (.31, .235, .15, 0); b.disc((0, 0, .004), radius * 1.20, 28, DIRT, dirt)
        if kind == 'cobble': b.disc((0, 0, .006), .19, 18, COBBLE, (.50, .45, .37, 0))
        else: b.disc((0, 0, .006), .19, 18, DIRT, (.40, .31, .20, 0))
        for g in (-90, 35, 155):
            m = R(g); n = max(int((radius + .06 - .15) / .1 + .5), 1); step = (radius + .06 - .15) / n
            for i in range(n):
                x0 = .15 + i * step; q = [m @ Vector(p) for p in ((x0, -.026, .0075), (x0 + step, -.026, .0075), (x0 + step, .026, .0075), (x0, .026, .0075))]
                if kind == 'cobble': b.wall(q, COBBLE, (.48, .43, .35, 0), .15)
                else: b.wall(q, DIRT, (.42, .33, .22, 0), .4)
        return b
    b.disc((0, 0, .004), radius * 1.20, 28, DIRT, (.20, .20, .14, 0)); b.disc((0, 0, .0052), radius * 1.04, 40, PLASTER, (.175, .17, .155, 0)); asphalt, line = (.080, .079, .078, 0), (.62, .60, .52, 0); W = .0095
    n = int(radius / .12) + 1
    for i in range(-n, n + 1):
        x = i * .12; reach = radius ** 2 - x * x
        if reach <= .01: continue
        reach = math.sqrt(reach)
        for m in (Matrix.Identity(4), R(90)):
            for lo, hi in (((-reach, -.115), (.115, reach)) if i == 0 else ((-reach, reach),)):
                k = max(round((hi - lo) / .12), 1)
                for j in range(k):
                    y0, y1 = lo + (hi - lo) * j / k, lo + (hi - lo) * (j + 1) / k; z = .0070 if m[0][0] == 1 else .0074
                    b.wall([m @ Vector(p) for p in ((x - W, y0, z), (x + W, y0, z), (x + W, y1, z), (x - W, y1, z))], PLASTER, asphalt)
                    if i % 2 == 0: b.wall([m @ Vector(p) for p in ((x - .0008, y0 + .03, z + .0008), (x + .0008, y0 + .03, z + .0008), (x + .0008, y1 - .03, z + .0008), (x - .0008, y1 - .03, z + .0008))], WHITE, line)
    return b

def walls(radius, n):
    b = Build(12); gates = [math.radians(a) for a in (-90, 35, 155)]
    def ring(k): return Vector((math.cos(2 * math.pi * k / n), math.sin(2 * math.pi * k / n), 0)) * radius
    def near(angle, width): return any(abs((angle - g + math.pi) % (2 * math.pi) - math.pi) < width for g in gates)
    for k in range(n):
        p, q = ring(k), ring(k + 1); mid = (p + q) / 2; angle = math.atan2(mid.y, mid.x); length = (q - p).length; m = Matrix.Translation(mid) @ Matrix.Rotation(angle + math.pi / 2, 4, 'Z')
        if not near(angle, math.pi / n):
            b.box(m @ T(0, 0, -.015), length + .006, .022, .085, STONE, STONE_COLOR, .16)
            for i in range(5): b.box(m @ T((i / 4 - .5) * length * .86, -.008, .070), .014, .007, .011, STONE, STONE_COLOR)
        if k % 2 == 0 and not near(2 * math.pi * k / n, .07 / radius):
            b.tube([p - UP * .015, p + UP * .098, p + UP * .100, p + UP * .112], [.027, .025, .030, .030], 9, STONE, STONE_COLOR); b.cone(p + UP * .112, .035, .046, 9, TILES, opaque(b.rnd.choice(CLAY)))
    for g in gates:
        k = R(math.degrees(g))
        for s in (-1, 1):
            m = k @ T(radius, s * .048, -.015); b.box(m, .050, .042, .130, MASONRY, STONE_COLOR)
            for x in (-1, 1):
                for y in (-1, 1): b.box(m @ T(x * .018, y * .015, .130), .012, .010, .012, MASONRY, STONE_COLOR)
        b.box(k @ T(radius, 0, .058), .036, .058, .034, MASONRY, STONE_COLOR)
    b.occlude(.78, .13, 32); return b

def bastions(radius, n):
    """Low earth walls faced with stone, against cannons"""
    b = Build(13); gates = (-90, 35, 155); s = (.47, .44, .38, 0); top = (.070, .105, .030, 0)
    def off(angle): return min(abs((angle - g + 180) % 360 - 180) for g in gates)
    for k in range(n):
        a = 360 * (k + .5) / n; length = 2 * radius * math.sin(math.pi / n)
        if off(a) > 180 / n: m = R(a + 90) @ T(0, -radius, -.015); b.box(m, length + .010, .050, .057, STONE, s, .16, .985, False); b.box(m @ T(0, 0, .057), length + .010, .034, .003, WHITE, top)
        c = 360 * k / n
        if k % 3 == 0 and off(c) > 30 / radius * .13:  # pointed
            p = [R(c) @ T(radius, 0, 0) @ Vector((x, y, 0)) for x, y in ((-.034, -.058), (.012, -.052), (.052, 0), (.012, .052), (-.034, .058))]
            for i in range(5): j = (i + 1) % 5; b.wall([p[i] - UP * .015, p[j] - UP * .015, p[j] * .992 + UP * .050, p[i] * .992 + UP * .050], STONE, s, .16)
            b.face([q * .992 + UP * .050 for q in p], [(.5, .5)] * 5, WHITE, top)
            g = R(c) @ T(radius, 0, .050); b.box(g @ T(-.012, 0, 0), .024, .020, .010, MASONRY, s); b.tube([g @ Vector((0, 0, .008)), g @ Vector((.030, 0, .010))], [.004, .003], 6, METAL, IRON)
    for g in gates:
        for y in (-1, 1): b.box(R(g) @ T(radius, y * .046, -.015), .060, .040, .078, MASONRY, s); b.box(R(g) @ T(radius, y * .046, .063), .066, .046, .006, MASONRY, shade(s, 1.15))
    b.occlude(.78, .13, 32); return b

def jetty():
    """Wooden landing stage, shore at y = 0 and water level at z = 0"""
    b = Build(80); wood = (.46, .36, .25, 0)
    def deck(x0, x1, y0, y1):
        b.box(T((x0 + x1) / 2, (y0 + y1) / 2, .026), x1 - x0, y1 - y0, .006, PLANKS, wood, .12)
        for x in (x0 + .006, x1 - .006):
            for i in range(max(int((y1 - y0) / .06), 1) + 1): b.box(T(x, y0 + .006 + i * (y1 - y0 - .012) / max(int((y1 - y0) / .06), 1), -.08), .008, .008, .118, BARK, BEAM)
    deck(-.024, .024, -.270, .070); deck(-.120, -.024, -.200, -.160); deck(.024, .130, -.110, -.070)
    for x, y in ((.09, -.082), (.070, -.094), (-.10, -.176)): b.box(T(x, y, .032) @ R(b.rnd.uniform(0, 40)), .014, .014, .012, PLANKS, STRAW[1])
    for x, y in ((-.05, -.188), (.112, -.095)): b.tube([(x, y, .032), (x, y, .046)], [.007, .007], 8, PLANKS, BEAM); b.disc((x, y, .046), .007, 8, PLANKS, BEAM)
    b.occlude(.6, .08, 24); return b

def quay():
    """Concrete quay with a crane and containers"""
    b = Build(81); c = CONCRETE[1]; b.box(T(0, -.075, -.10), .300, .230, .135, COBBLE, (.40, .39, .365, 0), .2); b.box(T(.098, -.215, -.10), .060, .060, .1352, COBBLE, (.40, .39, .365, 0), .2)
    for i in range(6): b.box(T(-.135 + i * .054, -.192, .004), .010, .006, .020, WHITE, IRON)
    for x, y, n, h in ((-.105, -.02, 3, 2), (.045, -.01, 2, 1), (.105, -.02, 3, 2)):
        for i in range(n):
            for k in range(1 + (i + h) % (h + 1)): b.box(T(x, y - .032 + i * .020, .035 + k * .016), .046, .017, .015, METAL, b.rnd.choice([(.46, .16, .10, 0), (.13, .25, .38, 0), (.52, .42, .20, 0), (.30, .34, .32, 0)]), .06)
    steel = (.62, .30, .10, 0)
    for x in (-1, 1):
        for y in (-.105, -.165): b.box(T(-.02 + x * .022, y, .035), .005, .005, .090, METAL, steel)
        b.box(T(-.02 + x * .022, -.135, .122), .005, .066, .005, METAL, steel)
    b.box(T(-.02, -.170, .125), .012, .190, .007, METAL, steel); b.box(T(-.02, -.130, .125), .049, .012, .006, METAL, steel); b.box(T(-.02, -.110, .132), .024, .024, .014, METAL, steel); b.box(T(-.02, -.225, .070), .002, .002, .056, WHITE, IRON); b.box(T(-.02, -.225, .062), .010, .040, .010, METAL, (.13, .25, .38, 0))
    b.occlude(.6, .10, 24); return b

def warehouse(modern):
    b = Build(82); c = (.50, .38, .26, 0) if not modern else (.58, .60, .60, 0)
    b.box(T(0, 0, -.02), .064, .104, .060, PLANKS if not modern else METAL, c, .12, top=False); pitched(b, Matrix.Identity(4), .064, .104, .040, .022, TILES if not modern else METAL, opaque(CLAY[3]) if not modern else (.44, .46, .47, 0), PLANKS if not modern else METAL, c)
    opening(b, Matrix.Identity(4), 0, -.052, 0, .026, .028, -2)
    return b

def park():
    b = Build(83); lot(b); b.box(T(0, 0, .0045), .098, .098, .002, WHITE, LAWN); b.disc((0, 0, .0070), .024, 12, COBBLE, (.62, .58, .50, 0))
    for a in range(4): b.wall([R(a * 90 + 45) @ Vector(p) for p in ((.02, -.004, .0069), (.066, -.004, .0069), (.066, .004, .0069), (.02, .004, .0069))], COBBLE, (.62, .58, .50, 0))
    b.tube([(0, 0, .006), (0, 0, .012), (0, 0, .012), (0, 0, .022)], [.012, .012, .004, .003], 8, MASONRY, MARBLE); return b

def made(make, *args, seed=None):
    b = Build(seed) if seed is not None else None
    if b: make(b, *args)
    else: b = make(*args)
    b.occlude(.85, .12, 40); return b

def single_house(seed):
    b = Build(seed); house(b, Matrix.Identity(4), seed % 2); b.occlude(.9, .13, 48); return b

def everything():
    I = Matrix.Identity(4)
    return dict(        hut=made(hut_pair), long_hut=made(long_hut), mud_house=made(mud_house), raised_store=made(raised_store), great_hall=made(great_hall), palisade0=palisade(.455, 128), palisade1=palisade(.575, 164),
        house0=single_house(200), house1=single_house(201), house2=single_house(202), temple=made(temple, I, seed=1), amphitheatre=made(amphitheatre, I, seed=2),
        timbered0=made(timbered, 10, .044, .072, .026, .024), timbered1=made(timbered, 11, .040, .056, .024, .024, 2), timbered2=made(timbered, 14, .052, .080, .028, .026, 1, opaque(CLAY[3])), church=made(church), keep=made(keep),
        townhouse0=made(townhouse, 32, .056, .078, 3, PASTEL[0], True), townhouse1=made(townhouse, 33, .050, .072, 3, PASTEL[1], False), townhouse2=made(townhouse, 34, .062, .070, 2, PASTEL[2], True), townhouse3=made(townhouse, 35, .052, .064, 4, PASTEL[3], True), duomo=made(duomo), loggia=made(loggia),
        terrace0=made(terrace, 40, 3, BRICK[0]), terrace1=made(terrace, 44, 4, BRICK[1]), tenement=made(tenement), factory=made(factory), town_hall=made(town_hall),
        apartments=made(apartments), office=made(office), deco=made(deco), slab=made(slab), bungalow0=made(bungalow, 57), bungalow1=made(bungalow, 58), capitol=made(capitol), stadium=made(stadium),
        twist=made(twist), shell=made(shell), gardens=made(gardens), villa=made(bungalow, 59, True), needle=made(needle), biodome=made(biodome),
        ground_dirt0=ground(.455, 'dirt'), ground_dirt1=ground(.575, 'dirt'), ground_cobble0=ground(.455, 'cobble'), ground_cobble1=ground(.575, 'cobble'), ground_grid0=ground(.40, 'grid'), ground_grid1=ground(.64, 'grid'),
        walls0=walls(.455, 20), walls1=walls(.575, 24), bastions0=bastions(.455, 18), bastions1=bastions(.575, 24), jetty=jetty(), quay=quay(), warehouse0=made(warehouse, False), warehouse1=made(warehouse, True), park=made(park))

if __name__ == '__main__':
    models = [(f'{name}_lod0', b) for name, b in everything().items()]
    SIMPLE = True
    models += [(f'{name}_lod1', b) for name, b in everything().items()]
    export('city', models)
