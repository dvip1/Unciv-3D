"""Generates resources/models3d/styles.glb: blender --background --factory-startup --python make_styles.py

Buildings of cities outside of Europe before industry made them all look alike. Conventions as in make_cities.py, sizes too:
houses take .05 by .08, landmarks a circle of radius .14, special buildings one of .11. Fronts face -y.
"""
import math, os, sys
sys.path.append(os.path.dirname(os.path.abspath(__file__)))
import make_cities
from make_cities import *

I = Matrix.Identity(4)
GREY_TILE, DARK_TILE, GREEN_TILE = (.33, .34, .34, 0), (.37, .29, .22, 0), (.20, .34, .25, 0)
LACQUER, WHITEWASH, TIMBER = (.44, .11, .07, 0), (.78, .75, .68, 0), (.24, .15, .09, 0)
SAND, OCHRE, CLAYEY = (.72, .58, .38, 0), (.64, .46, .28, 0), (.78, .67, .49, 0)
TURQUOISE, GOLD = (.16, .38, .38, 0), (.70, .50, .17, 0)
LIME, GREY_STONE, THATCHED = (.72, .67, .55, 0), (.47, .45, .39, 0), (.50, .38, .21, 0)

def swept_roof(b, m, w, d, rise, color, flare=.35, thick=.004, cell=TILES, top=0.0):
    """Hipped, hollow, and with raised corners. The ridge runs along the longer side. top cuts it off, for the next storey."""
    levels = (0, .5, 1) if make_cities.SIMPLE else (0, .22, .5, .78, 1)
    ridge = max(w - d, 0) / 2, max(d - w, 0) / 2
    low = min(w, d) / 2
    def ring(t):
        k = t * (1 - top); x, y = ridge[0] + low * (1 - k), ridge[1] + low * (1 - k); z = rise * (t ** 1.55); up = rise * flare * (1 - t) ** 3
        return [m @ Vector(p) for p in ((-x, -y, z + up), (0, -y, z), (x, -y, z + up), (x, 0, z), (x, y, z + up), (0, y, z), (-x, y, z + up), (-x, 0, z))]
    rings = [ring(t) for t in levels]
    for low_, high in zip(rings, rings[1:]):
        for i in range(8): b.wall([low_[i], low_[(i + 1) % 8], high[(i + 1) % 8], high[i]], cell, color, .15)
    edge = [p - UP * thick for p in rings[0]]
    for i in range(8): b.wall([edge[i], edge[(i + 1) % 8], rings[0][(i + 1) % 8], rings[0][i]], PLANKS, shade(color, .6)); b.wall([edge[(i + 1) % 8], edge[i], m @ Vector((0, 0, 0))], PLANKS, TIMBER)
    if not top and not make_cities.SIMPLE:
        p, q = m @ Vector((-ridge[0], -ridge[1], rise)), m @ Vector((ridge[0], ridge[1], rise))
        if (q - p).length > .004: b.tube([p, q], [.0032, .0032], 5, PLASTER, shade(color, .75))
        for end in (p, q): b.tube([end, end + UP * .007], [.0035, .0010], 5, PLASTER, shade(color, .75))

def posts(b, m, w, d, h, nx, ny, color=LACQUER, r=.0032):
    if make_cities.SIMPLE: return
    for i in range(nx):
        for s in (-1, 1): p = m @ Vector(((i / (nx - 1) - .5) * w, s * d / 2, 0)); b.tube([p, p + UP * h], [r, r], 5, PLANKS, color)
    for i in range(1, ny - 1):
        for s in (-1, 1): p = m @ Vector((s * w / 2, (i / (ny - 1) - .5) * d, 0)); b.tube([p, p + UP * h], [r, r], 5, PLANKS, color)

# ---------------------------------------------------------------- east asia

