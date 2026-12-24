"""Generates works.glb (improvements) and wonders.glb: blender --background --factory-startup --python make_structures.py

Improvements are kits of small parts, which the game spreads over a tile so that each stands on the ground below it.
Fronts face -y, which is towards the default camera.
"""
import math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from make_models import *

def T(x, y, z=0): return Matrix.Translation((x, y, z))
def R(degrees, axis='Z'): return Matrix.Rotation(math.radians(degrees), 4, axis)
I = Matrix.Identity(4)
WOOD, DARK_WOOD, PALE_WOOD = (.30, .185, .095, 0), (.15, .090, .050, 0), (.50, .35, .20, 0)
STEEL, RUST, BRICK = (.30, .31, .33, 0), (.36, .15, .075, 0), (.46, .17, .10, 0)
CANVAS = [(.80, .72, .55, 0), (.70, .28, .18, 0), (.30, .42, .50, 0), (.76, .58, .26, 0)]
GREY_STONE = (.52, .50, .46, 0)
GOLD = (.95, .62, .13, 0)

def beam(b, p, q, r, cell=PLANKS, color=WOOD, sides=4):
    p, q = Vector(p), Vector(q)
    m = Matrix.Translation(p) @ (q - p).to_track_quat('Z', 'Y').to_matrix().to_4x4()
    b.box(m, r * 2, r * 2, (q - p).length, cell, color)

def dome(b, m, radius, height, cell, color, sides=14, rings=5):
    def at(i, k):
        t, a = math.pi / 2 * i / rings, 2 * math.pi * k / sides
        return Vector((radius * math.cos(t) * math.cos(a), radius * math.cos(t) * math.sin(a), height * math.sin(t)))
    for i in range(rings):
        for k in range(sides):
            q = [at(i, k), at(i, k + 1), at(i + 1, k + 1), at(i + 1, k)]
            n = [Vector((v.x / radius, v.y / radius, v.z / height)).normalized() for v in q]
            if i == rings - 1: q, n = q[:3], n[:3]
            uv = [(k / sides, 1 - i / rings), ((k + 1) / sides, 1 - i / rings), ((k + 1) / sides, 1 - (i + 1) / rings), (k / sides, 1 - (i + 1) / rings)]
            b.face([m @ v for v in q], uv[:len(q)], cell, color, n)

def drum(b, m, r0, r1, h, cell, color, sides=12, top=True):
    c = [m @ Vector((0, 0, z)) for z in (0, h)]
    b.tube(c, [r0, r1], sides, cell, color)
    if top: b.disc(c[1], r1, sides, cell, color)

def columns(b, m, count, length, height, r=.006, color=MARBLE):
    for i in range(count):
        c = m @ Vector(((i / (count - 1) - .5) * length, 0, 0))
        b.tube([c, c + UP * height], [r, r * .8], 7, PLASTER, color)

def tent(b, m, w, d, h, color):
    a, y = w / 2, d / 2
    A, B, C = [Vector(p) for p in ((-a, -y, 0), (a, -y, 0), (0, -y, h))]
    D, E, F = [v + Vector((0, d, 0)) for v in (A, B, C)]
    for q in ([B, E, F, C], [D, A, C, F]): b.wall([m @ v for v in q], CLOTH, color)
    b.wall([m @ v for v in (E, D, F)], CLOTH, color)
    b.wall([m @ v for v in (A, B, C)], CLOTH, tuple(c * .8 for c in color[:3]) + (0,))
    o = Vector((0, -.0015, 0))
    b.wall([m @ (v + o) for v in (A * .45 + Vector((0, -y * .55, 0)), B * .45 + Vector((0, -y * .55, 0)), C * .75 + Vector((0, -y * .25, 0)))], CLOTH, DARK)
    beam(b, m @ Vector((0, -y - .008, h)), m @ Vector((0, y + .008, h)), .0025)

def shed(b, m, w, d, h, rise, wall=WOOD, roof=(.36, .30, .22, 0), cell=PLANKS, roof_cell=THATCH):
    b.box(m, w, d, h, cell, wall, top=False)
    a, y, o = w / 2 + .010, d / 2 + .010, .006
    for s in (-1, 1):
        g = [m @ Vector(q) for q in ((-w / 2, s * d / 2, h), (w / 2, s * d / 2, h), (0, s * d / 2, h + rise))]
        b.wall(g if s < 0 else [g[1], g[0], g[2]], cell, wall)
        q = [Vector((s * a, -y, h - .010 * rise / w)), Vector((s * a, y, h - .010 * rise / w)), Vector((0, y, h + rise)), Vector((0, -y, h + rise))]
        if s < 0: q = [q[1], q[0], q[3], q[2]]
        b.wall([m @ (v + UP * o) for v in q], roof_cell, roof)
        b.wall([m @ v for v in q][::-1], PLANKS, DARK_WOOD)

def barn():
    b = Build(1)
    shed(b, I, .085, .125, .055, .042, (.42, .13, .085, 0), (.33, .27, .20, 0))
    opening(b, I, 0, -.0625, 0, .036, .040, -2, (.62, .52, .38, 0)); opening(b, I, 0, -.0632, .002, .028, .034, -2)
    drum(b, T(.070, .03), .020, .020, .085, PLANKS, PALE_WOOD, top=False); b.cone((.070, .03, .085), .024, .026, 12, THATCH, (.40, .32, .22, 0))
    return b

def haystack():
    b = Build(2)
    drum(b, I, .026, .029, .024, THATCH, (.78, .58, .24, 0), 9, False); b.cone((0, 0, .024), .030, .030, 9, THATCH, (.80, .60, .26, 0))
    return b

def fence():
    b = Build(3)
    for i in range(4): b.box(T(-.075 + i * .05, 0, -.03), .007, .007, .068, PLANKS, WOOD)
    for z in (.012, .027): b.box(T(0, 0, z), .160, .004, .006, PLANKS, PALE_WOOD)
    return b

def animal(body, dark, size, woolly):
    b = Build(4)
    dome(b, T(0, 0, .016 * size) @ Matrix.Scale(1.7, 4, (0, 1, 0)), .011 * size, .013 * size, CLOTH if woolly else PLASTER, body, 7, 3)
    b.box(T(0, 0, .010 * size), .019 * size, .034 * size, .008 * size, CLOTH if woolly else PLASTER, body)
    b.box(T(0, -.023 * size, .017 * size), .009 * size, .013 * size, .010 * size, PLASTER, dark)
    for x in (-1, 1):
        for y in (-1, 1): b.box(T(x * .007 * size, y * .012 * size), .004 * size, .004 * size, .012 * size, PLASTER, dark)
    return b

