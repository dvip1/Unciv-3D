"""Generates resources/models3d/world_wonders.glb: blender --background --factory-startup --python make_wonders.py [names]

World wonders, which stand at the edge of the city that has built them. They are original designs, simplified to what makes each recognizable from above:
all fit into a circle of radius .135 and are as tall as looks right next to houses, not to scale. Conventions as in make_cities.py; fronts face -y.
"""
import math, os, sys
sys.path.append(os.path.dirname(os.path.abspath(__file__)))
import make_cities
from make_cities import *

I = Matrix.Identity(4)
SAND, LIME, OCHRE = (.76, .62, .40, 0), (.80, .73, .58, 0), (.70, .50, .30, 0)
WHITEWASH, GREY, DARK_GREY = (.86, .85, .81, 0), (.50, .49, .46, 0), (.30, .30, .29, 0)
GOLD, BRONZE, VERDIGRIS = (.78, .56, .18, 0), (.42, .28, .13, 0), (.30, .47, .39, 0)
RED_WALL, YELLOW_TILE, RED_ROOF = (.50, .14, .09, 0), (.72, .48, .12, 0), (.55, .20, .12, 0)
RED_SAND = (.62, .32, .20, 0)
WATER = (.045, .095, .115, 0)

def tilt(degrees, axis='X'): return Matrix.Rotation(math.radians(degrees), 4, axis)
def turned(n, start=0.0): return [start + 360 * i / n for i in range(n)]

def beam(b, p, q, r, cell, color, end=None):
    p, q = Vector(p), Vector(q); n = (q - p).length
    m = Matrix.Translation(p) @ (q - p).to_track_quat('Z', 'Y').to_matrix().to_4x4(); b.box(m, 2 * r, 2 * r, n, cell, color, .22, (end or r) / r)