def asia_house(seed, w, d, h, roof, wall, upper=False):
    b = Build(seed); b.box(T(0, 0, -.01), w + .012, d + .012, .014, STONE, (.52, .50, .44, 0)); m = T(0, 0, .004)
    b.box(m, w, d, h, PLASTER, wall, top=False)
    for k in (-1, 0, 1):
        for s in (-1, 1): b.box(m @ T(s * w / 2, k * d * .48, 0), .004, .004, h, PLANKS, TIMBER); b.box(m @ T(k * w * .48, s * d / 2, 0), .004, .004, h, PLANKS, TIMBER)
    opening(b, m, 0, -d / 2 - .001, 0, .014, h * .8, -2, (.14, .08, .045, 0)); panes(b, m, w, d, h * .35, 1, 1, (1, 2), (.013, .010), (.60, .50, .32, 0), (1,))
    swept_roof(b, m @ T(0, 0, h), w + .026, d + .026, .024, roof, top=.45 if upper else 0)
    if upper: b.box(m @ T(0, 0, h + .006), w * .62, d * .66, .030, PLASTER, wall, top=False); swept_roof(b, m @ T(0, 0, h + .036), w * .62 + .022, d * .66 + .022, .022, roof)
    return b

def asia_palace():
    """Hall with two eaves on a white terrace"""
    b = Build(110); b.box(T(0, 0, -.01), .236, .216, .020, STONE, (.62, .60, .54, 0)); b.box(T(0, .018, .010), .196, .150, .012, MASONRY, (.80, .77, .70, 0)); m = T(0, .024, .022)
    for i in range(4): b.box(T(0, -.060 - i * .006, .010), .044, .008, .012 - i * .003, MASONRY, (.80, .77, .70, 0))
    b.box(m, .138, .084, .040, PLASTER, LACQUER, top=False); posts(b, m, .160, .104, .040, 8, 5)
    for k in range(-2, 3): opening(b, m, k * .026, -.042, .002, .016, .030, -2, (.13, .075, .04, 0))
    swept_roof(b, m @ T(0, 0, .040), .190, .134, .034, GOLD, top=.40); b.box(m @ T(0, 0, .058), .112, .058, .032, PLASTER, LACQUER, top=False); swept_roof(b, m @ T(0, 0, .088), .150, .094, .044, GOLD)
    for s in (-1, 1): g = T(s * .094, -.040, .010); b.box(g, .030, .044, .024, PLASTER, LACQUER, top=False); swept_roof(b, g @ T(0, 0, .024), .046, .060, .020, GOLD)
    return b

def pagoda():
    b = Build(111); b.tube([(0, 0, -.01), (0, 0, .010)], [.142, .138], 16, STONE, (.52, .50, .44, 0)); b.disc((0, 0, .010), .138, 16, COBBLE, (.58, .56, .50, 0)); b.box(T(0, .020, .008), .100, .100, .012, MASONRY, (.70, .67, .60, 0))
    z, w = .020, .072
    for i in range(5):
        h = .034 - i * .002; m = T(0, .020, z); b.box(m, w, w, h, PLASTER, LACQUER if i % 2 == 0 else shade(LACQUER, 1.1), top=False); posts(b, m, w + .008, w + .008, h, 4, 4)
        for s in (-1, 1): opening(b, m, 0, s * w / 2, .004, .014, h * .66, 2 * s, (.60, .50, .32, 0)); opening(b, m, s * w / 2, 0, .004, .014, h * .66, s, (.60, .50, .32, 0))
        last = i == 4; swept_roof(b, m @ T(0, 0, h), w + .040, w + .040, .034 if last else .016, GREY_TILE, .6, top=0 if last else .60)
        z += h + (0 if last else .009); w -= .0085
    top = Vector((0, .020, z + .034)); b.tube([top - UP * .004, top + UP * .008, top + UP * .008, top + UP * .046], [.005, .005, .0022, .0010], 6, METAL, GOLD)
    for i in range(0 if make_cities.SIMPLE else 4): b.tube([top + UP * (.013 + i * .006), top + UP * (.015 + i * .006)], [.0060 - i * .001] * 2, 7, METAL, GOLD)
    for s in (-1, 1): g = T(s * .090, -.052, .010); b.box(g, .044, .036, .022, PLASTER, WHITEWASH, top=False); swept_roof(b, g @ T(0, 0, .022), .064, .056, .020, GREY_TILE)
    return b