def mine():
    b = Build(5)
    # Heap of rock the gallery leads into
    grid = 9
    def ground(x, y): return max(0, .115 * (1 - (x / .115) ** 2) * (1 - ((y - .035) / .10) ** 2) + .022 * noise.noise(Vector((x * 26, y * 26, 3))))
    pts = [[Vector(((i / grid - .5) * .24, -.055 + j / grid * .19, 0)) for i in range(grid + 1)] for j in range(grid + 1)]
    for row in pts:
        for p in row: p.z = ground(p.x, p.y) - .012
    for j in range(grid):
        for i in range(grid):
            q = [pts[j][i], pts[j][i + 1], pts[j + 1][i + 1], pts[j + 1][i]]
            b.wall(q, ROCK, tuple(c * b.rnd.uniform(.85, 1.1) for c in (.36, .31, .26)) + (0,), .16)
    m = T(0, -.052)
    b.box(m, .070, .050, .058, ROCK, (.33, .29, .24, 0))
    opening(b, m, 0, -.025, 0, .036, .040, -2, (.012, .010, .008, 0))
    for x in (-1, 1): b.box(m @ T(x * .022, -.030), .009, .009, .046, PLANKS, WOOD)
    b.box(m @ T(0, -.030, .046), .066, .012, .010, PLANKS, WOOD)
    b.wall([Vector(p) for p in ((-.013, -.17, .004), (.013, -.17, .004), (.013, -.077, .004), (-.013, -.077, .004))], RAIL, (.8, .75, .7, 0), .12)
    b.occlude(.8, .08)
    return b

def cart():
    b = Build(6)
    b.box(T(0, 0, .009), .024, .036, .017, PLANKS, DARK_WOOD, taper=1.25, top=False)
    b.box(T(0, 0, .018), .025, .036, .010, ROCK, (.24, .20, .17, 0), taper=.5)
    for x in (-1, 1):
        for y in (-1, 1): b.box(T(x * .013, y * .011), .004, .010, .010, METAL, STEEL)
    return b

def headframe():
    b = Build(7)
    for x in (-1, 1):
        for y in (-1, 1): beam(b, (x * .030, y * .030, 0), (x * .010, y * .010, .135), .0035)
    for z, r in ((.045, .024), (.090, .017)):
        for x, y, u, v in ((-1, -1, 1, -1), (1, -1, 1, 1), (1, 1, -1, 1), (-1, 1, -1, -1)): beam(b, (x * r, y * r, z), (u * r, v * r, z), .0025)
    drum(b, T(-.004, 0, .142) @ R(90, 'Y'), .018, .018, .008, METAL, STEEL, 10)
    b.box(T(0, 0, .130), .034, .034, .005, PLANKS, WOOD)
    shed(b, T(.075, .01), .05, .06, .034, .020)
    beam(b, (.055, 0, .040), (.010, 0, .140), .0018, METAL, STEEL)
    return b

def quarry():
    b = Build(8)
    pale = (.72, .66, .56, 0)
    # Benches cut into a slope
    for i in range(4):
        w, y, h = .30 - i * .035, .02 + i * .032, .024 + i * .024
        for k in range(4):
            dx = w / 4
            b.box(T(-w / 2 + dx * (k + .5), y + .045 + b.rnd.uniform(-.006, .006), -.03), dx * .985, .09, h + .03 + b.rnd.uniform(-.004, .004), MASONRY if i % 2 else ROCK,
                  tuple(c * b.rnd.uniform(.86, 1.06) for c in pale[:3]) + (0,))
    for i in range(9):
        b.box(T(b.rnd.uniform(-.13, .13), b.rnd.uniform(-.10, .01)) @ R(b.rnd.uniform(0, 90)), .026, .018, .015, PLASTER, pale)
    b.occlude(.75, .08)
    return b

def crane():
    b = Build(9)
    for x, y in ((-.025, -.02), (.025, -.02), (0, .03)): beam(b, (x, y, 0), (0, 0, .11), .004)
    beam(b, (0, .030, .070), (0, -.075, .135), .004)
    beam(b, (0, -.072, .133), (0, -.072, .050), .0012, WHITE, (.2, .16, .1, 0))
    b.box(T(0, -.072, .034), .022, .016, .016, PLASTER, (.72, .66, .56, 0))
    return b

def sawmill():
    b = Build(10)
    for x in (-1, 1):
        for y in (-1, 0, 1): b.box(T(x * .042, y * .062), .008, .008, .055, PLANKS, WOOD)
    m = T(0, 0, .050)
    for s in (-1, 1):
        q = [Vector((s * .056, -.075, 0)), Vector((s * .056, .075, 0)), Vector((0, .075, .034)), Vector((0, -.075, .034))]
        if s < 0: q = [q[1], q[0], q[3], q[2]]
        b.wall([m @ v for v in q], PLANKS, PALE_WOOD); b.wall([m @ (v - UP * .003) for v in q][::-1], PLANKS, DARK_WOOD)
    b.box(T(0, 0), .022, .13, .018, PLANKS, WOOD)
    b.tube([Vector((0, -.09 + .06 * i, .026)) for i in (0, 1)], [.008, .008], 5, BARK, (.4, .3, .2, 0))
    beam(b, (0, -.10, .026), (0, .06, .026), .008, PLANKS, (.62, .44, .26, 0))
    drum(b, T(-.003, -.01, .026) @ R(90, 'Y'), .017, .017, .003, METAL, (.62, .63, .65, 0), 12)
    return b

def logs():
    b = Build(11)
    for row, count in ((0, 4), (1, 3), (2, 2)):
        for i in range(count):
            x, z = (i - (count - 1) / 2) * .019, .009 + row * .016
            n = 7
            for k in range(n):
                a, c = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
                p = [Vector((x + .0092 * math.cos(t), y, z + .0092 * math.sin(t))) for t, y in ((a, -.048), (a, .048), (c, .048), (c, -.048))]
                b.face(p, [(k / n, 1), (k / n, 0), ((k + 1) / n, 0), ((k + 1) / n, 1)], BARK, (.42, .29, .18, 0))
                b.face([Vector((x, -.048, z)), p[0], p[3]][::1], [(.5, .5), (.4, .4), (.6, .4)], PLASTER, (.70, .50, .30, 0), Vector((0, -1, 0)))
    return b

def stump():
    b = Build(12)
    drum(b, T(0, 0, -.01), .017, .013, .030, BARK, (.40, .29, .19, 0), 7, False); b.disc((0, 0, .020), .013, 7, PLASTER, (.70, .50, .30, 0))
    return b

def tents(): b = Build(13); tent(b, I, .075, .095, .062, CANVAS[0]); return b
def tent_red(): b = Build(14); tent(b, I, .068, .085, .056, CANVAS[1]); return b

