"""Generates resources/models3d/resources.glb: blender --background --factory-startup --python make_resources.py

What bonus, luxury and strategic resources look like on the map. Scenery.kt scatters several of each over a tile.
Sizes are those of the animals in make_structures.py: larger than life next to buildings, or one would not see them.
"""
import math, os, sys
sys.path.append(os.path.dirname(os.path.abspath(__file__)))
from make_structures import *

def beast(body, dark, length=.040, height=.030, girth=.0085, neck=.4, head=.010, leg=.0030, horns=None, mane=None, tail=None, hump=0.0, trunk=False):
    """Standing and looking to -y. neck is how much the head is above the back, relative to the height."""
    b = Build(5); half = length * .42; back = height * .72
    spine = [(0, half, back * .96), (0, half * .72, back), (0, 0, back * .97), (0, -half * .62, back + hump * .6), (0, -half, back + hump * .2)]
    b.tube(spine, [girth * .45, girth, girth * .96, girth * (1.06 + hump * 40), girth * .6], 7, CLOTH, body)
    top = Vector((0, -half * 1.42, back + height * neck)); b.tube([Vector((0, -half * .80, back + .001)), top], [girth * .72, girth * .42], 6, CLOTH, body)
    nose = top + Vector((0, -head * 1.5, -head * .55)); b.tube([top + Vector((0, head * .3, head * .1)), top + Vector((0, -head * .5, 0)), nose], [head * .34, head * .46, head * .26], 6, CLOTH, dark if trunk else body)
    for x in (-1, 1):
        for y in (-.76, .74):
            p = Vector((x * girth * .55, half * y, back)); b.tube([p, Vector((p.x, p.y + (.002 if y > 0 else 0), height * .32)), Vector((p.x, p.y, 0))], [leg * 1.6, leg, leg * .9], 5, CLOTH, dark)
        b.cone(top + Vector((x * head * .25, head * .15, head * .30)), head * .14, head * .5, 4, CLOTH, dark)
        if horns:
            p = top + Vector((x * head * .2, 0, head * .3))
            if horns == 'antlers':
                q = p + Vector((x * .006, .004, .011)); beam(b, p, q, .0007, PLANKS, (.45, .34, .22, 0)); beam(b, q, q + Vector((x * .002, -.005, .007)), .0006, PLANKS, (.45, .34, .22, 0)); beam(b, (p + q) / 2, (p + q) / 2 + Vector((x * .001, -.006, .005)), .0006, PLANKS, (.45, .34, .22, 0))
            if horns == 'horns': beam(b, p, p + Vector((x * .0045, -.001, .0040)), .0009, PLASTER, (.60, .55, .44, 0))
            if horns == 'tusks': q = nose + Vector((x * .003, .003, 0)); b.tube([q, q + Vector((x * .001, -.006, -.004)), q + Vector((x * .001, -.011, -.002))], [.0012, .0010, .0004], 5, PLASTER, (.80, .75, .62, 0))
    if trunk:
        b.tube([nose + Vector((0, .002, .001)), nose + Vector((0, -.004, -.007)), nose + Vector((0, -.004, -.017))], [.0030, .0024, .0015], 6, CLOTH, body)
        for x in (-1, 1):
            q = [top + Vector(v) for v in ((x * .003, .002, .003), (x * .012, .005, .003), (x * .011, .005, -.008), (x * .004, .002, -.007))]; b.wall(q, CLOTH, dark); b.wall(q[::-1], CLOTH, dark)
    if mane:
        q = [Vector((0, -half * .55, back + girth * .8)), top + Vector((0, head * .2, head * .75)), top + Vector((0, head * .9, head * .1)), Vector((0, -half * .30, back + girth * .7))]; b.wall(q, CLOTH, mane); b.wall(q[::-1], CLOTH, mane)
    if tail: b.tube([(0, half, back), (0, half + .004, back - .004), (0, half + .004, back * .35)], [.0014, .0022, .0008], 5, CLOTH, tail)
    b.occlude(.85, .03); return b

def fox():
    b = beast((.42, .17, .06, 0), (.12, .06, .035, 0), .026, .016, .0045, .25, .0065, .0015); b.tube([(0, .010, .011), (0, .018, .010), (0, .026, .011)], [.0015, .0036, .0010], 6, CLOTH, (.48, .22, .09, 0)); return b