def asia_temple():
    b = Build(112); b.box(T(0, 0, -.01), .176, .186, .016, STONE, (.52, .50, .44, 0)); m = T(0, .034, .006)
    b.box(m, .110, .066, .008, MASONRY, (.72, .69, .62, 0)); k = m @ T(0, 0, .008); b.box(k, .086, .048, .034, PLASTER, WHITEWASH, top=False); posts(b, k, .100, .060, .034, 6, 3); swept_roof(b, k @ T(0, 0, .034), .136, .094, .046, GREEN_TILE)
    opening(b, k, 0, -.024, 0, .018, .028, -2, (.14, .08, .045, 0))
    for s in (-1, 1): b.box(T(s * .024, -.074, .006), .007, .007, .046, PLANKS, LACQUER)
    b.box(T(0, -.074, .044), .066, .006, .005, PLANKS, LACQUER); b.box(T(0, -.074, .053), .082, .009, .006, PLANKS, LACQUER)
    for x, y in ((-.060, -.040), (.062, -.030), (-.066, -.078)): b.box(T(x, y, .006), .004, .004, .012, BARK, (.20, .14, .09, 0)); b.cone((x, y, .014), .017, .024, 7, LEAVES, (.10, .15, .05, 0))
    return b

# ---------------------------------------------------------------- north africa and middle east

def merlons(b, m, w, d, h, color):
    b.box(m @ T(0, 0, h - .001), w - .006, d - .006, .0012, DIRT, shade(color, .8))
    for s in (-1, 1): b.box(m @ T(s * (w / 2 - .0015), 0, h), .003, d, .006, PLASTER, color); b.box(m @ T(0, s * (d / 2 - .0015), h), w - .006, .003, .006, PLASTER, color)

def east_house(seed, parts, dome_at=None):
    b = Build(seed)
    for x, y, w, d, h, c in parts:
        m = T(x, y, -.006); b.box(m, w, d, h + .006, PLASTER, c, .16, top=False); merlons(b, m, w, d, h + .006, c); panes(b, T(x, y, 0), w, d, h * .58, 1, 1, (2, 2), (.006, .010))
    x, y, w, d, h, c = parts[0]; opening(b, T(x, y, 0), 0, -d / 2, 0, .013, .022, -2, (.12, .20, .22, 0))
    b.wall([Vector(p) for p in ((x - .012, y - d / 2 - .016, .020), (x + .012, y - d / 2 - .016, .020), (x + .012, y - d / 2, .026), (x - .012, y - d / 2, .026))], CLOTH, b.rnd.choice([(.50, .16, .10, 0), (.60, .46, .20, 0), (.18, .30, .34, 0)]))
    if dome_at: x, y, z, r, color = dome_at; b.tube([(x, y, z), (x, y, z + .006)], [r * 1.05, r * 1.02], 9, PLASTER, CLAYEY); dome(b, T(x, y, z + .006), r, .95, PLASTER, color, 9, 4, False)
    return b

def ziggurat():
    b = Build(120); b.box(T(0, 0, -.01), .226, .216, .018, MASONRY, shade(OCHRE, .85)); z = .008
    for w, d, h, c in ((.196, .170, .040, OCHRE), (.142, .118, .034, SAND), (.092, .074, .030, OCHRE)):
        m = T(0, .018, z); b.box(m, w, d, h, MASONRY, c, .16, taper=.93)
        for i in range(0 if make_cities.SIMPLE else 7):
            for s in (-1, 1): b.box(m @ T((i / 6 - .5) * w * .9, s * d * .485, 0), .006, .006, h * .98, MASONRY, shade(c, 1.06), taper=.8)
        z += h
    b.box(T(0, .018, z), .050, .040, .026, PLASTER, TURQUOISE); opening(b, T(0, .018, z), 0, -.020, 0, .014, .020, -2)
    n = 12
    for i in range(n): b.box(T(0, -.108 + i * .0066, .006), .026, .0070, .004 + i * .0066, MASONRY, shade(SAND, 1.08))
    for s in (-1, 1): p = Vector((s * .098, -.086, .006)); b.tube([p, p + UP * .040], [.004, .003], 6, PLASTER, CLAYEY); b.box(Matrix.Translation(p + UP * .040), .010, .010, .008, METAL, GOLD)
    return b