def stall(color):
    b = Build(15)
    for x in (-1, 1):
        for y in (-1, 1): b.box(T(x * .030, y * .020), .005, .005, .048 if y > 0 else .040, PLANKS, WOOD)
    q = [Vector(p) for p in ((-.040, -.034, .037), (.040, -.034, .037), (.040, .028, .053), (-.040, .028, .053))]
    for k in range(5):
        l, r = [q[0].lerp(q[1], t) for t in (k / 5, (k + 1) / 5)]; r2, l2 = [q[3].lerp(q[2], t) for t in ((k + 1) / 5, k / 5)]
        b.wall([l, r, r2, l2], CLOTH, color if k % 2 == 0 else (.86, .80, .68, 0))
        b.wall([l2, r2, r, l], CLOTH, DARK_WOOD)
    b.box(T(0, -.010), .062, .022, .018, PLANKS, PALE_WOOD)
    for i in range(5): b.box(T(-.024 + i * .012, -.010, .018), .008, .012, .006, PLASTER, b.rnd.choice([(.7, .2, .1, 0), (.75, .5, .1, 0), (.3, .42, .12, 0)]))
    return b

def crates():
    b = Build(16)
    for x, y, z, s in ((0, 0, 0, .020), (.022, .004, 0, .017), (.008, .003, .020, .015), (-.020, .010, 0, .015)): b.box(T(x, y, z) @ R(b.rnd.uniform(-20, 20)), s, s, s, PLANKS, PALE_WOOD)
    drum(b, T(.005, -.024), .009, .009, .021, PLANKS, WOOD, 8)
    return b

def campfire():
    b = Build(17)
    for i in range(8):
        a = i * math.pi / 4
        b.box(T(.019 * math.cos(a), .019 * math.sin(a)) @ R(i * 45), .009, .009, .008, ROCK, GREY_STONE)
    for i in range(4): beam(b, (.015 * math.cos(i * 1.57), .015 * math.sin(i * 1.57), 0), (0, 0, .020), .003, PLANKS, DARK_WOOD)
    b.cone((0, 0, .003), .009, .026, 5, WHITE, (1, .42, .06, 0))
    return b

def rack():
    b = Build(18)
    for x in (-1, 1): beam(b, (x * .03, 0, 0), (x * .03, 0, .042), .003)
    beam(b, (-.035, 0, .040), (.035, 0, .040), .0025)
    for x in (-.014, .014): b.box(T(x, 0, .012), .022, .002, .027, CLOTH, (.45, .30, .18, 0))
    return b

def pumpjack():
    b = Build(19)
    b.box(I, .055, .12, .006, PLASTER, GREY_STONE)
    for x in (-1, 1):
        for y in (-1, 1): beam(b, (x * .014, y * .020, .006), (0, 0, .070), .003, METAL, RUST)
    beam(b, (0, .052, .060), (0, -.052, .080), .005, METAL, (.62, .36, .08, 0))
    b.box(T(0, -.056, .062), .011, .014, .030, METAL, (.62, .36, .08, 0))
    beam(b, (0, -.060, .062), (0, -.060, .004), .0014, METAL, STEEL)
    b.box(T(0, .050, .006), .024, .030, .026, METAL, STEEL); beam(b, (.010, .050, .028), (.010, .048, .060), .0025, METAL, STEEL)
    drum(b, T(.075, .03), .024, .024, .040, METAL, (.55, .54, .52, 0), 12)
    return b

def derrick():
    b = Build(20)
    for x in (-1, 1):
        for y in (-1, 1): beam(b, (x * .032, y * .032, 0), (x * .007, y * .007, .19), .0032, METAL, RUST)
    for i in range(6):
        r0, r1 = .032 - .025 * i / 6, .032 - .025 * (i + 1) / 6
        z0, z1 = .19 * i / 6, .19 * (i + 1) / 6
        for x, y, u, v in ((-1, -1, 1, -1), (1, -1, 1, 1), (1, 1, -1, 1), (-1, 1, -1, -1)): beam(b, (x * r0, y * r0, z0), (u * r1, v * r1, z1), .0014, METAL, RUST)
    b.box(T(0, 0, .188), .018, .018, .010, METAL, STEEL)
    return b

def platform():
    b = Build(21)
    for x in (-1, 1):
        for y in (-1, 1): drum(b, T(x * .085, y * .065, -.30), .013, .013, .37, METAL, (.70, .42, .08, 0), 9)
    b.box(T(0, 0, .065), .23, .185, .022, METAL, (.55, .55, .54, 0))
    b.box(T(.060, .045, .087), .080, .060, .050, METAL, (.82, .80, .74, 0)); b.box(T(.060, .045, .137), .050, .040, .022, METAL, (.82, .80, .74, 0))
    for s in range(2):
        for k in range(3): opening(b, T(.060, .045, .087), -.024 + k * .024, -.030, .008 + s * .020, .012, .009, -2)
    m = T(-.055, -.01, .087)
    for x in (-1, 1):
        for y in (-1, 1): beam(b, m @ Vector((x * .026, y * .026, 0)), m @ Vector((x * .006, y * .006, .17)), .003, METAL, (.70, .20, .08, 0))
    for i in range(5):
        r, z = .026 - .020 * i / 5, .17 * i / 5
        for x, y, u, v in ((-1, -1, 1, -1), (1, -1, 1, 1), (1, 1, -1, 1), (-1, 1, -1, -1)): beam(b, m @ Vector((x * r, y * r, z)), m @ Vector((u * r, v * r, z + .034)), .0014, METAL, (.70, .20, .08, 0))
    drum(b, T(.115, -.070, .087), .036, .036, .003, METAL, (.30, .36, .32, 0), 14)
    beam(b, (.02, -.075, .087), (.02, -.075, .135), .005, METAL, (.75, .55, .1, 0)); beam(b, (.02, -.075, .130), (-.03, -.13, .165), .003, METAL, (.75, .55, .1, 0))
    return b

def boat():
    b = Build(22)
    ribs = [(-.062, .004, .024), (-.045, .015, .017), (-.015, .021, .013), (.02, .020, .013), (.045, .014, .017), (.055, .010, .019)]
    def rib(i):
        y, w, h = ribs[i]
        return [Vector(p) for p in ((-w, y, h), (-w * .6, y, -.006), (w * .6, y, -.006), (w, y, h))]
    for i in range(5):
        p, q = rib(i), rib(i + 1)
        for k in range(3):
            b.wall([p[k], p[k + 1], q[k + 1], q[k]][::-1], PLANKS, (.36, .20, .10, 0) if k == 1 else (.44, .25, .13, 0))
            b.wall([v * .94 + UP * .001 for v in (p[k], p[k + 1], q[k + 1], q[k])], PLANKS, DARK_WOOD)
    e = rib(5); b.wall(e[::-1], PLANKS, WOOD); b.wall(e, PLANKS, WOOD)
    beam(b, (0, -.004, 0), (0, -.004, .100), .0024)
    s = [Vector(p) for p in ((.002, -.004, .024), (.003, .052, .026), (.010, .036, .068), (.002, -.003, .097))]
    b.wall(s, CLOTH, (.86, .79, .64, 0)); b.wall(s[::-1], CLOTH, (.80, .73, .58, 0))
    return b