def fish():
    """Some jumping out of the water"""
    b = Build(7); c = (.42, .48, .52, 0)
    for x, y, turn, tall in ((0, 0, 0, .020), (.034, .022, 25, .014), (-.030, .030, -20, .015)):
        m = T(x, y) @ R(turn); arc = [m @ Vector((0, (t - .5) * .040, tall * (1 - (2 * t - 1) ** 2) + .001)) for t in (0, .2, .45, .75, 1)]; b.tube(arc, [.0012, .0044, .0056, .0034, .0008], 6, METAL, c)
        e = arc[-1]; b.wall([e, e + m.to_3x3() @ Vector((.005, .008, .002)), e + m.to_3x3() @ Vector((-.005, .008, .002))], METAL, c); b.wall([e, e + m.to_3x3() @ Vector((-.005, .008, .002)), e + m.to_3x3() @ Vector((.005, .008, .002))], METAL, c)
        b.disc(m @ Vector((0, -.022, .0012)), .008, 9, WHITE, (.52, .60, .62, 0))
    return b

def whale():
    b = Build(8); c = (.10, .125, .15, 0); b.tube([(0, -.080, .004), (0, -.062, .012), (0, -.025, .018), (0, .020, .012), (0, .050, .002)], [.010, .022, .026, .016, .008], 9, PLASTER, c); b.cone((0, .012, .024), .005, .010, 5, PLASTER, c)
    t = Vector((0, .082, .026)); b.tube([(0, .070, -.006), (0, .078, .012), t], [.007, .005, .003], 6, PLASTER, c)
    for x in (-1, 1): q = [t, t + Vector((x * .010, -.002, .008)), t + Vector((x * .028, .008, .012)), t + Vector((x * .012, .010, .006))]; b.wall(q, PLASTER, c); b.wall(q[::-1], PLASTER, c)
    for x in (-1, 0, 1): b.tube([(x * .002, -.045, .040), (x * .005, -.043, .058), (x * .013, -.040, .062)], [.0016, .0024, .0050], 5, WHITE, (.70, .76, .78, 0))
    return b

def crab():
    b = Build(9); c = (.52, .17, .07, 0); b.box(T(0, 0, -.004), .034, .024, .010, STONE, (.30, .28, .25, 0), taper=.7); dome(b, T(0, 0, .009) @ Matrix.Scale(1.4, 4, (1, 0, 0)), .0075, .006, PLASTER, c, 8, 3)
    for x in (-1, 1):
        for i in range(3): beam(b, (x * .008, (i - 1) * .004, .011), (x * .017, (i - 1) * .008, .006), .0008, PLASTER, c)
        beam(b, (x * .007, -.005, .011), (x * .012, -.013, .012), .0012, PLASTER, c); b.box(T(x * .012, -.016, .010), .005, .008, .004, PLASTER, c)
    return b

def ore(stone, vein, shiny=False, seed=1, crystals=0):
    """Outcrop with what is worth digging for"""
    b = Build(20 + seed)
    for i in range(5):
        a = i * 1.26 + b.rnd.uniform(-.3, .3); r = 0 if i == 0 else b.rnd.uniform(.020, .032); s = .019 if i == 0 else b.rnd.uniform(.009, .014)
        m = T(r * math.cos(a), r * math.sin(a), -.004) @ R(b.rnd.uniform(0, 90)) @ R(b.rnd.uniform(-14, 14), 'X'); b.box(m, s * 1.7, s * 1.4, s * 1.5, ROCK, stone, .3, taper=.62)
        for k in range(3 if i == 0 else 2):
            q = m @ R(k * 120 + 40 * i) @ T(s * .62, b.rnd.uniform(-.4, .4) * s, s * b.rnd.uniform(.45, 1.0)) @ R(b.rnd.uniform(0, 60), 'Y'); b.box(q, s * .50, s * .62, s * .42, METAL if shiny else ROCK, vein, .5, taper=.6)
    for i in range(crystals):
        a = i * 2.4; p = Vector((.012 * math.cos(a), .012 * math.sin(a), .012)); d = Vector((math.cos(a) * .5, math.sin(a) * .5, 1)).normalized(); b.tube([p, p + d * .014, p + d * .020], [.0034, .0034, .0002], 5, METAL, ((.14, .34, .44, 0), (.40, .12, .30, 0), (.16, .38, .20, 0))[i % 3])
    b.occlude(.8, .03); return b