def mosque():
    """Domed hall behind a court with arcades, and two minarets"""
    b = Build(121); b.box(T(0, 0, -.01), .232, .232, .016, COBBLE, (.68, .60, .46, 0)); m = T(0, .040, .006)
    b.box(m, .150, .096, .050, MASONRY, CLAYEY, .16); merlons(b, m, .150, .096, .050, CLAYEY); b.box(m @ T(0, 0, .050), .078, .078, .016, MASONRY, CLAYEY)
    b.tube([(0, .040, .070), (0, .040, .088)], [.038, .037], 14, PLASTER, CLAYEY); dome(b, T(0, .040, .088), .039, 1.10, TILES, TURQUOISE, 14, 5)
    for s in (-1, 1): dome(b, T(s * .054, .040, .056), .017, .95, TILES, TURQUOISE, 9, 4, False)
    b.box(m @ T(0, -.050, 0), .040, .010, .064, MASONRY, shade(CLAYEY, 1.04)); opening(b, m, 0, -.055, 0, .022, .042, -2, (.10, .17, .19, 0))
    for s in (-1, 1):
        b.box(T(s * .072, -.050, .004), .012, .090, .024, PLASTER, CLAYEY)
        for i in range(4): opening(b, T(s * .066, -.050, .004), 0, (i - 1.5) * .021, 0, .013, .018, -s)
    b.box(T(0, -.100, .004), .156, .012, .024, PLASTER, CLAYEY); opening(b, T(0, -.106, .004), 0, 0, 0, .020, .021, -2, (.10, .17, .19, 0))
    b.tube([(0, -.050, .004), (0, -.050, .012)], [.014, .014], 8, MASONRY, MARBLE); b.disc((0, -.050, .0122), .011, 8, METAL, (.06, .12, .14, 0))
    for s in (-1, 1):
        p = Vector((s * .092, .000, .004)); b.box(Matrix.Translation(p), .022, .022, .050, MASONRY, CLAYEY); b.tube([p + UP * .050, p + UP * .128], [.0088, .0072], 8, MASONRY, CLAYEY); b.tube([p + UP * .126, p + UP * .132], [.0120, .0120], 8, PLASTER, CLAYEY)
        b.tube([p + UP * .132, p + UP * .158], [.0058, .0052], 7, PLASTER, CLAYEY); b.cone(p + UP * .158, .0082, .026, 7, TILES, TURQUOISE)
    return b

def bazaar():
    b = Build(122); b.box(T(0, 0, -.01), .180, .170, .014, COBBLE, (.62, .52, .38, 0)); b.box(T(0, 0, .004), .150, .100, .032, PLASTER, SAND, top=False); merlons(b, T(0, 0, .004), .150, .100, .032, SAND)
    for i in range(4):
        for j in range(2): dome(b, T((i - 1.5) * .034, (j - .5) * .044, .036), .0145, .75, PLASTER, CLAYEY, 8, 3, False)
    for i in range(5): opening(b, T(0, 0, .004), (i - 2) * .029, -.050, 0, .017, .024, -2)
    for i, c in enumerate(((.50, .16, .10, 0), (.62, .50, .22, 0), (.17, .30, .36, 0), (.50, .16, .10, 0), (.62, .50, .22, 0))):
        x = (i - 2) * .034; q = [Vector(p) for p in ((x - .014, -.084, .020), (x + .014, -.084, .020), (x + .014, -.058, .027), (x - .014, -.058, .027))]; b.wall(q, CLOTH, c); b.wall(q[::-1], CLOTH, shade(c, .6))
        for s in (-1, 1): b.box(T(x + s * .013, -.083, .003), .002, .002, .018, PLANKS, TIMBER)
        b.box(T(x, -.070, .003), .020, .012, .009, PLANKS, (.40, .28, .16, 0))
    return b

# ---------------------------------------------------------------- central and south america

def stepped(b, m, w, d, levels, h, color, inset=.012):
    for i in range(levels): b.box(m @ T(0, 0, i * h), w - 2 * i * inset, d - 2 * i * inset, h, STONE, shade(color, 1 - .06 * (i % 2)), .16)
    return m @ T(0, 0, levels * h)

def maya_house(seed, w, d):
    b = Build(seed); m = stepped(b, T(0, 0, -.008), w + .020, d + .020, 2, .008, GREY_STONE, .004); wall = b.rnd.choice([(.72, .63, .48, 0), (.66, .53, .38, 0), (.56, .27, .16, 0)])
    b.box(m, w, d, .026, PLASTER, wall, top=False); pitched(b, m, w, d, .026, w * .78, THATCH, b.rnd.choice([THATCHED, (.44, .33, .18, 0)]), PLANKS, TIMBER, .010, .009, w * .5); opening(b, m, 0, -d / 2 - .001, 0, .013, .021, -2)
    return b