def buoys():
    b = Build(23)
    for i in range(9):
        a = i / 9 * 5.2
        b.box(T(.075 * math.cos(a), .055 * math.sin(a), -.004), .008, .008, .010, PLASTER, (.75, .22, .08, 0) if i % 2 else (.85, .80, .70, 0), taper=.6)
    return b

def fort():
    b = Build(24)
    s = .105
    for i in range(4):
        m = R(i * 90)
        if i == 0:
            for x in (-1, 1): b.box(m @ T(x * .066, -s), .085, .020, .062, STONE, GREY_STONE)
            b.box(m @ T(0, -s, .042), .055, .018, .024, STONE, GREY_STONE)
            b.box(m @ T(0, -s + .004), .044, .006, .042, PLANKS, DARK_WOOD)
        else: b.box(m @ T(0, -s), .21, .020, .062, STONE, GREY_STONE)
        for k in range(7): b.box(m @ T((k / 6 - .5) * .18, -s - .006, .062), .014, .007, .010, STONE, GREY_STONE)
        c = m @ Vector((s, -s, 0))
        drum(b, Matrix.Translation(c), .034, .031, .086, STONE, GREY_STONE, 10)
        for k in range(6): b.box(Matrix.Translation(c + UP * .086) @ R(k * 60) @ T(.027, 0), .009, .013, .011, STONE, GREY_STONE)
    b.box(T(.02, .03), .075, .060, .085, MASONRY, STONE_COLOR); gable(b, T(.02, .03), .075, .060, .085, .030, (.30, .20, .14, 0), STONE_COLOR)
    beam(b, (-.04, .0, 0), (-.04, 0, .14), .002); b.wall([Vector(p) for p in ((-.04, 0, .112), (.0, .002, .112), (.0, 0, .136), (-.04, 0, .138))], CLOTH, CANVAS[1])
    b.wall([Vector(p) for p in ((-.04, 0, .112), (.0, .002, .112), (.0, 0, .136), (-.04, 0, .138))][::-1], CLOTH, CANVAS[1])
    b.disc((0, 0, .003), .15, 12, DIRT, (.48, .40, .30, 0))
    b.occlude(.8, .10)
    return b

def citadel():
    b = Build(25)
    # Star fort
    n = 5
    def outline(k, inner): 
        a = math.pi * k / n - math.pi / 2 + math.pi / n
        r = (.29 if k % 2 == 0 else .185) - inner
        return Vector((r * math.cos(a), r * math.sin(a), 0))
    for k in range(2 * n):
        p, q, pi_, qi = outline(k, 0), outline(k + 1, 0), outline(k, .035), outline(k + 1, .035)
        h = .062
        b.wall([p * 1.05, q * 1.05, q + UP * h, p + UP * h], STONE, GREY_STONE); b.wall([p + UP * h, q + UP * h, qi + UP * h, pi_ + UP * h], COBBLE, STONE_COLOR)
        b.wall([qi, pi_, pi_ + UP * h, qi + UP * h], STONE, GREY_STONE)
        d = q - p; m = Matrix.Translation(p + UP * h) @ R(math.degrees(math.atan2(d.y, d.x)))
        for i in range(4): b.box(m @ T(d.length * (i + .5) / 4, .005), d.length / 8, .008, .010, STONE, GREY_STONE)
    b.disc((0, 0, .004), .23, 14, COBBLE, (.58, .52, .44, 0))
    b.box(T(0, .02), .13, .09, .105, MASONRY, STONE_COLOR); gable(b, T(0, .02), .13, .09, .105, .045, (.28, .30, .34, 0), STONE_COLOR)
    for x in (-1, 1):
        drum(b, T(x * .075, -.03), .026, .025, .14, STONE, STONE_COLOR, 10); b.cone((x * .075, -.03, .14), .032, .050, 10, TILES, (.28, .30, .34, 0))
        for k in range(3): opening(b, T(0, .02), x * (.022 + k * .012) , -.045, .050, .007, .016, -2)
    opening(b, T(0, .02), 0, -.045, 0, .026, .036, -2, DARK_WOOD)
    for a in (40, 140, 270): house(b, T(.13 * math.cos(math.radians(a)), .13 * math.sin(math.radians(a))) @ R(a + 90), 0)
    b.occlude(.8, .12)
    return b

def academy():
    b = Build(26)
    b.box(I, .30, .20, .012, MASONRY, MARBLE); b.box(T(0, -.11), .10, .03, .007, MASONRY, MARBLE)
    base = T(0, .015, .012)
    b.box(base, .24, .13, .066, PLASTER, (.84, .77, .64, 0)); b.box(base @ T(0, 0, .066), .255, .145, .010, MASONRY, MARBLE)
    for x in (-1, 1):
        for k in range(4): opening(b, base, x * (.046 + k * .021), -.065, .016, .009, .030, -2)
    columns(b, T(0, -.070, .012), 6, .090, .064)
    b.box(T(0, -.066, .076), .108, .036, .009, MASONRY, MARBLE); gable(b, T(0, -.066, .012), .108, .036, .072, .024, MARBLE, MARBLE, .003, .003)
    drum(b, base @ T(0, .0, .076), .054, .054, .026, PLASTER, MARBLE, 16); dome(b, base @ T(0, 0, .102), .052, .048, METAL, (.20, .40, .34, 0), 16)
    drum(b, base @ T(0, 0, .149), .008, .008, .012, PLASTER, MARBLE, 8); b.cone(base @ Vector((0, 0, .161)), .010, .014, 8, METAL, GOLD)
    b.occlude(.8, .10)
    return b

def landmark():
    b = Build(27)
    for i in range(3): b.box(T(0, 0, i * .010), .20 - i * .04, .20 - i * .04, .010, MASONRY, MARBLE)
    b.box(T(0, 0, .030), .050, .050, .030, MASONRY, STONE_COLOR); b.box(T(0, 0, .060), .034, .034, .20, PLASTER, (.76, .62, .48, 0), taper=.62)
    b.box(T(0, 0, .260), .021, .021, .022, METAL, GOLD, taper=.02)
    for x in (-1, 1):
        for y in (-1, 1): drum(b, T(x * .082, y * .082, .010), .008, .010, .022, PLASTER, MARBLE, 8); dome(b, T(x * .082, y * .082, .032), .012, .012, LEAVES, (.10, .16, .05, 0), 7, 3)
    b.occlude(.8, .08)
    return b