def drum(b, m, r0, r1, h, cell, color, sides=12, top=True):
    c = [m @ Vector((0, 0, z)) for z in (0, h)]; b.tube(c, [r0, r1], sides, cell, color)
    if top: b.disc(c[1], r1, max(sides // 2, 5) if make_cities.SIMPLE and sides > 5 else sides, cell, color)

def lathe(b, m, profile, sides, cell, color): b.tube([m @ Vector((0, 0, z)) for r, z in profile], [r for r, z in profile], sides, cell, color)
def row(b, m, n, length, h, r=.004, color=MARBLE):
    for i in range(n): c = m @ Vector(((i / (n - 1) - .5) * length, 0, 0)); b.tube([c, c + UP * h * .08, c + UP * h * .08, c + UP * h], [r * 1.3, r * 1.3, r, r * .85], 6, PLASTER, color)
def around(b, m, nx, ny, w, d, h, r=.004, color=MARBLE):
    for s in (-1, 1): row(b, m @ T(0, s * d / 2, 0), nx, w, h, r, color); row(b, m @ T(s * w / 2, 0, 0) @ R(90), ny, d, h, r, color)
def steps(b, m, w, d, n, h, cell, color, inset=.010):
    for i in range(n): b.box(m @ T(0, 0, i * h), w - 2 * i * inset, d - 2 * i * inset, h, cell, color)
    return m @ T(0, 0, n * h)
def arch(b, m, x, y, z, w, h, facing, color=WINDOW):
    """Opening with a round top"""
    if make_cities.SIMPLE and w * h < .0006: return
    o = .0014 * (1 if facing > 0 else -1); pts = [(-w / 2, 0), (w / 2, 0), (w / 2, h - w / 2)] + [(w / 2 * math.cos(a), h - w / 2 + w / 2 * math.sin(a)) for a in (math.pi * k / 4 for k in range(1, 4))] + [(-w / 2, h - w / 2)]
    if abs(facing) == 2: q = [(x - u * (1 if facing > 0 else -1), y + o, z + v) for u, v in pts]
    else: q = [(x + o, y + u * (1 if facing > 0 else -1), z + v) for u, v in pts]
    b.face([m @ Vector(p) for p in q], [(.5 + u / w * .9, 1 - v / h * .9) for u, v in pts], PLANKS, color)
def merlons(b, m, w, d, cell, color, step=.013, size=.006):
    if make_cities.SIMPLE: return
    for s in (-1, 1):
        for n, length, k in ((max(int(w / step), 1), w, 0), (max(int(d / step), 1), d, 1)):
            for i in range(n + 1):
                t = (i / n - .5) * length; b.box(m @ (T(t, s * d / 2, 0) if k == 0 else T(s * w / 2, t, 0)), size, size, size, cell, color)
def curved_roof(b, m, w, d, rise, color, over=.014, edge=TILES):
    """East Asian: hipped, with a concave slope and raised corners"""
    rings = [(1.0, 0, .006), (.72, .28, .0), (.42, .62, 0), (.16, 1.0, 0)]
    def ring(k):
        f, z, lift = rings[k]; x, y = (w / 2 + over) * f, (d / 2 + over) * f
        if d > w: y = max(y, (d - w) / 2 * .9 * (1 if k == 3 else 0))
        if w > d: x = max(x, (w - d) / 2 * .9 * (1 if k == 3 else 0))
        return [Vector((-x, -y, z * rise + lift)), Vector((0, -y, z * rise)), Vector((x, -y, z * rise + lift)), Vector((x, 0, z * rise)), Vector((x, y, z * rise + lift)), Vector((0, y, z * rise)), Vector((-x, y, z * rise + lift)), Vector((-x, 0, z * rise))]
    for k in range(3):
        a, c = ring(k), ring(k + 1)
        for i in range(8): j = (i + 1) % 8; b.wall([m @ v for v in (a[i], a[j], c[j], c[i])], edge, color, .15)
    a = ring(0); b.wall([m @ (a[i] - UP * .001) for i in (0, 6, 4, 2)], PLANKS, shade(color, .4))
    b.wall([m @ v for v in (ring(3)[0], ring(3)[2], ring(3)[4], ring(3)[6])], edge, shade(color, .8)); L = max(abs(ring(3)[0].x), abs(ring(3)[0].y)) * 2
    b.box(m @ T(0, 0, rise - .001), L if w >= d else .005, L if d > w else .005, .006, edge, shade(color, .75))
def tree(b, x, y, z=0.0, r=.012, color=(.07, .12, .035, 0)):
    b.tube([(x, y, z - .004), (x, y, z + r)], [.002, .002], 5, BARK, BEAM); b.tube([(x, y, z + r * .7), (x, y, z + r * 1.3), (x, y, z + r * 2.1), (x, y, z + r * 2.6)], [r * .5, r, r * .75, .0005], 7, WHITE, color)
def figure(b, m, h, cell, color, arms=(20, 20), robe=True):
    """Statue, facing -y. arms: how far to lift the left and right one, in degrees"""
    f = h / 1.8
    p = lambda x, y, z: m @ Vector((x * f, y * f, z * f))
    if robe: b.tube([p(0, 0, 0), p(0, 0, .5), p(0, 0, 1.0), p(0, 0, 1.45), p(0, 0, 1.52)], [.30 * f, .24 * f, .19 * f, .24 * f, .08 * f], 8, cell, color)
    else:
        for s in (-1, 1): b.tube([p(s * .20, 0, 0), p(s * .16, 0, .45), p(s * .11, 0, .90)], [.09 * f, .10 * f, .13 * f], 6, cell, color)
        b.tube([p(0, 0, .80), p(0, 0, 1.05), p(0, 0, 1.42), p(0, 0, 1.52)], [.20 * f, .17 * f, .25 * f, .08 * f], 8, cell, color)
    b.tube([p(0, 0, 1.50), p(0, 0, 1.58), p(0, 0, 1.70), p(0, 0, 1.80)], [.06 * f, .11 * f, .12 * f, .03 * f], 7, cell, color)
    ends = []
    for s, a in zip((-1, 1), arms):
        t = math.radians(a - 90); e = p(s * (.24 + .62 * math.cos(t)), -.05, 1.38 + .62 * math.sin(t)); beam(b, p(s * .22, 0, 1.38), e, .075 * f, cell, color, .05 * f); ends.append(e)
    return ends

# ---------------------------------------------------------------- ancient

def pyramids():
    b = Build(1); b.box(T(0, 0, -.02), .25, .25, .022, DIRT, SAND)
    for x, y, w in ((.028, .035, .135), (-.066, -.030, .092), (-.020, -.088, .050)):
        m = T(x, y, .002); n = 11 if w > .1 else 8 if w > .07 else 5
        if make_cities.SIMPLE: n //= 2
        for i in range(n): f = 1 - i / n; b.box(m @ T(0, 0, i * w * .66 / n), w * f, w * f, w * .66 / n, MASONRY, shade(SAND, .92 + .16 * (i % 2)), .12)
        if w > .1: b.box(m @ T(0, 0, w * .66 * .80), w * .21, w * .21, w * .66 * .21, PLASTER, WHITEWASH, .22, .02, False)
    m = T(.082, -.086, .002) @ R(-20); s = shade(SAND, .95)  # a guardian
    b.box(m @ T(0, .012, 0), .022, .050, .017, ROCK, s); b.box(m @ T(0, -.020, 0), .020, .034, .008, ROCK, s); b.box(m @ T(0, -.008, .015), .018, .016, .020, ROCK, s, .22, .7)
    return b

def stonehenge():
    b = Build(2); b.disc((0, 0, .002), .125, 24, WHITE, LAWN); n = 16
    for i, a in enumerate(turned(n)):
        if i in (3, 4, 9, 13): continue
        q = R(a) @ T(.098, 0, -.005); b.box(q, .013, .022, .062, ROCK, shade(GREY, b.rnd.uniform(.85, 1.15)), .22, .88)
        if i not in (2, 8, 12): b.box(R(a + 180 / n) @ T(.096, 0, .057), .014, .046, .011, ROCK, GREY)
    for a in (-10, 50, 130, 190):
        q = R(a) @ T(.050, 0, -.005)
        for s in (-1, 1): b.box(q @ T(0, s * .014, 0), .014, .017, .078, ROCK, shade(GREY, .95), .22, .88)
        b.box(q @ T(0, 0, .073), .016, .050, .012, ROCK, GREY)
    b.box(T(.02, -.03, 0) @ R(35), .014, .055, .012, ROCK, GREY); b.box(T(-.062, -.106, 0) @ R(70), .013, .050, .012, ROCK, GREY)
    return b

def temple_front(b, m, w, d, h, nx, ny, roof, color=MARBLE, cella=(.86, .78, .66, 0), r=.0045, rise=.028):
    m = steps(b, m, w + .034, d + .034, 3, .006, MASONRY, color, .006); b.box(m, w * .60, d * .70, h, PLASTER, cella); around(b, m, nx, ny, w - .010, d - .010, h, r, color)
    b.box(m @ T(0, 0, h), w, d, .008, MASONRY, color); pitched(b, m @ T(0, 0, h + .008), w, d, 0, rise, TILES, roof, PLASTER, color, .005, .004); opening(b, m, 0, -d * .35, 0, .018, h * .7, -2, (.10, .06, .035, 0)); return m

def artemis():
    b = Build(3); temple_front(b, I, .150, .200, .078, 8, 11, (.52, .50, .46, 0), rise=.034); m = T(0, 0, .018)
    row(b, m @ T(0, -.080, 0), 8, .140, .078, .0045); return b

def great_library():
    b = Build(4); b.box(T(0, 0, -.02), .23, .21, .024, COBBLE, LIME); m = T(0, 0, .004)
    b.box(m @ T(0, .045, 0), .200, .080, .062, MASONRY, LIME, top=False); pitched(b, m @ T(0, .045, 0) @ R(90), .080, .200, .062, .024, TILES, RED_ROOF, MASONRY, LIME)
    for s in (-1, 1): b.box(m @ T(s * .082, -.035, 0), .040, .100, .040, MASONRY, LIME, top=False); pitched(b, m @ T(s * .082, -.035, 0), .040, .100, .040, .014, TILES, RED_ROOF, MASONRY, LIME); row(b, m @ T(s * .058, -.035, 0) @ R(90), 6, .090, .036, .003)
    row(b, m @ T(0, -.012, 0), 8, .105, .050, .004); b.box(m @ T(0, -.010, .050), .112, .014, .006, MASONRY, MARBLE)
    drum(b, m @ T(0, .045, .070), .034, .034, .022, MASONRY, LIME, 14); dome(b, m @ T(0, .045, .092), .033, .8, METAL, VERDIGRIS, 14, 4); figure(b, m @ T(0, -.060, 0) , .030, METAL, BRONZE); b.box(m @ T(0, -.060, 0), .016, .016, .006, MASONRY, MARBLE)
    return b

def mausoleum():
    b = Build(5); steps(b, T(0, 0, -.01), .190, .160, 3, .010, MASONRY, LIME, .008); m = T(0, 0, .020); b.box(m, .120, .094, .064, MASONRY, WHITEWASH); b.box(m @ T(0, 0, .064), .128, .102, .006, MASONRY, MARBLE)
    n = m @ T(0, 0, .070); b.box(n, .076, .052, .048, PLASTER, (.70, .60, .48, 0)); around(b, n, 8, 6, .108, .082, .048, .0038); b.box(n @ T(0, 0, .048), .122, .096, .007, MASONRY, MARBLE)
    steps(b, n @ T(0, 0, .055), .112, .086, 7, .0062, MASONRY, WHITEWASH, .0052); q = n @ T(0, 0, .098); b.box(q, .032, .018, .008, MASONRY, MARBLE)
    for s in (-1, 1): b.box(q @ T(s * .007, 0, .008), .005, .022, .012, METAL, GOLD); figure(b, m @ T(s * .070, -.058, -.004), .026, MASONRY, MARBLE)
    figure(b, q @ T(0, .006, .008), .018, METAL, GOLD); return b

def zeus():
    b = Build(6); m = steps(b, T(0, 0, -.004), .190, .200, 3, .007, MASONRY, LIME, .007)
    around(b, m, 7, 8, .150, .160, .086, .005)
    for s in (-1, 1): b.box(m @ T(s * .075, 0, .086), .014, .176, .010, MASONRY, MARBLE); b.box(m @ T(0, s * .081, .086), .150, .014, .010, MASONRY, MARBLE)
    t = m @ T(0, .034, 0); b.box(t, .064, .054, .018, MASONRY, (.35, .28, .24, 0)); b.box(t @ T(0, .008, .018), .044, .036, .034, PLANKS, GOLD); b.box(t @ T(0, .024, .018), .046, .006, .085, PLANKS, GOLD)
    ivory = (.80, .70, .52, 0); b.box(t @ T(0, -.014, .018), .028, .018, .032, CLOTH, GOLD, .22, .85); b.box(t @ T(0, -.002, .046), .032, .034, .010, CLOTH, GOLD)
    b.tube([t @ Vector((0, .006, z)) for z in (.050, .068, .086, .092)], [.013, .012, .016, .005], 8, PLASTER, ivory); b.tube([t @ Vector((0, .004, z)) for z in (.090, .096, .104, .111)], [.004, .0075, .008, .003], 8, PLASTER, ivory)
    beam(b, t @ Vector((-.016, .004, .084)), t @ Vector((-.031, -.012, .070)), .0045, PLASTER, ivory); beam(b, t @ Vector((.016, .004, .084)), t @ Vector((.030, -.014, .092)), .0045, PLASTER, ivory); beam(b, t @ Vector((.030, -.015, .012)), t @ Vector((.030, -.015, .132)), .0018, METAL, GOLD)
    return b

def lighthouse():
    b = Build(7); s = LIME; b.box(T(0, 0, -.03), .170, .170, .042, MASONRY, shade(s, .9), .22, .97); merlons(b, T(0, 0, .012), .160, .160, MASONRY, s); m = T(0, 0, .012)
    b.box(m, .066, .066, .135, MASONRY, s, .22, .86); b.box(m @ T(0, 0, .135), .064, .064, .006, MASONRY, s); merlons(b, m @ T(0, 0, .141), .058, .058, MASONRY, s, .014, .005)
    lathe(b, m @ R(22.5), [(.023, .138), (.020, .205), (.024, .206), (.024, .211)], 8, MASONRY, WHITEWASH); lathe(b, m, [(.0135, .208), (.012, .245), (.0155, .246), (.0155, .250)], 10, MASONRY, WHITEWASH)
    for a in turned(6): c = R(a) @ Vector((.010, 0, 0)) + Vector((0, 0, .262)); b.tube([c, c + UP * .018], [.0016, .0016], 5, PLASTER, MARBLE)
    b.cone((0, 0, .280), .0145, .016, 10, METAL, VERDIGRIS); b.tube([(0, 0, .262), (0, 0, .268), (0, 0, .277)], [.004, .006, .001], 7, WHITE, (.95, .55, .18, 0))
    for z in range(5):
        for k in (-1, 1): opening(b, m, 0, k * (.0325 - z * .0010), .018 + z * .023, .007, .012, 2 * k); opening(b, m, k * (.0325 - z * .0010), 0, .018 + z * .023, .007, .012, k)
    b.box(T(0, -.076, .012), .020, .030, .030, MASONRY, s); arch(b, T(0, -.091, .012), 0, 0, -.018, .014, .036, -2); return b

def hanging_gardens():
    b = Build(8); s = (.70, .52, .35, 0); b.box(T(0, 0, -.02), .240, .220, .024, COBBLE, SAND); n = 5
    for i in range(n):
        w, d = .220 - i * .040, .200 - i * .036; m = T(0, .012 * i * .8, .004 + i * .026); b.box(m, w, d, .026, MASONRY, shade(s, 1 + .04 * i))
        for k in range(int(w / .026)): arch(b, m, (k + .5 - int(w / .026) / 2) * .026, -d / 2, .002, .014, .020, -2)
        for k in range(int(d / .028)):
            for q in (-1, 1): arch(b, m, q * w / 2, (k + .5 - int(d / .028) / 2) * .028, .002, .014, .020, q)
        g = m @ T(0, 0, .026)
        for q in (-1, 1): b.box(g @ T(q * (w / 2 - .008), 0, 0), .015, d, .006, WHITE, LAWN)
        b.box(g @ T(0, -d / 2 + .008, 0), w - .03, .015, .006, WHITE, LAWN)
        for k in range(9 - i):
            t = (k + .5) / (9 - i) - .5; p = g @ Vector((t * w, -d / 2 + .008, 0)); tree(b, p.x + b.rnd.uniform(-.004, .004), p.y, p.z, b.rnd.uniform(.007, .012), b.rnd.choice([(.07, .12, .035, 0), (.10, .15, .04, 0), (.055, .10, .04, 0)]))
            q = b.rnd.choice((-1, 1)); p = g @ Vector((q * (w / 2 - .008), t * d, 0)); tree(b, p.x, p.y, p.z, b.rnd.uniform(.007, .012))
            b.box(m @ T(t * w + .006, -d / 2 - .0015, .008 + b.rnd.uniform(0, .008)), .010, .003, .018, WHITE, (.09, .15, .045, 0))
        b.wall([m @ Vector(p) for p in ((-.012, -d / 2 - .022, 0), (.012, -d / 2 - .022, 0), (.012, -d / 2 + .002, .026), (-.012, -d / 2 + .002, .026))], COBBLE, LIME)
    b.box(T(0, .012 * 4 * .8, .134), .036, .034, .018, MASONRY, s); tree(b, 0, .035, .150, .015); return b

def soldier(b, x, y, color):
    b.tube([(x, y, .010), (x, y, .020), (x, y, .029)], [.0040, .0030, .0036], 5, DIRT, color); b.tube([(x, y, .029), (x, y, .032), (x, y, .036)], [.0014, .0021, .0005], 5, DIRT, shade(color, 1.1))

def terracotta_army():
    b = Build(9); b.box(T(0, 0, -.02), .250, .220, .030, DIRT, (.52, .36, .22, 0)); clay = (.56, .38, .26, 0)
    for i in range(5):
        x = (i - 2) * .044; b.box(T(x, .004, .0102), .030, .186, .0006, DIRT, (.36, .25, .16, 0)); b.box(T(x + .022, .004, .010), .010, .186, .012, DIRT, (.58, .42, .27, 0))
        for k in range(11):
            for s in (-1, 1): b.box(T(x + s * .0065, -.080 + k * .0165, .010), .007, .006, .023, DIRT, shade(clay, b.rnd.uniform(.85, 1.15)), .22, .6, False) if make_cities.SIMPLE else soldier(b, x + s * .0065, -.080 + k * .0165, shade(clay, b.rnd.uniform(.85, 1.15)))
    b.box(T(-.022, .004, .010), .010, .186, .012, DIRT, (.58, .42, .27, 0))
    for y in (.106,): b.box(T(0, y, .010), .250, .012, .030, MASONRY, GREY); curved_roof(b, T(0, y, .040), .250, .012, .016, DARK_GREY, .008)
    return b

def oracle():
    b = Build(10); steps(b, T(0, 0, -.01), .230, .230, 2, .010, ROCK, GREY, .012); m = T(0, 0, .010)
    for i, z in enumerate((.007, .014, .021)): drum(b, m, .086 - i * .008, .086 - i * .008, z, MASONRY, MARBLE, 22)
    for i, a in enumerate(turned(16)): c = m @ (R(a) @ Vector((.060, 0, .021))); b.tube([c, c + UP * .056], [.0045, .0038], 6, PLASTER, MARBLE)
    drum(b, m @ T(0, 0, .021), .038, .038, .062, MASONRY, LIME, 16); lathe(b, m, [(.066, .077), (.066, .086)], 20, MASONRY, MARBLE); b.cone(m @ Vector((0, 0, .086)), .067, .030, 20, TILES, RED_ROOF)
    arch(b, m, 0, -.038, .021, .014, .038, -2); 
    for s in (-1, 1): b.tube([m @ Vector((s * .024, -.096, z)) for z in (0, .012, .016, .022)], [.002, .002, .008, .008], 6, METAL, BRONZE); tree(b, s * .095, .070, .008, .015, (.10, .13, .06, 0))
    return b

# ---------------------------------------------------------------- classical, medieval

def petra():
    b = Build(11); s = (.66, .38, .26, 0); front = (.74, .47, .33, 0)
    def rock(k, z): a = 2 * math.pi * k / 18; r = .125 * (1 - .30 * z) * (1 + .14 * math.sin(k * 2.4 + z * 3) + .07 * math.sin(k * 5.1)); return Vector((r * math.cos(a), max(r * math.sin(a) * .92, -.055) + .015, z * .185 - .02))
    zs = (0, .30, .55, .80, .97)
    for i in range(len(zs) - 1):
        for k in range(18): b.wall([rock(k, zs[i]), rock(k + 1, zs[i]), rock(k + 1, zs[i + 1]), rock(k, zs[i + 1])], ROCK, shade(s, .92 + .12 * (i % 2)))
    top = [rock(k, .97) for k in range(18)]; c = sum(top, Vector()) / 18 + UP * .012
    for k in range(18): b.wall([top[k], top[(k + 1) % 18], c], ROCK, shade(s, 1.05))
    m = T(0, -.047, -.004); b.box(m @ T(0, 0, 0), .096, .014, .150, PLASTER, shade(front, .82)); f = m @ T(0, -.013, 0); b.box(f, .110, .020, .008, MASONRY, front)
    row(b, f @ T(0, 0, .008), 6, .084, .054, .0048, front); b.box(f @ T(0, 0, .062), .098, .014, .008, PLASTER, front); b.wall([f @ Vector(p) for p in ((-.030, -.008, .070), (.030, -.008, .070), (0, -.008, .086))], PLASTER, front); arch(b, f, 0, .005, .008, .018, .044, -2, (.06, .035, .03, 0))
    for x in (-.036, .036): row(b, f @ T(x, 0, .072), 2, .016, .038, .0038, front); b.box(f @ T(x, 0, .110), .026, .014, .006, PLASTER, front); b.wall([f @ Vector(p) for p in ((x - .013, -.007, .116), (x + .013, -.007, .116), (x, -.007, .128))], PLASTER, front)
    lathe(b, f @ T(0, .002, .072), [(.014, 0), (.014, .040), (.018, .041), (.018, .046), (.003, .066), (.005, .070), (.001, .078)], 10, PLASTER, front); return b

def great_wall():
    b = Build(12); s = (.60, .54, .44, 0); pts = [(-.125, -.030), (-.055, .028), (.030, -.012), (.120, .040)]; tops = (.050, .062, .056, .066)
    def towers(x, y, h, a): m = T(x, y, -.02) @ R(a); b.box(m, .044, .044, h + .042, MASONRY, s, .22, .94); merlons(b, m @ T(0, 0, h + .042), .038, .038, MASONRY, s, .012, .006); [arch(b, m, k * .0212, 0, h + .012, .008, .014, k) for k in (-1, 1)]; [arch(b, m, q * .010, k * .0212, h + .012, .008, .014, 2 * k) for k in (-1, 1) for q in (-1, 1)]
    for i in range(3):
        (x0, y0), (x1, y1) = pts[i], pts[i + 1]; a = math.degrees(math.atan2(y1 - y0, x1 - x0)); n = math.hypot(x1 - x0, y1 - y0); k = 6
        for j in range(k):
            t = (j + .5) / k; h = tops[i] + (tops[i + 1] - tops[i]) * t; m = T(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, -.02) @ R(a); b.box(m, n / k + .001, .026, h, MASONRY, s, .22, 1)
            for e in (-1, 1): b.box(m @ T(0, e * .0115, h), n / k * .62, .003, .008, MASONRY, s)
    for (x, y), h, a in zip(pts[:3], tops, (40, 0, 5)): towers(x, y, h, a)
    towers(.112, .036, tops[3], 27); m = T(-.055, .028, tops[1] + .022); curved_roof(b, m, .030, .036, .016, DARK_GREY, .008); b.box(m @ T(0, 0, -.014), .026, .030, .014, PLANKS, RED_WALL); return b

def colossus():
    b = Build(13); steps(b, T(0, 0, -.03), .130, .130, 3, .018, MASONRY, LIME, .010); m = T(0, 0, .024)
    for s in (-1, 1): b.box(T(s * .024, 0, .024), .030, .036, .018, MASONRY, MARBLE)
    hands = figure(b, m @ T(0, 0, .018), .215, METAL, BRONZE, (172, 24), False); f = .215 / 1.8
    h = m @ T(0, 0, .018 + 1.76 * f)
    for a in turned(9): q = R(a) @ Vector((.010, 0, 0)); beam(b, h @ q, h @ (q * 2.3 + UP * .006), .0014, METAL, GOLD, .0004)
    b.tube([hands[0], hands[0] + UP * .012, hands[0] + UP * .013, hands[0] + UP * .020], [.003, .008, .009, .007], 8, METAL, GOLD); b.tube([hands[0] + UP * .018, hands[0] + UP * .026, hands[0] + UP * .038], [.006, .007, .0005], 7, WHITE, (.95, .52, .16, 0))
    b.box(m @ T(0, .014, .018 + 1.0 * f), .050, .010, .052, CLOTH, shade(BRONZE, .8), .22, .8); return b

def minaret(b, m, h, r, color, cap=DARK_GREY, sides=8): lathe(b, m, [(r * 1.25, 0), (r * 1.15, h * .12), (r, h * .14), (r * .9, h * .72), (r * 1.5, h * .74), (r * 1.5, h * .76), (r * .8, h * .765), (r * .75, h * .88), (r * .95, h * .885)], sides, MASONRY, color); b.cone(m @ Vector((0, 0, h * .885)), r * .95, h * .16, sides, METAL, cap)

def hagia_sophia():
    b = Build(14); s = (.72, .50, .38, 0); lead = (.38, .41, .42, 0); b.box(T(0, 0, -.02), .220, .220, .024, COBBLE, LIME); m = T(0, 0, .004); b.box(m, .150, .150, .044, MASONRY, s); b.box(m @ T(0, 0, .044), .086, .130, .026, MASONRY, s)
    for y in (-1, 1): dome(b, m @ T(0, y * .040, .058), .044, .72, METAL, lead, 14, 4, False)
    for x in (-1, 1):
        b.box(m @ T(x * .046, 0, .044), .018, .076, .048, MASONRY, s)
        for y in (-1, 1): dome(b, m @ T(x * .058, y * .056, .043), .017, .6, METAL, lead, 8, 3, False); b.box(m @ T(x * .076, y * .040, 0), .016, .022, .036, MASONRY, s)
        for k in range(5): arch(b, m, x * .055, (k - 2) * .014, .062, .008, .018, x)
    b.box(m @ T(0, 0, .066), .078, .078, .020, MASONRY, s); drum(b, m @ T(0, 0, .086), .042, .041, .012, MASONRY, s, 16); dome(b, m @ T(0, 0, .098), .042, .72, METAL, lead, 16, 5); 
    for a in turned(16): q = m @ R(a) @ T(.0415, 0, .087); opening(b, q, 0, 0, 0, .006, .009, 1)
    for x in (-1, 1):
        for y in (-1, 1): minaret(b, T(x * .096, y * .096, 0), .185, .0062, WHITEWASH if y > 0 else s)
    for k in range(7): arch(b, m, (k - 3) * .020, -.075, .004, .010, .022, -2)
    return b

def djenne():
    b = Build(15); s = (.66, .47, .31, 0); b.box(T(0, 0, -.02), .240, .190, .030, DIRT, shade(s, .95)); m = T(0, .010, .010); b.box(m, .180, .110, .052, PLASTER, s, .22, .98); b.box(m @ T(0, 0, .0525), .168, .098, .0008, DIRT, shade(s, .85))
    def buttress(x, y, h, w=.010, stakes=True):
        q = m @ T(x, y, 0); b.box(q, w, w, h, PLASTER, s, .22, .75); b.cone(q @ Vector((0, 0, h - .001)), w * .52, .014, 6, PLASTER, s)
    for k in range(9):
        for e in (-1, 1): buttress((k / 8 - .5) * .176, e * .056, .062)
    for k in range(1, 6):
        for e in (-1, 1): buttress(e * .091, (k / 6 - .5) * .110, .060)
    for x, h in ((-.052, .098), (0, .122), (.052, .098)):
        q = m @ T(x, -.060, 0); b.box(q, .032, .026, h, PLASTER, s, .22, .72); b.cone(q @ Vector((0, 0, h - .002)), .011, .022, 8, PLASTER, s); b.tube([q @ Vector((0, 0, h + .018)), q @ Vector((0, 0, h + .026))], [.003, .002], 6, PLASTER, WHITEWASH)
        for z in range(3, int(h / .012)):
            for j in (-1, 0, 1): b.box(q @ T(j * .008, -.0135 + z * .0004, z * .012), .0018, .010, .0018, PLANKS, BEAM)
        arch(b, q, 0, -.0125, .004, .010, .026, -2)
    return b

def chichen_itza():
    b = Build(16); s = (.68, .64, .53, 0); b.box(T(0, 0, -.02), .250, .250, .022, WHITE, LAWN); n = 9; w, h = .200, .0118
    for i in range(n): b.box(T(0, 0, .002 + i * h), w - i * .0165, w - i * .0165, h, MASONRY, shade(s, .92 + .12 * (i % 2)), .12, .985)
    top = .002 + n * h; half = w / 2 + .010; e = (w - n * .0165) / 2
    for a in (0, 90, 180, 270):
        m = R(a); b.wall([m @ Vector(p) for p in ((-.019, -half, .002), (.019, -half, .002), (.019, -e, top + .001), (-.019, -e, top + .001))], PLANKS, shade(LIME, 1.05), .05)
        for x in (-1, 1): b.wall([m @ Vector(p) for p in ((x * .024 - .005, -half, .006), (x * .024 + .005, -half, .006), (x * .024 + .005, -e, top + .005), (x * .024 - .005, -e, top + .005))], MASONRY, s); b.wall([m @ Vector(p) for p in ((x * .024 + x * .005, -half, .002), (x * .024 + x * .005, -e, top), (x * .024 + x * .005, -e, top + .005), (x * .024 + x * .005, -half, .006))][::x], MASONRY, s); b.box(m @ T(x * .024, -half - .005, .002), .010, .014, .009, ROCK, s)
    m = T(0, 0, top); b.box(m, .042, .042, .028, MASONRY, s); b.box(m @ T(0, 0, .028), .047, .047, .008, MASONRY, shade(s, .92)); b.box(m @ T(0, 0, .036), .040, .040, .005, MASONRY, s)
    for a in (0, 90, 180, 270): opening(b, m @ R(a), 0, -.021, 0, .015, .020, -2)
    return b

def machu_picchu():
    b = Build(17); s = (.56, .54, .49, 0); n = 7
    def h(i): return -.02 + i * .021
    for i in range(n):
        w, d = .240 - i * .022, .230 - i * .030; m = T(0, .010 * i, -.02); b.box(m, w, d, .014 + i * .021, MASONRY, s); b.box(m @ T(0, 0, .014 + i * .021), w - .008, d - .008, .001, WHITE, shade(LAWN, 1 + .08 * (i % 2)))
    for x, y, a, i in ((-.070, -.060, 0, 2), (-.020, -.066, 0, 2), (.050, -.060, 0, 2), (-.052, -.012, 90, 4), (.045, -.010, 90, 4), (-.030, .050, 90, 6), (.030, .046, 0, 6)):
        z = -.006 + i * .021; m = T(x, y, z) @ R(a); b.box(m, .024, .034, .016, STONE, s, top=False)
        if (x > 0) != (i == 4): pitched(b, m, .024, .034, .016, .020, THATCH, STRAW[1], STONE, s, .004, .004)
        else:
            for e in (-1, 1): b.wall([m @ Vector(p) for p in ((-.012 * e, e * .017, .016), (.012 * e, e * .017, .016), (0, e * .017, .032))][::-1], STONE, s)
            b.box(m @ T(0, 0, .0162), .020, .030, .0004, DIRT, (.25, .20, .14, 0))
        opening(b, m, 0, -.017, 0, .008, .012, -2)
    b.cone((0, .090, .02), .060, .185, 9, ROCK, (.30, .32, .24, 0)); b.cone((.052, .092, 0), .045, .120, 8, ROCK, (.28, .31, .21, 0)); return b

def angkor_wat():
    b = Build(18); s = (.50, .45, .37, 0); b.box(T(0, 0, -.03), .262, .262, .028, WHITE, WATER); b.box(T(0, 0, -.02), .220, .220, .026, MASONRY, s)
    for w, z in ((.190, .006), (.120, .028)):
        m = T(0, .008, z); b.box(m, w, w, .022 if z < .01 else .020, MASONRY, s); 
        for k in (-1, 1): q = z + .020 if z > .01 else .028; b.box(T(k * (w / 2 - .008), .008, q), .018, w, .010, TILES, shade(s, .8), .15, .55); b.box(T(0, .008 + k * (w / 2 - .008), q), w, .018, .010, TILES, shade(s, .8), .15, .55)
        for k in range(int(w / .016)): opening(b, m, (k + .5 - int(w / .016) / 2) * .016, -w / 2, .004, .007, .014, -2)
    def bud(x, y, z, h, r): lathe(b, T(x, y, z), [(r, 0), (r, h * .22), (r * 1.12, h * .24), (r * 1.02, h * .40), (r * 1.04, h * .42), (r * .84, h * .60), (r * .86, h * .62), (r * .55, h * .80), (r * .50, h * .84), (r * .12, h)], 10, MASONRY, shade(s, 1.05))
    bud(0, .008, .046, .140, .022)
    for x in (-1, 1):
        for y in (-1, 1): bud(x * .050, .008 + y * .050, .046, .092, .015)
    for x in (-1, 1): bud(x * .086, -.078, .026, .036, .009); bud(x * .086, .094, .026, .036, .009)
    b.box(T(0, -.112, -.012), .024, .050, .020, COBBLE, s); b.box(T(0, -.088, .006), .036, .018, .030, MASONRY, s); opening(b, T(0, -.097, .006), 0, 0, 0, .010, .020, -2); return b

def alhambra():
    b = Build(19); s = (.68, .38, .25, 0); b.tube([(0, 0, -.02), (0, 0, .016), (0, 0, .024)], [.134, .126, .116], 16, DIRT, (.40, .36, .20, 0)); b.disc((0, 0, .024), .116, 16, WHITE, shade(LAWN, 1.2)); z0 = .022
    def tower(x, y, w, h, roof=False):
        m = T(x, y, z0); b.box(m, w, w, h, MASONRY, s, .22, .97); 
        if roof: pitched(b, m, w * .95, w * .95, h, .014, TILES, RED_ROOF, MASONRY, s, .004, .004, w * .45)
        else: merlons(b, m @ T(0, 0, h), w * .88, w * .88, MASONRY, s, .011, .006)
        for e in (-1, 1): arch(b, m, 0, e * w * .487, h * .60, .009, .016, 2 * e); arch(b, m, e * w * .487, 0, h * .60, .009, .016, e)
    tower(-.082, -.040, .040, .090); tower(-.050, -.076, .030, .062); tower(.010, -.080, .034, .074, True); tower(.080, -.036, .036, .068, True); tower(.072, .056, .032, .056); tower(-.072, .054, .032, .058, True)
    for (x0, y0), (x1, y1) in (((-.082, -.040), (-.050, -.076)), ((-.050, -.076), (.010, -.080)), ((.010, -.080), (.080, -.036)), ((.080, -.036), (.072, .056)), ((.072, .056), (-.072, .054)), ((-.072, .054), (-.082, -.040))):
        a = math.degrees(math.atan2(y1 - y0, x1 - x0)); n = math.hypot(x1 - x0, y1 - y0); m = T((x0 + x1) / 2, (y0 + y1) / 2, z0) @ R(a); b.box(m, n, .010, .036, MASONRY, s); merlons(b, m @ T(0, 0, .036), n * .9, .004, MASONRY, s, .012, .005)
    m = T(0, .004, z0 + .002)
    for k in (-1, 1): pitched(b, m @ T(k * .038, 0, 0), .024, .074, .026, .010, TILES, RED_ROOF, PLASTER, WHITEWASH, .003, .003); b.box(m @ T(k * .038, 0, 0), .024, .074, .026, PLASTER, WHITEWASH); pitched(b, m @ T(0, k * .036, 0) @ R(90), .022, .090, .028, .010, TILES, RED_ROOF, PLASTER, WHITEWASH, .003, .003); b.box(m @ T(0, k * .036, 0), .090, .022, .028, PLASTER, WHITEWASH)
    b.box(m, .018, .034, .001, WHITE, WATER); return b

def notre_dame():
    b = Build(20); s = (.72, .67, .56, 0); lead = (.30, .34, .36, 0); b.box(T(0, 0, -.02), .160, .250, .023, COBBLE, LIME); m = T(0, 0, .003)
    b.box(m @ T(0, .022, 0), .054, .150, .078, MASONRY, s, top=False); pitched(b, m @ T(0, .022, 0), .054, .150, .078, .038, METAL, lead, MASONRY, s, .003, .003); b.box(m @ T(0, .022, 0), .092, .150, .036, MASONRY, s)
    b.box(m @ T(0, .030, 0), .110, .040, .078, MASONRY, s, top=False); pitched(b, m @ T(0, .030, 0) @ R(90), .040, .110, .078, .034, METAL, lead, MASONRY, s, .003, .003)
    lathe(b, m @ T(0, .097, 0), [(.045, 0), (.045, .034), (.027, .036), (.027, .078)], 12, MASONRY, s); b.cone(m @ Vector((0, .097, .078)), .029, .034, 12, METAL, lead)
    for k in (-1, 1):
        for i in range(7):
            y = -.040 + i * .024
            if abs(y - .030) < .022: continue
            b.box(m @ T(k * .055, y, 0), .012, .006, .050, MASONRY, s); beam(b, m @ Vector((k * .056, y, .048)), m @ Vector((k * .027, y, .070)), .0022, MASONRY, s); b.cone(m @ Vector((k * .055, y, .050)), .004, .012, 4, MASONRY, s); arch(b, m, k * .027, y + .012, .042, .008, .030, k)
        t = m @ T(k * .030, -.072, 0); b.box(t, .036, .040, .134, MASONRY, s); b.box(t @ T(0, 0, .134), .040, .044, .005, MASONRY, s)
        for q in (-1, 1): [opening(b, t, q * .008, e * .020, .094, .009, .034, 2 * e) for e in (-1, 1)]; [opening(b, t, e * .018, q * .009, .094, .009, .034, e) for e in (-1, 1)]
        arch(b, t, 0, -.020, 0, .017, .032, -2, (.14, .08, .045, 0)); arch(b, t, 0, -.020, .054, .014, .024, -2)
    f = m @ T(0, -.092, 0); b.box(m @ T(0, -.072, 0), .030, .038, .088, MASONRY, s); arch(b, m @ T(0, -.091, 0), 0, 0, 0, .020, .036, -2, (.14, .08, .045, 0)); b.box(m @ T(0, -.093, .042), .096, .004, .005, MASONRY, shade(s, .9)); b.box(m @ T(0, -.093, .084), .096, .004, .005, MASONRY, shade(s, .9))
    if not make_cities.SIMPLE:
        c = Vector((0, -.0935, .066)); b.face([m @ (c + Vector((.011 * math.cos(a), 0, .011 * math.sin(a)))) for a in (2 * math.pi * k / 12 for k in range(12))], [(.5 + .5 * math.cos(2 * math.pi * k / 12), .5 + .5 * math.sin(2 * math.pi * k / 12)) for k in range(12)], WHITE, (.12, .13, .22, 0))
    b.box(m @ T(0, .030, .108), .007, .007, .076, METAL, lead, .22, .05, False); return b

def sistine_chapel():
    b = Build(21); s = (.74, .60, .44, 0); b.box(T(0, 0, -.02), .180, .240, .023, COBBLE, LIME); m = T(-.016, 0, .003); b.box(m, .074, .200, .096, MASONRY, s, top=False); pitched(b, m, .074, .200, .096, .024, TILES, RED_ROOF, MASONRY, s, .005); merlons(b, m @ T(0, 0, .096), .076, .200, MASONRY, s, .014, .006)
    for k in (-1, 1):
        for i in range(6): arch(b, m, k * .037, (i - 2.5) * .032, .048, .013, .034, k, (.20, .27, .32, 0)); b.box(m @ T(k * .038, (i - 2) * .032 - .032, 0), .006, .006, .090, MASONRY, s)
    arch(b, m, 0, -.100, 0, .022, .040, -2, (.16, .10, .06, 0))
    for x in (-1, 1): arch(b, m, x * .020, -.100, .052, .011, .030, -2, (.20, .27, .32, 0))
    q = m @ T(.068, .030, 0); b.box(q, .062, .110, .048, PLASTER, PASTEL[2], top=False); pitched(b, q, .062, .110, .048, .018, TILES, RED_ROOF, PLASTER, PASTEL[2]); panes(b, q, .062, .110, .010, 2, .020, (2, 5)); return b

def forbidden_palace():
    b = Build(22); m = steps(b, T(0, .006, -.01), .240, .200, 3, .012, MASONRY, WHITEWASH, .013); merlons(b, T(0, .006, .026), .206, .166, MASONRY, WHITEWASH, .016, .003)
    hall = m @ T(0, .016, 0); b.box(hall, .140, .072, .034, PLASTER, RED_WALL); row(b, hall @ T(0, -.045, 0), 9, .150, .034, .0036, RED_WALL); row(b, hall @ T(0, .045, 0), 9, .150, .034, .0036, RED_WALL)
    for i in range(7): opening(b, hall, (i - 3) * .019, -.036, .002, .012, .026, -2, (.30, .20, .08, 0))
    curved_roof(b, hall @ T(0, 0, .034), .152, .092, .020, YELLOW_TILE, .010); b.box(hall @ T(0, 0, .044), .118, .056, .016, PLASTER, (.16, .28, .30, 0)); curved_roof(b, hall @ T(0, 0, .060), .122, .060, .036, YELLOW_TILE, .013)
    for s in (-1, 1): q = m @ T(s * .086, -.045, -.004); b.box(q, .026, .034, .020, PLASTER, RED_WALL); curved_roof(b, q @ T(0, 0, .020), .026, .034, .018, YELLOW_TILE, .006)
    for i in range(5): b.box(T(0, -.100 - i * .006, -.01), .046, .008, .036 - i * .007, COBBLE, WHITEWASH)
    return b

def leaning_tower():
    b = Build(23); s = (.83, .80, .72, 0); b.disc((0, 0, .002), .078, 20, WHITE, LAWN); lathe(b, T(0, 0, -.01), [(.056, 0), (.056, .014)], 20, MASONRY, s); b.disc((0, 0, .004), .055, 20, COBBLE, s)
    m = T(.004, 0, .000) @ tilt(6.5, 'Y'); r = .034; lathe(b, m, [(r, 0), (r, .034), (r * 1.10, .035), (r * 1.10, .038)], 20, MASONRY, s); z = .038
    for a in turned(12): arch(b, m @ R(a), r * .99, 0, .006, .009, .024, 1, (.42, .39, .34, 0))
    for i in range(6):
        lathe(b, m, [(r * .84, z), (r * .84, z + .020), (r * 1.08, z + .020), (r * 1.08, z + .024)], 18, MASONRY, shade(s, .92 if i < 9 else 1)); 
        for a in turned(18): c = R(a) @ Vector((r * 1.01, 0, 0)); beam(b, m @ (c + UP * z), m @ (c + UP * (z + .020)), .0016, PLASTER, s)
        b.disc(m @ Vector((0, 0, z + .024)), r * 1.06, 18, COBBLE, s); z += .024
    lathe(b, m, [(r * .72, z), (r * .72, z + .024), (r * .80, z + .025), (r * .80, z + .029)], 14, MASONRY, s); b.disc(m @ Vector((0, 0, z + .029)), r * .78, 14, COBBLE, shade(s, .8))
    for a in turned(6): arch(b, m @ R(a), r * .71, 0, z + .003, .010, .018, 1)
    return b

def himeji():
    b = Build(24); w = WHITEWASH; roof = (.33, .36, .38, 0); b.box(T(0, 0, -.02), .240, .220, .042, ROCK, GREY, .22, .92); b.box(T(-.008, .012, .022), .124, .112, .030, ROCK, shade(GREY, .95), .22, .86); m = T(-.008, .012, .052); z = 0
    for i, (x, d, h) in enumerate(((.100, .088, .026), (.084, .072, .024), (.068, .058, .022), (.050, .044, .022))):
        q = m @ T(0, 0, z); b.box(q, x, d, h, PLASTER, w); 
        for k in range(5 - i // 2): opening(b, q, (k + .5 - (5 - i // 2) / 2) * .015, -d / 2, .008, .006, .009, -2); opening(b, q, (k + .5 - (5 - i // 2) / 2) * .015, d / 2, .008, .006, .009, 2)
        for k in range(3): opening(b, q, x / 2, (k - 1) * .016, .008, .006, .009, 1); opening(b, q, -x / 2, (k - 1) * .016, .008, .006, .009, -1)
        curved_roof(b, q @ T(0, 0, h), x, d, .013 if i < 3 else .026, roof, .012)
        if i in (0, 1):
            for e in (-1, 1): g = q @ T(0, e * (d / 2 + .003), h + .002); pitched(b, g, .034, .014, 0, .015, TILES, roof, PLASTER, w, .003, .003)
        z += h + .009
    for s in (-1, 1): b.box(m @ T(s * .022, 0, z + .022), .004, .003, .009, METAL, GOLD)
    for x, y in ((.084, -.062), (.080, .074), (-.092, -.074)): q = T(x, y, .021); b.box(q, .036, .034, .022, PLASTER, w); curved_roof(b, q @ T(0, 0, .022), .036, .034, .016, roof, .008)
    b.box(T(0, -.084, .021), .150, .008, .014, PLASTER, w); b.box(T(0, -.084, .035), .152, .014, .003, TILES, roof)
    for x, y in ((.044, -.070), (-.040, -.068), (.100, .010)): tree(b, x, y, .02, .013, (.62, .36, .40, 0))
    return b

def porcelain_tower():
    b = Build(25); steps(b, T(0, 0, -.01), .150, .150, 2, .012, MASONRY, WHITEWASH, .012); m = T(0, 0, .014); w, roof = (.80, .82, .78, 0), (.16, .34, .22, 0); z = 0; r = .038
    for i in range(9):
        h = .0215 - i * .0008; lathe(b, m @ R(22.5), [(r, z), (r * .98, z + h)], 8, PLASTER, w)
        for a in turned(8): arch(b, m @ R(a), r * .915, 0, z + .003, r * .26, h * .68, 1, (.34, .16, .08, 0) if round(a) % 90 == 0 else (.50, .52, .44, 0))
        lathe(b, m @ R(22.5), [(r * 1.36, z + h - .001), (r * 1.18, z + h + .003), (r * .90, z + h + .0065)], 8, TILES, roof); z += h + .005; r *= .925
    b.cone(m @ Vector((0, 0, z)), r * 1.3, .018, 8, TILES, roof); lathe(b, m, [(.002, z + .014), (.005, z + .022), (.002, z + .028), (.004, z + .034), (.0006, z + .052)], 7, METAL, GOLD); return b

def taj_mahal():
    b = Build(26); w = (.87, .85, .80, 0); b.box(T(0, 0, -.02), .240, .240, .024, COBBLE, RED_SAND); m = T(0, .024, .004); b.box(m, .176, .176, .014, MASONRY, w); m = m @ T(0, 0, .014)
    b.box(T(0, -.092, .0045), .020, .052, .0006, WHITE, WATER)
    for s in (-1, 1):
        for k in range(3): tree(b, s * .020, -.074 - k * .017, .004, .007, (.05, .10, .04, 0))
        b.box(T(s * .062, -.092, .0045), .070, .050, .0006, WHITE, LAWN)
    n = 8; c = [(.054 if k % 2 == 0 else .054) for k in range(8)]; body = [Vector(p) for p in ((-.036, -.050, 0), (.036, -.050, 0), (.050, -.036, 0), (.050, .036, 0), (.036, .050, 0), (-.036, .050, 0), (-.050, .036, 0), (-.050, -.036, 0))]; h = .058
    for k in range(8): b.wall([m @ body[k], m @ body[(k + 1) % 8], m @ (body[(k + 1) % 8] + UP * h), m @ (body[k] + UP * h)], PLASTER, w)
    b.face([m @ (p + UP * h) for p in body], [(.5 + p.x * 8, .5 + p.y * 8) for p in body], PLASTER, w)
    for a in (0, 90, 180, 270):
        q = m @ R(a); b.box(q @ T(0, -.050, 0), .034, .006, .068, PLASTER, w); arch(b, q, 0, -.053, 0, .024, .056, -2, (.42, .40, .38, 0)); arch(b, q, 0, -.0545, 0, .010, .024, -2)
        for s in (-1, 1): [arch(b, q, s * .027, -.050, z, .011, .020, -2, (.42, .40, .38, 0)) for z in (.004, .031)]
    drum(b, m @ T(0, 0, h), .027, .027, .018, PLASTER, w, 16); lathe(b, m @ T(0, 0, h + .018), [(.027, 0), (.0325, .010), (.034, .020), (.030, .034), (.020, .047), (.008, .056), (.002, .062)], 18, PLASTER, w); lathe(b, m @ T(0, 0, h + .078), [(.0025, 0), (.004, .006), (.001, .012), (.0004, .022)], 6, METAL, GOLD)
    for x in (-1, 1):
        for y in (-1, 1):
            q = m @ T(x * .031, y * .031, h); [b.tube([q @ (R(a) @ Vector((.007, 0, 0))), q @ (R(a) @ Vector((.007, 0, .012)))], [.0014, .0014], 5, PLASTER, w) for a in turned(5)]; dome(b, q @ T(0, 0, .012), .0105, 1.05, PLASTER, w, 10, 3, False)
            t = m @ T(x * .080, y * .080, -.002); lathe(b, t, [(.0068, 0), (.0062, .040), (.0085, .041), (.0085, .043), (.0060, .044), (.0054, .080), (.0078, .081), (.0078, .083), (.0050, .084), (.0048, .108), (.0070, .109), (.0070, .111)], 10, PLASTER, w); dome(b, t @ T(0, 0, .117), .0062, 1.1, PLASTER, w, 8, 3, False); lathe(b, t, [(.0035, .110), (.0035, .118)], 6, PLASTER, w)
    return b

def kremlin():
    b = Build(27); s = (.52, .17, .11, 0); white = WHITEWASH; b.box(T(0, 0, -.02), .240, .220, .023, COBBLE, (.45, .42, .38, 0)); m = T(.010, .012, .003)
    b.box(m, .110, .110, .024, MASONRY, white); b.box(m @ T(0, 0, .024), .072, .072, .040, MASONRY, s)
    def onion(x, y, h, r, color, stripe, base=.020):
        q = m @ T(x, y, base); lathe(b, q @ R(22.5), [(r * 1.0, 0), (r * 1.0, h * .55), (r * 1.15, h * .56), (r * 1.15, h * .60), (r * .78, h * .62), (r * .78, h)], 8, MASONRY, s)
        for a in turned(8): arch(b, q @ R(a), r * .725, 0, h * .68, r * .32, h * .26, 1, white); arch(b, q @ R(a), r * .925, 0, h * .20, r * .42, h * .28, 1, white)
        prof = [(.80, 0), (1.18, .35), (1.22, .70), (.95, 1.20), (.45, 1.70), (.10, 2.10), (.03, 2.5)]; sides = 12
        for i in range(len(prof) - 1):
            for k in range(sides):
                a, c = 2 * math.pi * k / sides, 2 * math.pi * (k + 1) / sides; tw = .35
                def at(j, t): return q @ Vector((prof[j][0] * r * math.cos(t + j * tw), prof[j][0] * r * math.sin(t + j * tw), h + prof[j][1] * r))
                b.wall([at(i, a), at(i, c), at(i + 1, c), at(i + 1, a)], TILES, color if k % 2 else stripe, .06)
        b.tube([q @ Vector((0, 0, h + 2.4 * r)), q @ Vector((0, 0, h + 3.1 * r))], [.0014, .0006], 5, METAL, GOLD)
    green, blue, yellow, red = (.16, .34, .24, 0), (.20, .34, .52, 0), (.74, .56, .22, 0), (.58, .20, .14, 0)
    lathe(b, m @ T(0, 0, .060) @ R(22.5), [(.024, 0), (.022, .036), (.026, .037), (.006, .098)], 8, MASONRY, s); lathe(b, m, [(.006, .158), (.009, .166), (.0085, .172), (.001, .184)], 10, METAL, GOLD); b.tube([m @ Vector((0, 0, .182)), m @ Vector((0, 0, .196))], [.0015, .0005], 5, METAL, GOLD)
    for (x, y, h, r), (c, d) in zip(((0, -.046, .068, .0165), (.046, 0, .072, .0165), (0, .046, .068, .0165), (-.046, 0, .072, .0165), (.035, -.035, .048, .0125), (-.035, -.035, .052, .0125), (.035, .035, .052, .0125), (-.035, .035, .048, .0125)), ((blue, white), (green, yellow), (red, green), (red, white), (yellow, green), (green, white), (blue, yellow), (red, yellow))): onion(x, y, h, r, c, d)
    for x in (-.104, .108): t = T(x, -.092, .0); b.box(t, .030, .030, .078, MASONRY, s, .22, .94); b.box(t @ T(0, 0, .078), .020, .020, .020, MASONRY, s); b.box(t @ T(0, 0, .098), .022, .022, .042, TILES, green, .15, .05, False); b.cone((x, -.092, .138), .004, .010, 5, WHITE, (.62, .12, .08, 0))
    q = T(.002, -.092, 0); b.box(q, .185, .010, .038, MASONRY, s); merlons(b, q @ T(0, 0, .038), .180, .004, MASONRY, s, .010, .0055); return b

# ---------------------------------------------------------------- industrial and later

def louvre():
    b = Build(28); s = LIME; roof = (.30, .34, .38, 0); b.box(T(0, 0, -.02), .250, .220, .023, COBBLE, (.62, .58, .50, 0)); m = T(0, 0, .003)
    def wing(x, y, w, d): q = m @ T(x, y, 0); b.box(q, w, d, .044, MASONRY, s); b.box(q @ T(0, 0, .044), w, d, .018, METAL, roof, .22, .80 if min(w, d) > .035 else .6); panes(b, q, w, d, .006, 2, .019, (max(int(w / .016), 1), max(int(d / .016), 1)), (.007, .012))
    wing(0, .080, .236, .034); wing(-.100, -.008, .034, .142); wing(.100, -.008, .034, .142)
    for x, y in ((0, .080), (-.100, .080), (.100, .080), (-.100, -.082), (.100, -.082)): q = m @ T(x, y, 0); b.box(q, .044, .044, .056, MASONRY, s); b.box(q @ T(0, 0, .056), .046, .046, .026, METAL, roof, .22, .62); panes(b, q, .044, .044, .006, 2, .022, (3, 3), (.007, .014))
    p = m @ T(0, -.020, 0); b.box(p, .072, .072, .0012, WHITE, WATER); b.box(p, .050, .050, .038, GLASS_CELL, (.42, .52, .56, 0), .05, .02, False)
    for k in range(4):
        q = p @ R(90 * k); beam(b, q @ Vector((-.025, -.025, 0)), q @ Vector((0, 0, .0385)), .0008, METAL, PALE)
        for t in (.33, .66): beam(b, q @ Vector((-.025 * (1 - t), -.0252 * (1 - t), .038 * t)), q @ Vector((.025 * (1 - t), -.0252 * (1 - t), .038 * t)), .0005, METAL, PALE)
    for s2 in (-1, 1): b.box(p @ T(s2 * .048, .010, 0), .012, .012, .009, GLASS_CELL, (.42, .52, .56, 0), .05, .02, False)
    return b

def big_ben():
    b = Build(29); s = (.66, .53, .35, 0); roof = (.26, .29, .31, 0); b.box(T(0, 0, -.02), .250, .130, .023, COBBLE, (.56, .54, .49, 0)); m = T(.020, .010, .003); b.box(m, .180, .058, .050, MASONRY, s, top=False); pitched(b, m @ R(90), .058, .180, .050, .020, METAL, roof, MASONRY, s, .003)
    for k in range(14):
        for e in (-1, 1): opening(b, m, (k - 6.5) * .0125, e * .029, .008, .005, .032, 2 * e); b.box(m @ T((k - 7) * .0125, e * .031, 0), .0035, .005, .056, MASONRY, s, .22, .6)
    t = T(-.092, .010, .003); b.box(t, .036, .036, .150, MASONRY, s)
    for x in (-1, 1):
        for y in (-1, 1): b.box(t @ T(x * .017, y * .017, 0), .006, .006, .194, MASONRY, shade(s, .92))
    for e in range(4):
        q = t @ R(90 * e); [opening(b, q, x * .007, -.018, z, .004, .034, -2, shade(WINDOW, 1.6)) for x in (-1, 0, 1) for z in (.020, .062, .104)]
    c = t @ T(0, 0, .150); b.box(c, .040, .040, .036, MASONRY, shade(s, 1.05))
    for e in range(4):
        q = c @ R(90 * e); n = 16; pts = [(.0145 * math.cos(2 * math.pi * k / n), .0145 * math.sin(2 * math.pi * k / n)) for k in range(n)]
        b.face([q @ Vector((x, -.0212, .018 + z)) for x, z in pts], [(.5 + x * 30, .5 + z * 30) for x, z in pts], WHITE, (.84, .81, .70, 0)); b.box(q @ T(0, -.0218, .018), .0014, .001, .012, WHITE, IRON); b.box(q @ T(.004, -.0218, .0175), .009, .001, .0016, WHITE, IRON)
    b.box(c @ T(0, 0, .036), .043, .043, .005, MASONRY, s); b.box(c @ T(0, 0, .041), .040, .040, .020, METAL, roof, .22, .52); b.box(c @ T(0, 0, .061), .019, .019, .011, MASONRY, GOLD); b.box(c @ T(0, 0, .072), .021, .021, .036, METAL, roof, .22, .04, False)
    v = T(.098, .010, .003); b.box(v, .044, .044, .108, MASONRY, s); merlons(b, v @ T(0, 0, .108), .040, .040, MASONRY, s); [arch(b, v @ R(90 * e), x * .010, -.022, .050, .010, .044, -2) for e in range(4) for x in (-1, 1)]
    for x in (-1, 1):
        for y in (-1, 1): b.cone(v @ Vector((x * .020, y * .020, .108)), .005, .024, 5, METAL, roof)
    return b

def brandenburg_gate():
    b = Build(30); s = (.76, .69, .55, 0); b.box(T(0, 0, -.02), .250, .150, .023, COBBLE, (.55, .52, .47, 0)); m = T(0, 0, .003); b.box(m, .172, .056, .006, MASONRY, s); k = m @ T(0, 0, .006)
    for i in range(6): x = (i - 2.5) * .031; b.box(k @ T(x, 0, 0), .005, .044, .076, MASONRY, s); [b.tube([k @ Vector((x, y, 0)), k @ Vector((x, y, .004)), k @ Vector((x, y, .004)), k @ Vector((x, y, .076))], [.0075, .0075, .0062, .0052], 9, PLASTER, s) for y in (-.022, .022)]
    b.box(k @ T(0, 0, .076), .172, .056, .014, MASONRY, s); b.box(k @ T(0, 0, .090), .176, .060, .004, MASONRY, s); b.box(k @ T(0, 0, .094), .112, .046, .016, MASONRY, s); b.box(k @ T(0, 0, .110), .060, .040, .006, MASONRY, s); q = k @ T(0, 0, .116)
    for i in range(4): x = (i - 1.5) * .010; b.box(q @ T(x, -.010, .007), .005, .018, .007, METAL, VERDIGRIS); b.box(q @ T(x, -.020, .010) @ tilt(20), .0035, .006, .011, METAL, VERDIGRIS); [b.box(q @ T(x + e * .0015, y, 0), .0015, .0015, .008, METAL, VERDIGRIS) for e in (-1, 1) for y in (-.016, -.004)]
    b.box(q @ T(0, .008, .004), .018, .010, .009, METAL, VERDIGRIS); h = figure(b, q @ T(0, .008, .010), .030, METAL, VERDIGRIS, (30, 110)); beam(b, h[1] - UP * .012, h[1] + UP * .016, .0008, METAL, VERDIGRIS); [b.wall([q @ Vector(p) for p in ((0, .012, .032), (e * .014, .016, .028), (e * .012, .016, .044))][::e], METAL, VERDIGRIS) for e in (-1, 1)]
    for x in (-1, 1): p = m @ T(x * .106, -.012, 0); b.box(p, .034, .066, .040, MASONRY, s, top=False); pitched(b, p, .034, .066, .040, .012, TILES, shade(s, .8), MASONRY, s, .003); row(b, p @ T(0, -.038, 0), 4, .030, .040, .003, s); b.box(p @ T(0, -.036, .040), .036, .012, .004, MASONRY, s)
    return b

def eiffel():
    b = Build(31); c = (.30, .215, .15, 0); b.box(T(0, 0, -.02), .200, .200, .023, WHITE, shade(LAWN, 1.1)); b.box(T(0, 0, -.02), .040, .240, .0235, COBBLE, (.62, .58, .50, 0)); m = T(0, 0, .003); H = .330
    def half(z): return .070 * math.exp(-z / H * 3.0) + .0035 - .004 * z / H
    zs = [0, .022, .044, .066, .090, .114, .150, .190, .230, .270, .305]
    for x in (-1, 1):
        for y in (-1, 1): b.box(m @ T(x * .068, y * .068, 0), .030, .030, .006, MASONRY, LIME)
    for i in range(len(zs) - 1):
        z0, z1 = zs[i], zs[i + 1]; a, d = half(z0), half(z1); g0, g1 = max(.0125 * (1 - z0 / .15), 0), max(.0125 * (1 - z1 / .15), 0)
        for q in (R(90 * k) for k in range(4)):
            for side in (-1, 1):  # the legs' outer and inner edges, braced
                o0, o1 = Vector((side * a, -a, z0)), Vector((side * d, -d, z1)); beam(b, m @ q @ o0, m @ q @ o1, .0026 * (1 - .5 * z0 / H), METAL, c)
                if g0 > 0: i0, i1 = Vector((side * (a - 2 * g0), -a, z0)), Vector((side * (d - 2 * g1), -d, z1)); beam(b, m @ q @ i0, m @ q @ i1, .0020, METAL, c); [beam(b, m @ q @ u, m @ q @ v, .0011, METAL, c) for u, v in ((o0, i1), (i0, o1))]
            if g0 <= 0: [beam(b, m @ q @ Vector((s * a, -a, z0)), m @ q @ Vector((-s * d, -d, z1)), .0011, METAL, c) for s in (-1, 1)]
    for z, e, h in ((.066, .009, .007), (.120, .006, .006), (.305, .003, .006)): w = 2 * half(z) + 2 * e; b.box(m @ T(0, 0, z - h / 2), w, w, h, METAL, shade(c, .9)); b.box(m @ T(0, 0, z + h / 2), w * .9, w * .9, h * .7, METAL, c)
    for k in range(4):  # the arches between the legs
        q = m @ R(90 * k); r = half(0) - .022; pts = [Vector((r * math.cos(t), -half(.030) - .003 + .010 * math.sin(t), .012 + .046 * math.sin(t))) for t in (math.pi * j / 8 for j in range(9))]; [beam(b, q @ pts[j], q @ pts[j + 1], .0020, METAL, c) for j in range(8)]
    drum(b, m @ T(0, 0, .312), .004, .003, .008, METAL, c, 8); b.tube([m @ Vector((0, 0, .318)), m @ Vector((0, 0, .345))], [.0014, .0005], 5, METAL, c); return b

def liberty():
    b = Build(32); n = 11
    def star(r0, r1, z, h, cell, color):
        p = [Vector(((r0 if k % 2 else r1) * math.cos(math.pi * k / n - math.pi / 2), (r0 if k % 2 else r1) * math.sin(math.pi * k / n - math.pi / 2), z)) for k in range(2 * n)]
        for k in range(2 * n): b.wall([p[k], p[(k + 1) % (2 * n)], p[(k + 1) % (2 * n)] + UP * h, p[k] + UP * h], cell, color); b.wall([p[k] + UP * h, p[(k + 1) % (2 * n)] + UP * h, Vector((0, 0, z + h))], WHITE, LAWN)
    star(.082, .118, -.02, .038, MASONRY, GREY); s = (.66, .60, .50, 0); b.box(T(0, 0, .017), .076, .076, .012, MASONRY, s); b.box(T(0, 0, .029), .058, .058, .066, MASONRY, s, .22, .80); b.box(T(0, 0, .095), .054, .054, .006, MASONRY, s); b.box(T(0, 0, .101), .040, .040, .008, MASONRY, s)
    for e in range(4): row(b, R(90 * e) @ T(0, -.0265, .056), 4, .026, .022, .0022, s)
    m = T(0, 0, .109); c = VERDIGRIS; H = .135; f = H / 1.8; hands = figure(b, m, H, METAL, c, (166, 38)); 
    for a in turned(10): beam(b, m @ (R(a) @ Vector((.29 * f, 0, 0))), m @ (R(a + 14) @ Vector((.21 * f, 0, 1.30 * f))), .0018, METAL, shade(c, .82), .0012)
    h = m @ T(0, 0, 1.72 * f)
    for a in range(-90, 91, 30): t = math.radians(a); beam(b, h @ Vector((math.sin(t) * .10 * f, -.02 * f, math.cos(t) * .06 * f)), h @ Vector((math.sin(t) * .30 * f, -.08 * f, .02 * f + math.cos(t) * .24 * f)), .0016, METAL, c, .0004)
    t = hands[0]; b.tube([t - UP * .004, t + UP * .008, t + UP * .009, t + UP * .013], [.0022, .003, .007, .007], 8, METAL, c); b.tube([t + UP * .012, t + UP * .019, t + UP * .029], [.004, .0055, .0005], 7, METAL, GOLD)
    b.box(T(*hands[1]) @ tilt(15) @ T(0, -.004, -.010), .014, .004, .022, METAL, c); return b

def neuschwanstein():
    b = Build(33); w = (.82, .80, .74, 0); roof = (.24, .28, .36, 0); rock = (.42, .42, .38, 0); b.tube([(0, 0, -.02), (0, 0, .022), (0, .004, .044), (0, .004, .050)], [.134, .118, .098, .092], 14, ROCK, rock); b.disc((0, .004, .050), .092, 14, WHITE, shade(LAWN, 1.1)); z = .048
    for k in range(9): a = 40 * k + 10; tree(b, .110 * math.cos(math.radians(a)), .110 * math.sin(math.radians(a)), .020, b.rnd.uniform(.010, .015), (.045, .085, .035, 0))
    def tower(x, y, h, r, cone=2.6): m = T(x, y, z); lathe(b, m, [(r, 0), (r, h * .82), (r * 1.22, h * .85), (r * 1.22, h)], 12, MASONRY, w); b.cone(m @ Vector((0, 0, h)), r * 1.36, r * cone, 12, METAL, roof); [opening(b, m @ R(a), r * .97, 0, h * .55, .004, .010, 1) for a in turned(4, -90)]; [opening(b, m @ R(a), r * 1.18, 0, h * .89, .005, .007, 1) for a in turned(6, 30)]
    m = T(.004, .020, z); b.box(m, .110, .044, .072, MASONRY, w, top=False); pitched(b, m @ R(90), .044, .110, .072, .036, METAL, roof, MASONRY, w, .003); panes(b, m, .110, .044, .012, 3, .020, (7, 2), (.005, .011))
    tower(-.054, .044, .150, .0115, 3.6); tower(.062, .040, .104, .010); tower(.060, -.002, .088, .009); tower(-.052, -.002, .092, .009)
    g = T(-.020, -.050, z); b.box(g, .044, .030, .040, MASONRY, (.60, .30, .20, 0), top=False); pitched(b, g @ R(90), .030, .044, .040, .016, METAL, roof, MASONRY, (.60, .30, .20, 0), .002); arch(b, g, 0, -.015, 0, .014, .024, -2); tower(-.045, -.054, .054, .0075); tower(.005, -.054, .054, .0075); b.box(T(.034, -.026, z), .010, .054, .030, MASONRY, w); b.box(T(-.056, -.026, z), .010, .050, .030, MASONRY, w); return b

def cristo():
    b = Build(34); r = (.34, .33, .29, 0)
    prof = [(.132, -.02), (.112, .030), (.088, .070), (.058, .110), (.034, .138), (.026, .146)]
    for i in range(len(prof) - 1):
        for k in range(16):
            def at(j, q): a = 2 * math.pi * q / 16; f = prof[j][0] * (1 + .10 * math.sin(q % 16 * 2.3 + j) * (j < 5)); return Vector((f * math.cos(a), f * math.sin(a), prof[j][1]))
            b.wall([at(i, k), at(i, k + 1), at(i + 1, k + 1), at(i + 1, k)], ROCK, r if i > 1 else (.12, .17, .07, 0))
    b.disc((0, 0, .146), .026, 16, COBBLE, LIME); 
    for k in range(20): a, j = b.rnd.uniform(0, 6.28), b.rnd.choice((0, 1, 1, 2)); q = prof[j][0] * .92; tree(b, q * math.cos(a), q * math.sin(a), prof[j][1] + .003, b.rnd.uniform(.009, .014), (.05, .10, .035, 0))
    s = (.80, .78, .72, 0); b.box(T(0, 0, .146), .022, .022, .016, MASONRY, GREY); m = T(0, 0, .162); H = .125; f = H / 1.8; figure(b, m, H, PLASTER, s, (90, 90))
    for e in (-1, 1): b.box(m @ T(e * .46 * f, 0, 1.20 * f), .50 * f, .12 * f, .20 * f, CLOTH, s); b.box(m @ T(e * .90 * f, 0, 1.33 * f), .14 * f, .06 * f, .08 * f, PLASTER, s)
    return b

def pentagon():
    b = Build(35); s = (.68, .64, .55, 0); b.disc((0, 0, .001), .130, 20, WHITE, shade(LAWN, 1.1)); 
    def p(r, k, z): a = 2 * math.pi * k / 5 - math.pi / 2; return Vector((r * math.cos(a), r * math.sin(a), z))
    for r1, r0 in ((.122, .106), (.101, .086), (.081, .066), (.061, .048)):
        for k in range(5):
            b.wall([p(r1, k, 0), p(r1, k + 1, 0), p(r1, k + 1, .030), p(r1, k, .030)], MASONRY, s); b.wall([p(r0, k + 1, 0), p(r0, k, 0), p(r0, k, .030), p(r0, k + 1, .030)], MASONRY, s); mid, z = (r1 + r0) / 2, .037
            b.wall([p(r1, k, .030), p(r1, k + 1, .030), p(mid, k + 1, z), p(mid, k, z)], TILES, (.42, .43, .42, 0)); b.wall([p(mid, k, z), p(mid, k + 1, z), p(r0, k + 1, .030), p(r0, k, .030)], TILES, (.38, .39, .39, 0))
            if r1 > .12 and not make_cities.SIMPLE:
                for i in range(11):
                    for y in (.005, .013, .021): u = (i + .5) / 11; a, c = p(r1 + .001, k, y), p(r1 + .001, k + 1, y); e = (c - a).normalized() * .0032; q = a.lerp(c, u); b.face([q - e, q + e, q + e + UP * .005, q - e + UP * .005], [(0, 1), (1, 1), (1, 0), (0, 0)], PLANKS, WINDOW)
    for k in range(5): a = 72 * k - 90; b.box(R(a + 0) @ T(.084, 0, 0), .070, .010, .031, MASONRY, s)
    b.disc((0, 0, .003), .044, 5, WHITE, LAWN); b.box(T(0, 0, 0), .012, .012, .010, PLASTER, s); [tree(b, .026 * math.cos(math.radians(a)), .026 * math.sin(math.radians(a)), 0, .008) for a in turned(5)]; return b

def sydney_opera():
    b = Build(36); w = (.86, .84, .78, 0); base = (.62, .50, .42, 0); b.box(T(0, 0, -.03), .200, .250, .046, MASONRY, base, .22, .96)
    for i in range(5): b.box(T(0, -.118 - i * .005, -.03), .110, .008, .042 - i * .008, COBBLE, shade(base, 1.1))
    def sail(m, w0, length, h):
        """Two mirrored spherical triangles, meeting in a ridge that rises towards the open end at -y"""
        n = 3 if make_cities.SIMPLE else 6
        for s in (-1, 1):
            def at(i, j):
                u, v = i / n, j / n; ridge = Vector((0, length * (1 - u) - length * .35 * u * u, h * math.sin(u * math.pi / 2))); foot = Vector((s * w0 * (.12 + .88 * math.sin(math.pi * min(u * .62 + .02, 1))), length * (1 - u * .82), 0)); q = foot.lerp(ridge, v); q.x += s * w0 * .34 * math.sin(math.pi * v) * u; q.z += h * .10 * math.sin(math.pi * v) * u; return q
            for i in range(n):
                for j in range(n):
                    q = [at(i, j), at(i + 1, j), at(i + 1, j + 1), at(i, j + 1)]; 
                    if s < 0: q = q[::-1]
                    nv = (q[1] - q[0]).cross(q[2] - q[0])
                    if nv.length < 1e-9: q = [q[0], q[2], q[3]]
                    b.face([m @ v for v in q], [(0, 0), (1, 0), (1, 1), (0, 1)][:len(q)], PLASTER, w); b.face([m @ v for v in q[::-1]], [(0, 0), (1, 0), (1, 1), (0, 1)][:len(q)], PLASTER, shade(w, .7))
            g = [at(n, j) for j in range(n + 1)]; o = Vector((0, .010, 0))
            for j in range(n): q = [g[j] + o, Vector((0, g[j].y, g[j].z)) + o, Vector((0, g[j + 1].y, g[j + 1].z)) + o, g[j + 1] + o]; b.wall([m @ v for v in (q if s < 0 else q[::-1])], GLASS_CELL, (.24, .20, .17, 0), .06)
    for x, k, a in ((-.038, 1.0, 4), (.042, .86, -5)):
        for y, f in ((-.062, 1.0), (-.018, .84), (.024, .62)): sail(T(x, y, .014) @ R(180 + a) , .036 * k * f ** .5, .066 * k * f, .118 * k * f)
        sail(T(x, -.060, .014) @ R(a), .030 * k, .050 * k, .062 * k)
    sail(T(-.078, -.092, .014) @ R(180), .014, .024, .030)
    q = R(62); b.verts = [q @ v for v in b.verts]; b.normals = [q @ Vector(n) for n in b.normals]; return b  # From the side it is easier to recognize

def cn_tower():
    b = Build(37); c = (.60, .59, .56, 0); b.box(T(0, 0, -.02), .180, .180, .023, COBBLE, (.48, .47, .44, 0)); drum(b, T(0, 0, .003), .052, .050, .014, METAL, PALE, 16); H = .30
    for a in (90, 210, 330): m = R(a); b.wall([m @ Vector(p) for p in ((.044, -.004, .003), (.044, .004, .003), (.007, .003, H * .78), (.007, -.003, H * .78))], PLASTER, c); [b.wall([m @ Vector(p) for p in q], PLASTER, shade(c, .9)) for q in (((0, -.004, .003), (.044, -.004, .003), (.007, -.003, H * .78), (0, -.003, H * .78)), ((.044, .004, .003), (0, .004, .003), (0, .003, H * .78), (.007, .003, H * .78)))]
    lathe(b, I, [(.013, 0), (.0085, H * .4), (.007, H * .78), (.006, H * .98)], 6, PLASTER, c); lathe(b, I, [(.008, H * .70), (.021, H * .735), (.024, H * .745)], 18, PLASTER, WHITEWASH); lathe(b, I, [(.024, H * .745), (.024, H * .775)], 18, GLASS_CELL, GLASS[1]); lathe(b, I, [(.0245, H * .775), (.022, H * .79), (.009, H * .815)], 18, METAL, PALE)
    lathe(b, I, [(.0085, H * .965), (.0110, H * .975), (.0110, H * .99), (.004, H * 1.005)], 12, METAL, PALE); lathe(b, I, [(.004, H), (.0028, H * 1.12), (.0018, H * 1.121), (.0006, H * 1.27)], 6, METAL, (.72, .70, .68, 0)); return b

def united_nations():
    b = Build(38); b.box(T(0, 0, -.02), .240, .220, .023, COBBLE, (.60, .58, .53, 0)); m = T(.030, .030, .003); g = (.20, .33, .34, 0); b.box(m, .110, .030, .200, GLASS_CELL, g, .07); b.box(m @ T(0, 0, .200), .106, .026, .005, METAL, PALE)
    for s in (-1, 1): b.box(m @ T(s * .056, 0, 0), .004, .032, .204, MASONRY, WHITEWASH)
    if not make_cities.SIMPLE:
        for z in range(1, 20): b.box(m @ T(0, 0, z * .010), .110, .0312, .0012, METAL, (.44, .50, .49, 0))
    w = WHITEWASH; pts = [(-.105, .012), (-.045, .012)]; n = 8
    def hall(t, y): return -.075 + .034 * (1 - .32 * math.sin(math.pi * y)) * t, -.075 + .130 * y, .022 + .016 * (2 * y - 1) ** 2
    for k in range(n):
        y0, y1 = k / n, (k + 1) / n; a, c, d, e = [hall(t, y) for t, y in ((-1, y0), (1, y0), (1, y1), (-1, y1))]; b.wall([a, c, d, e], METAL, w); [b.wall([Vector((p[0], p[1], 0)), Vector((q[0], q[1], 0)), Vector(q), Vector(p)], MASONRY, w) for p, q in ((c, d), (e, a))]
    for y in (0, 1): a, c = hall(-1, y), hall(1, y); q = [Vector((a[0], a[1], 0)), Vector((c[0], c[1], 0)), Vector(c), Vector(a)]; b.wall(q if y == 0 else [q[1], q[0], q[3], q[2]], GLASS_CELL, g, .07)
    dome(b, T(-.075, -.005, .026), .015, .55, METAL, COPPER, 12, 3, False); b.box(T(.040, -.020, .003), .110, .040, .020, PLASTER, w); b.box(T(.035, -.074, .003), .130, .040, .0008, WHITE, LAWN)
    for i in range(14): x = -.022 + i * .009; b.tube([(x, -.100, 0), (x, -.100, .030)], [.0007, .0007], 4, METAL, PALE); b.box(T(x + .0032, -.100, .024), .0055, .0006, .0045, CLOTH, b.rnd.choice([(.55, .14, .10, 0), (.16, .26, .50, 0), (.75, .72, .66, 0), (.16, .36, .20, 0), (.72, .55, .16, 0)]))
    return b

GLASS_CELL = METAL
ALL = dict(pyramids=pyramids, stonehenge=stonehenge, artemis=artemis, great_library=great_library, mausoleum=mausoleum, zeus=zeus, lighthouse=lighthouse, hanging_gardens=hanging_gardens, terracotta_army=terracotta_army,
    oracle=oracle, petra=petra, great_wall=great_wall, colossus=colossus, hagia_sophia=hagia_sophia, djenne=djenne, chichen_itza=chichen_itza, machu_picchu=machu_picchu, angkor_wat=angkor_wat, alhambra=alhambra, notre_dame=notre_dame,
    sistine_chapel=sistine_chapel, forbidden_palace=forbidden_palace, leaning_tower=leaning_tower, himeji=himeji, taj_mahal=taj_mahal, porcelain_tower=porcelain_tower, kremlin=kremlin, louvre=louvre, big_ben=big_ben,
    brandenburg_gate=brandenburg_gate, eiffel=eiffel, liberty=liberty, neuschwanstein=neuschwanstein, cristo=cristo, pentagon=pentagon, sydney_opera=sydney_opera, cn_tower=cn_tower, united_nations=united_nations)

if __name__ == '__main__':
    models = []
    for lod in (0, 1):
        make_cities.SIMPLE = lod == 1
        for name, make in ALL.items(): b = make(); b.occlude(.80, .11, 32); models.append((f'{name}_lod{lod}', b))
    export('world_wonders', models)