def blocks(color):
    b = Build(40)
    for x, y, z, a in ((0, 0, 0, 8), (.030, .008, 0, -20), (-.026, .014, 0, 35), (.006, .004, .015, 24), (-.014, -.026, 0, -8)): b.box(T(x, y, z - .003) @ R(a), .024, .017, .017, MASONRY if z else ROCK, color, .4)
    b.occlude(.8, .03); return b

def pool(color):
    b = Build(41); b.disc((0, 0, .0035), .040, 12, METAL, color); b.disc((.034, .020, .0030), .020, 9, METAL, color)
    for i in range(6): a = i * 1.1; b.box(T(.043 * math.cos(a), .043 * math.sin(a), -.003) @ R(i * 40), .012, .009, .009, ROCK, (.24, .21, .17, 0), taper=.6)
    return b

GREENS = [(.085, .135, .040, 0), (.110, .150, .045, 0), (.070, .120, .035, 0)]
def shrub(b, x, y, r, h, green, dots=None, count=7, size=.0032, cell=LEAVES):
    dome(b, T(x, y, h * .30), r, h * .70, cell, green, 7, 3); b.box(T(x, y, -.003), r * .35, r * .35, h * .45, BARK, (.20, .14, .09, 0))
    if dots:
        for i in range(count):
            a, t = i * 2.4 + x * 90, .25 + .55 * ((i * .37) % 1); rr = r * math.cos(t * 1.3) * 1.02
            p = Vector((x + rr * math.cos(a), y + rr * math.sin(a), h * .30 + h * .70 * math.sin(t * 1.3))); b.box(Matrix.Translation(p - UP * size / 2) @ R(i * 30), size, size, size, WHITE, dots, taper=.7)

def crop(kind):
    b = Build(60)
    spots = [(-.024, -.014), (.020, -.022), (.028, .016), (-.012, .024), (.002, .000)]
    if kind == 'cotton':
        for x, y in spots: shrub(b, x, y, .010, .020, GREENS[1], (.80, .78, .72, 0), 9, .0048)
    if kind == 'dyes':
        for i, (x, y) in enumerate(spots): shrub(b, x, y, .010, .017, GREENS[i % 3], ((.42, .07, .22, 0), (.17, .13, .42, 0), (.55, .30, .05, 0))[i % 3], 10, .0044)
    if kind == 'spices':
        for i, (x, y) in enumerate(spots): shrub(b, x, y, .009, .022, GREENS[2], (.55, .16, .05, 0), 9, .0034)
    if kind == 'cocoa':
        for x, y in spots[:3]: shrub(b, x, y, .015, .042, GREENS[2], (.36, .16, .06, 0), 6, .0056)
    if kind == 'citrus':
        for x, y in spots[:3]: shrub(b, x, y, .016, .038, GREENS[0], (.72, .36, .05, 0), 9, .0056)
    if kind == 'silk':
        for x, y in spots[:3]: shrub(b, x, y, .015, .036, GREENS[1], (.76, .72, .60, 0), 7, .0044)
    if kind == 'incense':
        for x, y in spots[:3]: shrub(b, x, y, .013, .034, (.17, .17, .09, 0), (.58, .44, .20, 0), 6, .0038)
    if kind == 'truffles':
        for x, y in spots:
            b.tube([(x, y, -.002), (x, y, .007)], [.0024, .0020], 5, PLASTER, (.62, .54, .42, 0)); dome(b, T(x, y, .006), .0068, .0055, CLOTH, (.24, .13, .075, 0), 7, 3)
    if kind == 'sugar':
        for i in range(11):
            a = i * 2.4; r = .009 * math.sqrt(i); p = Vector((r * math.cos(a), r * math.sin(a), -.002)); b.tube([p, p + Vector((.002, 0, .036))], [.0016, .0013], 4, PLANKS, (.32, .30, .12, 0))
            for k in range(3): d = Vector((math.cos(a + k * 2.1), math.sin(a + k * 2.1), 0)); q = [p + Vector((0, 0, .028)), p + d * .012 + UP * .042, p + d * .020 + UP * .032]; b.wall(q, LEAVES, GREENS[1]); b.wall(q[::-1], LEAVES, GREENS[1])
    if kind == 'wine':
        for y in (-.024, 0, .024):
            for x in (-.030, .030): b.box(T(x, y, -.003), .0022, .0022, .022, PLANKS, (.30, .21, .13, 0))
            b.box(T(0, y, .009), .056, .0066, .010, LEAVES, GREENS[0], .3)
            for i in range(6): b.box(T((i - 2.5) * .010, y - .0042 + (i % 2) * .0084, .008), .0034, .0034, .0050, WHITE, (.16, .035, .13, 0), taper=.6)
    if kind == 'wheat':
        for i in range(16):
            a = i * 2.4; r = .0085 * math.sqrt(i); p = Vector((r * math.cos(a), r * math.sin(a), -.002)); d = Vector((math.cos(a) * .004, math.sin(a) * .004, .024)); beam(b, p, p + d, .0008, PLANKS, (.56, .42, .15, 0)); b.tube([p + d, p + d * 1.18, p + d * 1.42], [.0008, .0024, .0006], 5, THATCH, (.68, .49, .16, 0))
    b.occlude(.85, .03); return b