def manufactory():
    b = Build(28)
    b.box(I, .22, .12, .062, MASONRY, BRICK, top=False)
    for i in range(4):  # saw tooth roof
        x0, x1 = -.11 + i * .055, -.11 + (i + 1) * .055
        b.wall([Vector(p) for p in ((x0, -.06, .062), (x1, -.06, .062), (x0 + .004, -.06, .094))], MASONRY, BRICK); b.wall([Vector(p) for p in ((x1, .06, .062), (x0, .06, .062), (x0 + .004, .06, .094))], MASONRY, BRICK)
        b.wall([Vector(p) for p in ((x1, -.06, .062), (x1, .06, .062), (x0 + .004, .06, .094), (x0 + .004, -.06, .094))], METAL, (.30, .28, .27, 0))
        b.wall([Vector(p) for p in ((x0, .06, .062), (x0, -.06, .062), (x0 + .004, -.06, .094), (x0 + .004, .06, .094))], METAL, (.45, .58, .62, 0))
    for k in range(6): opening(b, I, -.09 + k * .036, -.06, .018, .016, .026, -2, (.10, .13, .15, 0))
    for x, h in ((.075, .19), (.115, .165)):
        drum(b, T(x, .095), .017, .011, h, MASONRY, BRICK, 10, False); drum(b, T(x, .095, h - .012), .014, .014, .012, MASONRY, (.25, .16, .12, 0), 10)
    b.box(T(-.145, .01), .055, .085, .042, MASONRY, BRICK); b.box(T(-.145, .01, .042), .062, .092, .006, METAL, STEEL)
    b.occlude(.8, .10)
    return b

def customs():
    b = Build(29)
    wall = (.80, .60, .38, 0)
    b.box(I, .21, .13, .010, MASONRY, STONE_COLOR); m = T(0, 0, .010)
    b.box(m, .19, .11, .080, PLASTER, wall); b.box(m @ T(0, 0, .040), .196, .116, .005, MASONRY, MARBLE)
    for k in range(7):
        x = -.081 + k * .027
        opening(b, m, x, -.055, .003, .017, .028, -2, (.09, .06, .04, 0)); opening(b, m, x, -.055, .052, .010, .017, -2)
    a = m @ T(0, 0, .080)
    for s in (-1, 1): b.wall([a @ Vector(p) for p in ((-.102 * s, -.062 * s, 0), (.102 * s, -.062 * s, 0), (.060 * s, 0, .040), (-.060 * s, 0, .040))], TILES, (.52, .20, .10, 0), .15); b.wall([a @ Vector(p) for p in ((.102 * s, -.062 * s, 0), (.102 * s, .062 * s, 0), (.060 * s, 0, .040))], TILES, (.52, .20, .10, 0), .15)
    b.box(T(0, 0, .115), .032, .032, .055, PLASTER, wall); b.box(T(0, 0, .170), .038, .038, .004, MASONRY, MARBLE); dome(b, T(0, 0, .174), .017, .022, METAL, (.20, .40, .34, 0), 10, 4)
    b.occlude(.8, .10)
    return b

def shrine():
    b = Build(30)
    for i in range(3): drum(b, T(0, 0, i * .012), .125 - i * .014, .125 - i * .014, .012, MASONRY, MARBLE, 20)
    dome(b, T(0, 0, .036), .078, .072, PLASTER, (.88, .84, .74, 0), 20, 6); b.box(T(0, 0, .104), .034, .034, .018, PLASTER, GOLD)
    for i in range(6): drum(b, T(0, 0, .122 + i * .009), .016 - i * .0023, .015 - i * .0023, .006, METAL, GOLD, 10)
    b.cone((0, 0, .176), .004, .022, 6, METAL, GOLD)
    for i in range(4):
        m = R(i * 90) @ T(0, -.142)
        for x in (-1, 1): b.box(m @ T(x * .017, 0), .006, .006, .048, PLASTER, STONE_COLOR)
        for z, w in ((.048, .056), (.038, .046)): b.box(m @ T(0, 0, z), w, .007, .005, PLASTER, STONE_COLOR)
    b.occlude(.8, .10)
    return b

def moai():
    b = Build(31)
    stone_ = (.30, .28, .25, 0)
    b.box(I, .040, .032, .062, ROCK, stone_, taper=.80); h = T(0, -.002, .060)
    b.box(h, .034, .032, .058, ROCK, stone_, taper=.86); b.box(h @ T(0, -.017, .036), .034, .010, .008, ROCK, stone_)
    b.box(h @ T(0, -.020, .014), .010, .012, .024, ROCK, stone_, taper=.7); b.box(h @ T(0, -.015, .001), .022, .012, .010, ROCK, stone_)
    for x in (-1, 1): b.box(h @ T(x * .018, .002, .010), .005, .010, .032, ROCK, stone_)
    b.occlude(.8, .05)
    return b

def windmill():
    b = Build(33)
    drum(b, I, .036, .025, .105, PLASTER, (.84, .78, .66, 0), 12); dome(b, T(0, 0, .105), .028, .026, THATCH, (.30, .22, .15, 0), 12, 4)
    opening(b, I, 0, -.0365, 0, .016, .026, -2, WOOD); hub = Vector((0, -.040, .110))
    beam(b, (0, -.02, .110), hub, .004)
    for i in range(4):
        a = math.radians(22 + i * 90); d, s = Vector((math.cos(a), 0, math.sin(a))), Vector((-math.sin(a), 0, math.cos(a)))
        beam(b, hub, hub + d * .088, .0018)
        q = [hub + d * .018, hub + d * .086, hub + d * .086 + s * .020, hub + d * .018 + s * .020]
        b.wall(q, CLOTH, (.86, .80, .66, 0)); b.wall(q[::-1], CLOTH, (.80, .74, .60, 0))
    return b

def ruin():
    b = Build(34)
    pale = (.70, .64, .53, 0)
    b.box(T(0, 0, -.01), .20, .13, .018, MASONRY, pale)
    for i, (x, y, h) in enumerate(((-.08, -.045, .085), (-.03, -.045, .040), (.025, -.045, .085), (.08, -.045, .025), (-.08, .045, .085), (-.03, .045, .085), (.08, .045, .055))):
        c = Vector((x, y, .008)); b.tube([c, c + UP * h], [.011, .0095], 9, PLASTER, pale); b.disc(c + UP * h, .0095, 9, PLASTER, pale)
        if h > .08: b.box(Matrix.Translation(c + UP * h), .026, .026, .007, MASONRY, pale)
    b.box(T(-.055, .045, .100), .080, .022, .011, MASONRY, pale)
    beam(b, (.03, -.02, .017), (.10, -.085, .008), .009, PLASTER, pale)
    for i in range(6): b.box(T(b.rnd.uniform(-.10, .12), b.rnd.uniform(-.09, .08)) @ R(b.rnd.uniform(0, 90)), .018, .013, .014, MASONRY, pale)
    b.occlude(.8, .08)
    return b