def maya_palace():
    """Long stone house with a painted frieze"""
    b = Build(132); m = stepped(b, T(0, 0, -.008), .066, .092, 3, .007, LIME, .004); b.box(m, .044, .070, .022, STONE, LIME, .16); b.box(m @ T(0, 0, .022), .050, .076, .010, PLASTER, (.46, .15, .10, 0)); b.box(m @ T(0, 0, .032), .046, .072, .004, STONE, LIME)
    for k in (-1, 0, 1):
        for s in (-1, 1): opening(b, m, s * .022, k * .020, 0, .010, .016, s)
    return b

def step_pyramid():
    b = Build(130); b.box(T(0, 0, -.01), .236, .236, .014, COBBLE, (.60, .55, .44, 0)); m = stepped(b, T(0, .008, .004), .190, .190, 6, .021, LIME, .0135)
    for a in range(4):
        k = T(0, .008, .004) @ R(a * 90)
        for i in range(12): z = i * .0105; y = -.095 - .007 + z * .643; b.box(k @ T(0, y + .010, 0), .036, .020, z + .0105, STONE, shade(LIME, 1.10))
        for s in (-1, 1): b.wall([k @ Vector(p) for p in ((s * .018 - .003, -.106, .002), (s * .018 + .003, -.106, .002), (s * .018 + .003, -.021, .130), (s * .018 - .003, -.021, .130))], STONE, shade(LIME, .85))
    b.box(m, .040, .036, .024, STONE, LIME); b.box(m @ T(0, 0, .024), .044, .040, .007, PLASTER, (.46, .15, .10, 0)); b.box(m @ T(0, .006, .031), .030, .008, .016, STONE, LIME); opening(b, m, 0, -.018, 0, .012, .018, -2)
    return b

def ball_court():
    b = Build(131); b.box(T(0, 0, -.01), .170, .190, .013, STONE, (.60, .55, .44, 0)); b.box(T(0, 0, .0032), .050, .150, .0010, WHITE, LAWN)
    for s in (-1, 1):
        k = T(s * .052, 0, .003); b.box(k, .046, .140, .010, STONE, LIME); b.box(k @ T(s * .007, 0, .010), .032, .140, .014, STONE, shade(LIME, .94)); b.box(k @ T(s * .014, 0, .024), .018, .130, .008, STONE, LIME)
        ring = [Vector((s * .036, .009 * math.cos(q * math.pi / 4), .030 + .009 * math.sin(q * math.pi / 4))) for q in range(9)]; b.tube(ring, [.0022] * 9, 5, STONE, GREY_STONE)
    b.box(T(0, .082, .003), .070, .020, .018, STONE, LIME); b.box(T(0, .084, .021), .040, .012, .014, PLASTER, (.46, .15, .10, 0))
    return b

def everything():
    return dict(
        asia_house0=made(asia_house, 100, .046, .064, .028, GREY_TILE, WHITEWASH), asia_house1=made(asia_house, 101, .042, .054, .026, DARK_TILE, (.56, .42, .28, 0), True), asia_house2=made(asia_house, 102, .052, .044, .026, GREY_TILE, (.70, .62, .50, 0)),
        asia_palace=made(asia_palace), pagoda=made(pagoda), asia_temple=made(asia_temple),
        east_house0=made(east_house, 113, ((0, 0, .054, .066, .036, SAND), (.008, .014, .032, .034, .058, CLAYEY))), east_house1=made(east_house, 114, ((0, 0, .056, .060, .034, CLAYEY),), (.004, .008, .034, .017, WHITEWASH)),
        east_house2=made(east_house, 115, ((-.008, -.006, .044, .054, .046, OCHRE), (.018, .018, .030, .034, .028, SAND))), ziggurat=made(ziggurat), mosque=made(mosque), bazaar=made(bazaar),
        maya_house0=made(maya_house, 116, .042, .066), maya_house1=made(maya_house, 119, .046, .050), maya_palace=made(maya_palace), step_pyramid=made(step_pyramid), ball_court=made(ball_court))

if __name__ == '__main__':
    models = [(f'{name}_lod0', b) for name, b in everything().items()]
    make_cities.SIMPLE = True
    models += [(f'{name}_lod1', b) for name, b in everything().items()]
    export('styles', models)