def dead_tree(seed):
    """What fallout leaves of a forest"""
    b = Build(70 + seed); c = (.115, .100, .088, 0); h = (.120, .090, .055)[seed]; lean = Vector((b.rnd.uniform(-.014, .014), b.rnd.uniform(-.014, .014), h))
    b.tube([Vector((0, 0, -.01)), lean * .5, lean], [.0062, .0044, .0014 if seed < 2 else .0036], 5, BARK, c)
    for i in range((5, 4, 1)[seed]):
        a, t = i * 2.4 + seed, .38 + .13 * i; p = lean * t; q = p + Vector((math.cos(a) * .030, math.sin(a) * .030, .020)) * (1.25 - t); beam(b, p, q, .0015, BARK, c); beam(b, q, q + Vector((math.cos(a + .6) * .010, math.sin(a + .6) * .010, .010)), .0009, BARK, c)
    return b

STONES = (.27, .245, .21, 0)
def everything():
    return dict(
        horse=beast((.24, .11, .05, 0), (.07, .04, .025, 0), .040, .034, .0080, .36, .0105, .0021, mane=(.05, .03, .02, 0), tail=(.05, .03, .02, 0)), horse_white=beast((.60, .56, .49, 0), (.34, .31, .27, 0), .040, .034, .0080, .36, .0105, .0021, mane=(.45, .41, .35, 0), tail=(.45, .41, .35, 0)),
        deer=beast((.33, .19, .09, 0), (.16, .095, .05, 0), .034, .030, .0062, .44, .0085, .0016, 'antlers'), bison=beast((.13, .075, .042, 0), (.055, .034, .022, 0), .044, .030, .0110, .02, .0130, .0026, 'horns', tail=(.055, .034, .022, 0), hump=.008),
        elephant=beast((.21, .195, .18, 0), (.16, .148, .138, 0), .056, .050, .0150, .20, .0170, .0050, 'tusks', trunk=True), fox=fox(), fish=fish(), whale=whale(), crab=crab(),
        iron=ore(STONES, (.36, .13, .055, 0), seed=1), coal=ore((.15, .14, .13, 0), (.028, .028, .032, 0), True, 2), copper=ore(STONES, (.44, .22, .10, 0), True, 3), aluminum=ore(STONES, (.52, .54, .56, 0), True, 4), uranium=ore((.22, .23, .19, 0), (.27, .40, .09, 0), seed=5),
        gold=ore(STONES, (.80, .54, .11, 0), True, 6), silver=ore(STONES, (.66, .68, .70, 0), True, 7), gems=ore(STONES, (.30, .28, .26, 0), seed=8, crystals=9), salt=ore((.66, .62, .58, 0), (.80, .77, .74, 0), seed=9),
        marble=blocks((.80, .77, .71, 0)), stone=blocks((.46, .43, .37, 0)), oil=pool((.018, .017, .018, 0)), toxic=pool((.30, .34, .060, 0)), dead_tree0=dead_tree(0), dead_tree1=dead_tree(1), dead_tree2=dead_tree(2),
        **{kind: crop(kind) for kind in 'cotton dyes spices cocoa citrus silk incense truffles sugar wine wheat'.split()})

if __name__ == '__main__': export('resources', [(f'{name}_lod0', b) for name, b in everything().items()])