def rubble():
    b = Build(35)
    char = (.085, .070, .060, 0)
    b.box(T(-.03, 0), .008, .065, .042, MASONRY, (.32, .27, .22, 0)); b.box(T(0, .032), .060, .008, .026, MASONRY, (.32, .27, .22, 0))
    for i in range(6): beam(b, (b.rnd.uniform(-.03, .03), b.rnd.uniform(-.03, .03), 0), (b.rnd.uniform(-.045, .045), b.rnd.uniform(-.045, .045), b.rnd.uniform(.012, .045)), .003, PLANKS, char)
    for i in range(8): b.box(T(b.rnd.uniform(-.05, .05), b.rnd.uniform(-.05, .05)) @ R(b.rnd.uniform(0, 90)), .014, .010, .009, STONE, (.26, .22, .19, 0))
    b.disc((0, 0, .003), .085, 12, DIRT, (.09, .075, .065, 0))
    return b

def barbarians():
    b = Build(36)
    n = 26
    for i in range(n):
        a = 2 * math.pi * i / n
        if abs((a - 4.71 + math.pi) % (2 * math.pi) - math.pi) < .20: continue
        c = Vector((.17 * math.cos(a), .17 * math.sin(a), -.02)); h = b.rnd.uniform(.085, .105)
        b.tube([c, c + UP * h], [.010, .009], 5, BARK, (.32, .22, .14, 0)); b.cone(c + UP * h, .009, .020, 5, PLASTER, (.50, .36, .22, 0))
    for a, r in ((20, .085), (150, .085), (85, .095)): tent(b, T(r * math.cos(math.radians(a)), r * math.sin(math.radians(a))) @ R(a - 90 + 180), .070, .080, .062, (.42, .30, .19, 0))
    for x in (-1, 1):
        beam(b, (x * .042, -.185, 0), (x * .042, -.185, .105), .003); b.box(T(x * .042, -.185, .103), .012, .012, .012, PLASTER, (.80, .76, .66, 0))
        q = [Vector((x * .042 + o, -.188, z)) for o, z in ((-.013, .055), (.013, .055), (.013, .095), (-.013, .095))]; b.wall(q, CLOTH, (.42, .045, .035, 0)); b.wall(q[::-1], CLOTH, (.42, .045, .035, 0))
    b.disc((0, 0, .004), .19, 16, DIRT, (.38, .30, .21, 0))
    b.occlude(.8, .10)
    return b

def bridge():
    """Along x, deck at z = 0"""
    b = Build(37)
    s, w, half = STONE_COLOR, .050, .25
    n = 16
    def under(x): 
        k = abs(((x + half) / (2 * half) * 2) % 1 - .5) * 2  # two arches
        return -.030 - .075 * max(0, k ** 2.2)
    for i in range(n):
        x0, x1 = -half + 2 * half * i / n, -half + 2 * half * (i + 1) / n
        for y in (-1, 1):
            q = [Vector((x0, y * w, min(under(x0), -.030) - (.12 if i in (0, n - 1) else 0))), Vector((x1, y * w, min(under(x1), -.030) - (.12 if i in (0, n - 1) else 0))), Vector((x1, y * w, .014)), Vector((x0, y * w, .014))]
            if y > 0: q = [q[1], q[0], q[3], q[2]]
            b.wall(q, MASONRY, s)
            r = [Vector((x0, y * (w - .010), 0)), Vector((x1, y * (w - .010), 0)), Vector((x1, y * (w - .010), .014)), Vector((x0, y * (w - .010), .014))]
            if y < 0: r = [r[1], r[0], r[3], r[2]]
            b.wall(r, MASONRY, s)
            t = [Vector((x0, y * w, .014)), Vector((x1, y * w, .014)), Vector((x1, y * (w - .010), .014)), Vector((x0, y * (w - .010), .014))]
            if y > 0: t = [t[1], t[0], t[3], t[2]]
            b.wall(t, MASONRY, s)
        b.wall([Vector(p) for p in ((x0, -w, -.002), (x1, -w, -.002), (x1, w, -.002), (x0, w, -.002))], COBBLE, s)
    return b

def ice(seed):
    b = Build(38 + seed)
    n = 14
    radii = [1 + .30 * noise.noise(Vector((math.cos(6.283 * k / 14) * 1.4, math.sin(6.283 * k / 14) * 1.4, seed * 5 + 2))) + b.rnd.uniform(-.07, .07) for k in range(n)]
    def rim(k, r, z): return Vector((r * radii[k % n] * math.cos(2 * math.pi * k / n), r * radii[k % n] * math.sin(2 * math.pi * k / n), z))
    white, blue = (.56, .62, .66, 0), (.26, .46, .55, 0)
    top = [rim(k, .19, .034 + b.rnd.uniform(-.006, .008)) for k in range(n)]
    for k in range(n):
        j = (k + 1) % n
        b.wall([rim(k, .21, -.03), rim(j, .21, -.03), top[j], top[k]], ICE, blue)
        b.face([Vector((0, 0, .050)), top[k], top[j]], [(.5, .5), (.5 + .45 * math.cos(6.28 * k / n), .5 + .45 * math.sin(6.28 * k / n)), (.5 + .45 * math.cos(6.28 * (k + 1) / n), .5 + .45 * math.sin(6.28 * (k + 1) / n))], ICE, white)
    if seed:  # pressure ridge
        for i in range(5): b.box(T(-.08 + i * .04, b.rnd.uniform(-.02, .02), .02) @ R(b.rnd.uniform(-25, 25), 'X') @ R(b.rnd.uniform(0, 90)), .05, .035, b.rnd.uniform(.035, .075), ICE, (.50, .60, .66, 0), taper=.5)
    return b

# ---------------------------------------------------------------- natural wonders

def fold(t): return abs((t % 2) - 1)
def step(a, b, x): t = min(max((x - a) / (b - a), 0), 1); return t * t * (3 - 2 * t)
def fbm(x, y, z=0.0, octaves=4): return sum(noise.noise(Vector((x, y, z + i * 9)) * 2 ** i) / 2 ** i for i in range(octaves))
def mix(a, b, t): return tuple(p + (q - p) * t for p, q in zip(a, b))

def massif(b, name, height, color, radius=.97, rings=34, sides=64, cell=ROCK, texture=.42):
    """Heightfield disc around the origin; its rim has to be below the ground"""
    def at(i, k):
        r, a = radius * (i / rings) ** .85, 2 * math.pi * k / sides
        x, y = r * math.cos(a), r * math.sin(a)
        return Vector((x, y, height(x, y)))
    e = .012
    def normal(p): return Vector((height(p.x - e, p.y) - height(p.x + e, p.y), height(p.x, p.y - e) - height(p.x, p.y + e), 2 * e)).normalized()
    grid = [[at(i, k) for k in range(sides)] for i in range(rings + 1)]
    normals = [[normal(p) for p in row] for row in grid]
    def shade(p, n):
        hollow = sum(height(p.x + dx, p.y + dy) for dx, dy in ((.05, 0), (-.05, 0), (0, .05), (0, -.05))) / 4 - p.z
        c = color(p, n); f = min(max(1 - hollow * 9, .55), 1.15)
        return (c[0] * f, c[1] * f, c[2] * f, 0)
    shades = [[shade(p, n) for p, n in zip(row, ns)] for row, ns in zip(grid, normals)]
    for i in range(rings):
        for k in range(sides):
            j = (k + 1) % sides
            ids = [(i, k), (i + 1, k), (i + 1, j), (i, j)]
            if i == 0: ids = ids[:3]
            p = [grid[x][y] for x, y in ids]
            if max(q.z for q in p) < -.021 and name != 'krakatoa': continue
            # Bent, or the mirrored repetitions would look like ornaments
            uv = [(fold(q.x / texture + q.z * .9 + .9 * fbm(q.x * 1.7, q.y * 1.7, 71, 2)), fold(q.y / texture + q.z * 1.4 + .9 * fbm(q.x * 1.7, q.y * 1.7, 77, 2))) for q in p]
            b.face(p, uv, cell, [shades[x][y] for x, y in ids], [normals[x][y] for x, y in ids])

GRASSY, SOIL, PALE_ROCK, DARK_ROCK, SNOW = (.095, .185, .045), (.30, .22, .13), (.40, .36, .31), (.19, .165, .145), (.86, .89, .93)
def rim(x, y, start=.62, end=.95): return 1 - step(start, end, math.hypot(x, y))
def grounded(h):
    """Flat parts stay below the real ground"""
    return lambda x, y: h(x, y) * rim(x, y) - .022 - .03 * (1 - rim(x, y, .80, .95))

def volcano(tall, wide, snow, crater, base=GRASSY, rock=DARK_ROCK, seed=0, peaks=((0, 0, 1),)):
    def h(x, y):
        best = 0
        for px, py, s in peaks:
            r = math.hypot(x - px, y - py) + .02 * fbm(x * 5, y * 5, seed)
            a = math.atan2(y - py, x - px)
            z = s * tall * max(0, math.exp(-r / wide) - .06) / .94
            z *= 1 + .10 * noise.noise(Vector((math.cos(a) * 3.2, math.sin(a) * 3.2, seed + r * 1.5))) * step(0, .2, r)
            if crater: z = min(z, s * tall * (math.exp(-crater / wide) - .06) / .94 - .30 * max(0, crater - r) - .0)
            best = max(best, z)
        return best + .015 * fbm(x * 7, y * 7, seed + 5)
    def c(p, n):
        v = p.z / tall + .10 * fbm(p.x * 6, p.y * 6, 3)
        k = mix(base, rock, step(.10, .34, v))
        if snow is not None: k = mix(k, SNOW, step(snow, snow + .10, v))
        return k
    return grounded(h), c

def mount(seed, tall, wide, snow, base, rock, sharp=1.0, stretch=1.0, layers=0.0):
    def h(x, y):
        r = math.hypot(x, y * stretch)
        ridge = 1 - abs(fbm(x * 2.6, y * 2.6, seed, 3))
        z = tall * max(0, 1 - r / wide) ** sharp * (.55 + .55 * ridge ** 2) + .05 * fbm(x * 6, y * 6, seed + 2) * step(1, .3, r)
        if layers: z = mix((z,), (round(z / layers) * layers,), .7)[0]
        return max(z, 0)
    def c(p, n):
        v = p.z / tall + .12 * fbm(p.x * 5, p.y * 5, seed)
        k = mix(base, rock, max(step(.12, .35, v), step(.80, .60, n.z)))
        if layers: k = mix(k, tuple(q * .72 for q in k), .5 + .5 * math.sin(p.z * 6.28 / layers))
        if snow is not None: k = mix(k, SNOW, step(snow, snow + .14, v) * step(.35, .60, n.z))
        return k
    return grounded(h), c

def mesa(seed, tall, reach, rock, base, stretch=1.0, rounded=.10, bands=True):
    def h(x, y):
        a = math.atan2(y, x)
        edge = reach * (1 + .20 * noise.noise(Vector((math.cos(a) * 1.8, math.sin(a) * 1.8, seed))) + .05 * noise.noise(Vector((math.cos(a) * 7, math.sin(a) * 7, seed))))
        r = math.hypot(x, y * stretch)
        return tall * step(edge + rounded, edge - rounded * .3, r) + .10 * tall * step(edge + .28, edge, r) + .015 * fbm(x * 6, y * 6, seed)
    def c(p, n):
        side = step(.86, .55, n.z)
        k = mix(base, rock, max(side, step(.15, .5, p.z / tall)))
        if bands: k = mix(k, tuple(q * .66 for q in k), side * (.5 + .5 * math.sin(p.z * 95 + 2 * noise.noise(p * 5))))
        return k
    return grounded(h), c

def wonder(name):
    b = Build(300)
    if name == 'fuji': massif(b, name, *volcano(.95, .33, .58, .05, rock=(.20, .19, .20)))
    if name == 'kilimanjaro': massif(b, name, *volcano(.80, .42, .62, .13, base=(.20, .19, .07), rock=(.25, .20, .16), seed=3))
    if name == 'krakatoa':
        h, c = volcano(.72, .20, None, .07, base=(.09, .15, .05), rock=(.13, .11, .10), seed=7)
        massif(b, name, lambda x, y: h(x, y) + .03 * rim(x, y, .35, .62) - .28 * step(.42, .85, math.hypot(x, y)), c)
        for i in range(26):  # ash plume
            t = i / 26
            card(b, Vector((.10 * t * t + b.rnd.uniform(-.05, .05) * (.4 + t), .06 * t + b.rnd.uniform(-.05, .05) * (.4 + t), .55 + .50 * t)), Vector((b.rnd.uniform(-1, 1), -1, b.rnd.uniform(0, 1))).normalized(),
                 .045 + .07 * t, LEAVES, (.16 + .14 * t, .15 + .13 * t, .15 + .13 * t, .02), UP)
        dome(b, T(0, 0, .44), .055, .02, WHITE, (1, .25, .03, 0), 10, 2)
    if name == 'gibraltar': massif(b, name, *mount(11, .72, .75, None, GRASSY, (.52, .49, .44), .6, 1.9))
    if name == 'potosi': massif(b, name, *volcano(.75, .36, None, 0, base=(.30, .22, .10), rock=(.42, .20, .12), seed=9))
    if name == 'kailash': massif(b, name, *mount(21, .98, .72, .42, (.24, .20, .13), DARK_ROCK, .85, 1.0, .085))
    if name == 'sinai': massif(b, name, *mount(25, .80, .85, None, (.42, .30, .18), (.44, .26, .17), .8))
    if name == 'sri_pada':
        massif(b, name, *mount(29, .85, .62, None, (.055, .11, .030), (.12, .15, .07), 1.15)); temple(b, T(0, 0, .80) @ Matrix.Scale(.4, 4))
    if name == 'uluru': massif(b, name, *mesa(33, .30, .50, (.58, .20, .085), (.50, .27, .13), 1.7, .16, False), cell=PLASTER)
    if name == 'grand_mesa': massif(b, name, *mesa(37, .46, .50, (.52, .30, .18), (.34, .27, .13), 1.25), cell=PLASTER)
    if name == 'crater':
        def h(x, y):
            r = math.hypot(x, y) + .03 * fbm(x * 3, y * 3, 41)
            return .14 * math.exp(-((r - .50) / .10) ** 2) + .035 * step(.8, .5, r) - .030 * step(.44, .30, r) + .010 * fbm(x * 8, y * 8)
        massif(b, name, grounded(h), lambda p, n: mix((.50, .36, .21), (.36, .22, .13), step(.96, .80, n.z)), cell=PLASTER)
    if name == 'geyser':
        def h(x, y):
            r = math.hypot(x, y) + .05 * fbm(x * 4, y * 4, 43)
            return .12 * round(max(0, 1 - r / .55) * 5 + .15) / 5 + .05 * max(0, 1 - r / .10)
        def c(p, n):
            r = math.hypot(p.x, p.y) + .05 * fbm(p.x * 4, p.y * 4, 43)
            k = mix((.82, .80, .74), (.72, .36, .10), step(.15, .38, r)); return mix(k, (.36, .30, .16), step(.45, .62, r))
        massif(b, name, grounded(h), c)
        for i in range(30):
            t = i / 30
            card(b, Vector((b.rnd.uniform(-.02, .02) * (1 + 3 * t) + .05 * t * t, b.rnd.uniform(-.02, .02) * (1 + 3 * t), .15 + .50 * t)), Vector((b.rnd.uniform(-.6, .6), -1, .4)).normalized(), .020 + .050 * t, LEAVES, (.80, .86, .90, .02), UP)
    if name == 'el_dorado':
        h, c = mount(47, .14, .9, None, (.06, .12, .035), (.10, .13, .05)); massif(b, name, h, c, rings=18, sides=40)
        for i in range(6): b.box(T(0, 0, .03 + i * .045), .46 - i * .066, .46 - i * .066, .045, MASONRY, (.86, .58, .16, 0), .12, .94)
        for i in range(4): b.wall([R(i * 90) @ Vector(p) for p in ((-.035, -.255, .03), (.035, -.255, .03), (.035, -.075, .30), (-.035, -.075, .30))], MASONRY, (.95, .70, .26, 0), .1)
        b.box(T(0, 0, .30), .10, .10, .060, MASONRY, GOLD); b.box(T(0, 0, .36), .12, .12, .025, MASONRY, GOLD, taper=.6); opening(b, T(0, 0, .30), 0, -.05, 0, .030, .042, -2)
    if name == 'solomon':
        massif(b, name, *mount(53, .42, .80, None, (.42, .30, .16), (.46, .28, .16), .7))
        for x, y, a in ((-.05, -.42, 0), (.30, -.30, 40), (-.34, -.24, -40)):
            m = T(x, y, .05) @ R(a); b.box(m @ T(0, .05, -.03), .15, .11, .15, MASONRY, (.60, .42, .24, 0)); opening(b, m @ T(0, 0, -.02), 0, -.006, 0, .05, .075, -2, (.02, .014, .01, 0))
            for s in (-1, 1): b.box(m @ T(s * .036, -.014, -.03), .016, .016, .11, PLASTER, (.70, .50, .26, 0))
            b.box(m @ T(0, -.014, .08), .10, .02, .02, PLASTER, GOLD)
            for i in range(5): b.box(m @ T(b.rnd.uniform(-.06, .06), -.05 - b.rnd.uniform(0, .05), -.01), .018, .018, .014, METAL, GOLD)
    if name == 'fountain':
        # Stands behind a pool that is part of the terrain
        def h(x, y): return .34 * max(0, 1 - math.hypot(x * .9, (y - .42) * 1.9) / .52) ** .55 * (1 + .25 * fbm(x * 5, y * 5, 57)) * step(.16, .24, y)
        def c(p, n): return mix((.10, .17, .05), (.34, .33, .30), step(.90, .68, n.z))
        massif(b, name, lambda x, y: h(x, y) * rim(x, y, .75, .92) - .05 * (1 - step(.10, .22, y) * rim(x, y, .75, .90)), c)
        for i in range(3): b.wall([Vector(p) for p in ((-.045 + i * .032, .155 - i * .004, -.02), (-.018 + i * .032, .155 - i * .004, -.02), (-.02 + i * .030, .27, .24), (-.040 + i * .030, .27, .24))], CLOTH, (.70, .88, .95, 0))
    return b

FOOTPRINTS = dict(barn=(.085, .125), sawmill=(.10, .14), fort=(.23, .23), academy=(.30, .20), landmark=(.20, .20), manufactory=(.22, .12), customs=(.21, .13), shrine=(.18, .18), ruin=(.20, .13), quarry=(.29, .16))
def founded(name, b):
    """For standing on slopes"""
    if name in FOOTPRINTS: b.box(T(0, 0, -.13), *FOOTPRINTS[name], .131, MASONRY, STONE_COLOR, top=False)
    return b

if __name__ == '__main__':
    export('works', [(f'{name}_lod0', founded(name, build)) for name, build in dict(
        barn=barn(), haystack=haystack(), fence=fence(), sheep=animal((.84, .80, .72, 0), (.12, .10, .09, 0), 1.0, True), cow=animal((.42, .23, .12, 0), (.80, .74, .66, 0), 1.35, False),
        mine=mine(), cart=cart(), headframe=headframe(), quarry=quarry(), crane=crane(), sawmill=sawmill(), logs=logs(), stump=stump(), tent=tents(), tent_red=tent_red(),
        stall0=stall(CANVAS[1]), stall1=stall(CANVAS[2]), crates=crates(), campfire=campfire(), rack=rack(), pumpjack=pumpjack(), derrick=derrick(), platform=platform(),
        boat=boat(), buoys=buoys(), fort=fort(), citadel=citadel(), academy=academy(), landmark=landmark(), manufactory=manufactory(), customs=customs(), shrine=shrine(),
        moai=moai(), windmill=windmill(), ruin=ruin(), rubble=rubble(), barbarians=barbarians(), bridge=bridge(), ice0=ice(0), ice1=ice(1)).items()])
    export('wonders', [(f'{name}_lod0', wonder(name)) for name in ('fuji', 'kilimanjaro', 'krakatoa', 'gibraltar', 'potosi', 'kailash', 'sinai', 'sri_pada', 'uluru',
        'grand_mesa', 'crater', 'geyser', 'el_dorado', 'solomon', 'fountain')])
