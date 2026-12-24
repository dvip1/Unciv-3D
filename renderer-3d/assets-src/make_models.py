"""Generates resources/models3d/*.glb: blender --background --factory-startup --python make_models.py

One hex has circumradius 1. Vertex colors hold linear tint * occlusion, alpha is wind sway.
UVs address cells of the 4 by 6 atlas made by make_textures.py. Objects are named <model>_lod<n>.
"""
import math, os, random
import bpy
from mathutils import Matrix, Vector, noise
from mathutils.bvhtree import BVHTree

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../resources/models3d')
LEAVES, BIG_LEAVES, NEEDLES, FROND, BARK, PLASTER, TILES, STONE, PLANKS, THATCH, DIRT, COBBLE, MASONRY, ROCK, TUFT, WHITE, \
    ROAD, RAIL, WHEAT, GREEN, FURROWS, METAL, CLOTH, ICE = range(24)
ROWS = 6
UP = Vector((0, 0, 1))

class Build:
    def __init__(self, seed=0):
        self.verts, self.faces, self.uvs, self.colors, self.normals = [], [], [], [], []
        self.rnd = random.Random(seed)

    def face(self, points, uvs, cell, colors, normals=None):
        """colors: one rgba or one per corner; normals likewise, default is the face normal"""
        points = [Vector(p) for p in points]
        first = len(self.verts)
        self.verts += points
        self.faces.append(list(range(first, first + len(points))))
        if normals is None:
            normals = (points[1] - points[0]).cross(points[2] - points[0]).normalized()
        if isinstance(normals, Vector): normals = [normals] * len(points)
        if not isinstance(colors[0], (tuple, list)): colors = [colors] * len(points)
        self.normals += normals
        self.colors += [tuple(c) for c in colors]
        for u, v in uvs:  # v counts from the top; inset against bleeding
            self.uvs.append(((cell % 4 + .02 + .96 * u) / 4, 1 - (cell // 4 + .02 + .96 * v) / ROWS))

    def wall(self, points, cell, color, texel=.22):
        """Quad with world scaled texture, first edge horizontal"""
        p = [Vector(q) for q in points]
        w = min((p[1] - p[0]).length / texel, 1)
        h = min((p[-1] - p[0]).length / texel, 1)
        u, v = self.rnd.random() * (1 - w), self.rnd.random() * (1 - h)
        uvs = [(u, v + h), (u + w, v + h), (u + w, v), (u, v)] if len(p) == 4 else [(u, v + h), (u + w, v + h), (u + w / 2, v)]
        self.face(p, uvs, cell, color)

    def box(self, m, w, d, h, cell, color, texel=.22, taper=1.0, top=True):
        """Standing on the origin of m"""
        a, b, x, y = w / 2, d / 2, w / 2 * taper, d / 2 * taper
        low = [m @ Vector(p) for p in ((-a, -b, 0), (a, -b, 0), (a, b, 0), (-a, b, 0))]
        high = [m @ Vector(p) for p in ((-x, -y, h), (x, -y, h), (x, y, h), (-x, y, h))]
        for i in range(4):
            j = (i + 1) % 4
            self.wall([low[i], low[j], high[j], high[i]], cell, color, texel)
        if top: self.wall(high, cell, color, texel)

    def tube(self, points, radii, sides, cell, color, sway=0.0):
        rings = []
        for i, (p, r) in enumerate(zip(points, radii)):
            rings.append([(Vector(p) + Vector((math.cos(a), math.sin(a), 0)) * r, Vector((math.cos(a), math.sin(a), .15)).normalized())
                          for a in (2 * math.pi * k / sides for k in range(sides + 1))])
        for i in range(len(rings) - 1):
            for k in range(sides):
                quad = [rings[i][k], rings[i][k + 1], rings[i + 1][k + 1], rings[i + 1][k]]
                shade = [.55 + .45 * min((i + o) / max(len(rings) - 1, 1) * 1.6, 1) for o in (0, 0, 1, 1)]
                self.face([q[0] for q in quad], [(k / sides, 1), ((k + 1) / sides, 1), ((k + 1) / sides, 0), (k / sides, 0)], cell,
                          [(color[0] * s, color[1] * s, color[2] * s, sway * (i + o) / len(rings)) for s, o in zip(shade, (0, 0, 1, 1))], [q[1] for q in quad])

    def disc(self, center, radius, sides, cell, color):
        c = Vector(center)
        for k in range(sides):
            a, b = 2 * math.pi * k / sides, 2 * math.pi * (k + 1) / sides
            self.face([c, c + Vector((math.cos(a), math.sin(a), 0)) * radius, c + Vector((math.cos(b), math.sin(b), 0)) * radius],
                      [(.5, .5), (.5 + .5 * math.cos(a), .5 + .5 * math.sin(a)), (.5 + .5 * math.cos(b), .5 + .5 * math.sin(b))], cell, color)

    def cone(self, center, radius, height, sides, cell, color):
        c = Vector(center); tip = c + UP * height
        for k in range(sides):
            a, b = 2 * math.pi * k / sides, 2 * math.pi * (k + 1) / sides
            na, nb = Vector((math.cos(a) * height, math.sin(a) * height, radius)).normalized(), Vector((math.cos(b) * height, math.sin(b) * height, radius)).normalized()
            self.face([c + Vector((math.cos(a), math.sin(a), 0)) * radius, c + Vector((math.cos(b), math.sin(b), 0)) * radius, tip],
                      [(k / sides, .9), ((k + 1) / sides, .9), ((k + .5) / sides, .2)], cell, color, [na, nb, (na + nb).normalized()])

    def occlude(self, strength=.85, reach=.22, rays=40):
        """Ambient occlusion into vertex colors, with ground at z = 0"""
        tree = BVHTree.FromPolygons(self.verts, self.faces)
        rnd = random.Random(1)
        directions = []
        while len(directions) < rays:
            v = Vector((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1)))
            if .1 < v.length < 1: directions.append(v.normalized())
        cache = {}
        index = 0
        for face in self.faces:
            middle = sum((self.verts[i] for i in face), Vector()) / len(face)
            for i in face:
                n = self.normals[index]
                p = self.verts[i].lerp(middle, .06) + n * .0015
                key = tuple(round(c, 3) for c in (*p, *n))
                if key not in cache:
                    hit = 0
                    for d in directions:
                        if d.dot(n) < 0: d = -d
                        if d.z < 0 and p.z / -d.z < reach: hit += .7; continue
                        found = tree.ray_cast(p, d, reach)
                        if found[0] is not None: hit += 1 - .6 * found[3] / reach
                    cache[key] = 1 - strength * hit / rays
                c = self.colors[index]
                ao = cache[key]
                self.colors[index] = (c[0] * ao, c[1] * ao ** 1.04, c[2] * ao ** 1.08, c[3])
                index += 1

    def emit(self, name):
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(self.verts, [], self.faces)
        layer = mesh.uv_layers.new(name='UVMap')
        for i, uv in enumerate(self.uvs): layer.data[i].uv = uv
        color = mesh.color_attributes.new('Color', 'FLOAT_COLOR', 'CORNER')
        for i, c in enumerate(self.colors): color.data[i].color = [min(max(x, 0), 1) for x in c]
        mesh.color_attributes.active_color = color
        mesh.normals_split_custom_set([tuple(n) for n in self.normals])
        bpy.context.collection.objects.link(bpy.data.objects.new(name, mesh))
        print('MODEL', name, sum(len(f) - 2 for f in self.faces))

# ---------------------------------------------------------------- vegetation

def fibonacci(n, rnd):
    turn = rnd.random() * 6.28
    for i in range(n):
        z = 1 - 2 * (i + .5) / n
        r = math.sqrt(1 - z * z)
        a = i * 2.39996 + turn
        yield Vector((r * math.cos(a), r * math.sin(a), z))

def card(b, center, normal, size, cell, colors, shading, roll=None, stretch=1.0):
    side = normal.cross(UP if abs(normal.z) < .9 else Vector((1, 0, 0))).normalized()
    up = side.cross(normal)
    roll = b.rnd.random() * 6.28 if roll is None else roll
    s, u = side * math.cos(roll) + up * math.sin(roll), up * math.cos(roll) - side * math.sin(roll)
    corners = [center + (s * x + u * y * stretch) * size for x, y in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
    b.face(corners, [(0, 1), (1, 1), (1, 0), (0, 0)], cell, colors, shading)

def lobe(b, center, radius, squash, count, size, cell, tint, crown, crown_height, lod):
    """Leaf cards over an ellipsoid around a dark core"""
    core = [center + Vector((d.x, d.y, d.z * squash)) * radius * .72 for d in OCTA]
    for f in OCTA_FACES:
        dark = [(tint[0] * .20, tint[1] * .24, tint[2] * .20, .5)] * 3
        b.face([core[i] for i in f], [(.5, .5)] * 3, WHITE, dark, [OCTA[i] for i in f])
    for d in fibonacci(count, b.rnd):
        if d.z < -.55: continue
        p = center + Vector((d.x, d.y, d.z * squash)) * radius * b.rnd.uniform(.82, 1.02)
        facing = (d + Vector((b.rnd.uniform(-.5, .5), b.rnd.uniform(-.5, .5), b.rnd.uniform(0, .7)))).normalized()
        # Shaded as part of the whole crown, not as flat cards
        shading = ((p - crown).normalized() * .75 + d * .35 + UP * .3).normalized()
        level = min(max((p.z - crown.z) / crown_height + .42, 0), 1)
        light = (.34 + .92 * level) * b.rnd.uniform(.80, 1.18)
        warm = b.rnd.uniform(-.06, .08)
        card(b, p, facing, size * b.rnd.uniform(.85, 1.15), cell, (tint[0] * light * (1 + warm * 2), tint[1] * light * (1 + warm), tint[2] * light, .4 + .6 * level), shading)

OCTA = [Vector(p) for p in ((1, 0, 0), (0, 1, 0), (-1, 0, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))]
OCTA_FACES = [(0, 1, 4), (1, 2, 4), (2, 3, 4), (3, 0, 4), (1, 0, 5), (2, 1, 5), (3, 2, 5), (0, 3, 5)]
BARK_COLOR = (.26, .19, .13, 0)

def broadleaf(seed, tint, height, width, lod):
    b = Build(seed)
    lean = Vector((b.rnd.uniform(-.02, .02), b.rnd.uniform(-.02, .02), 0))
    trunk = height * .42
    b.tube([(0, 0, -.02), lean * .5 + UP * trunk * .5, lean + UP * trunk * 1.3], [.017, .012, .008], 5 if lod == 0 else 3, BARK, BARK_COLOR)
    crown = lean + UP * height * .66
    lobes = [(crown + UP * height * .10, width * .70)]
    n = b.rnd.choice([4, 5])
    for i in range(n):
        a = 2 * math.pi * (i + b.rnd.uniform(-.25, .25)) / n
        lobes.append((crown + Vector((math.cos(a), math.sin(a), 0)) * width * .55 + UP * b.rnd.uniform(-.045, .02), width * b.rnd.uniform(.46, .6)))
    if lod: lobes = [(crown, width * .95)]
    for c, r in lobes:
        lobe(b, c, r, .82, 17 if lod == 0 else 13, .040 if lod == 0 else .072, LEAVES, tint, crown - UP * .05, height * .62, lod)
    return b

def conifer(seed, height, width, lod):
    b = Build(seed)
    b.tube([(0, 0, -.02), (0, 0, height * .9)], [.013, .003], 4 if lod == 0 else 3, BARK, (.20, .14, .10, 0))
    tiers = 9 if lod == 0 else 5
    per = 7 if lod == 0 else 5
    dark = (.018, .032, .018)
    b.cone((0, 0, height * .12), width * .55, height * .8, 5, WHITE, (*dark, .4))
    for t in range(tiers):
        f = t / (tiers - 1)
        z = height * (.20 + .72 * f)
        reach = width * (1 - f) ** .85 * b.rnd.uniform(.92, 1.08) + .022
        for k in range(per if f < .8 else 4):
            a = 2 * math.pi * (k + .5 * (t % 2) + b.rnd.uniform(-.12, .12)) / (per if f < .8 else 4)
            out = Vector((math.cos(a), math.sin(a), 0)); side = Vector((-out.y, out.x, 0))
            root, tip = UP * (z + .02), out * reach * b.rnd.uniform(.85, 1.12) + UP * (z - reach * b.rnd.uniform(.45, .7))
            half = side * reach * (.62 if lod == 0 else .8)
            light = (.55 + .55 * f) * b.rnd.uniform(.85, 1.15)
            inner = (.060 * light, .100 * light, .052 * light, .3 + .5 * f)
            outer = (.078 * light, .124 * light, .062 * light, .4 + .6 * f)
            n = (out * .8 + UP * .7).normalized()
            b.face([tip - half, tip + half, root + half * .7, root - half * .7], [(0, 1), (1, 1), (1, 0), (0, 0)], NEEDLES,
                   [outer, outer, inner, inner], [(n - side * .4).normalized(), (n + side * .4).normalized(), n, n])
    return b

def jungle(seed, lod):
    b = Build(seed)
    height = b.rnd.uniform(.38, .46)
    b.tube([(0, 0, -.02), (.01, 0, height * .85)], [.017, .009], 5 if lod == 0 else 3, BARK, (.30, .24, .18, 0))
    crown = UP * height * .84
    tint = (.044, .102, .030)
    lobes = [(crown, .085)]
    for i in range(5):
        a = 2 * math.pi * (i + b.rnd.uniform(-.2, .2)) / 5
        lobes.append((crown + Vector((math.cos(a), math.sin(a), 0)) * .092 + UP * b.rnd.uniform(-.035, .005), .064))
    if lod: lobes = [(crown, .14)]
    for c, r in lobes:
        lobe(b, c, r, .55, 11, .052 if lod == 0 else .088, BIG_LEAVES, tint, crown - UP * .06, .16, lod)
    return b

def palm(seed, lod):
    b = Build(seed)
    bend = Vector((.055, .02, 0))
    height = .36
    b.tube([(0, 0, -.02), bend * .25 + UP * height * .5, bend + UP * height], [.014, .010, .009], 5 if lod == 0 else 3, BARK, (.33, .27, .19, 0))
    top = bend + UP * height
    count = 14 if lod == 0 else 8
    for i in range(count):
        a = 2 * math.pi * (i + b.rnd.uniform(-.2, .2)) / count
        out = Vector((math.cos(a), math.sin(a), 0)); side = Vector((-out.y, out.x, 0)) * (.027 if lod == 0 else .038)
        rise = b.rnd.uniform(-.01, .055)
        reach = b.rnd.uniform(.85, 1.1)
        p = [top, top + out * .066 * reach + UP * rise, top + out * .122 * reach + UP * (rise - .080)]
        for s in range(2):
            c0, c1 = [(.052 * k, .100 * k, .030 * k, .5 + .25 * (s + o)) for o, k in ((0, .7 + .3 * s), (1, 1 + .3 * s))]
            b.face([p[s + 1] - side, p[s + 1] + side, p[s] + side, p[s] - side], [(0, (s + 1) / 2), (1, (s + 1) / 2), (1, s / 2), (0, s / 2)], FROND,
                   [c1, c1, c0, c0], (out * .35 + UP).normalized())
    return b

def bush(seed, lod):
    b = Build(seed)
    lobe(b, UP * .022, .040, .75, 11 if lod == 0 else 6, .032, LEAVES, (.085, .118, .040), Vector((0, 0, -.01)), .09, lod)
    return b

def tuft(seed, lod):
    b = Build(seed)
    for i in range(3 if lod == 0 else 2):
        a = math.pi * i / 3 + b.rnd.uniform(-.2, .2)
        s = Vector((math.cos(a), math.sin(a), 0)) * .032
        base, tip = (.085, .095, .035, 0), (.20, .20, .085, 1)
        b.face([-s, s, s + UP * .055, -s + UP * .055], [(0, 1), (1, 1), (1, 0), (0, 0)], TUFT, [base, base, tip, tip], UP)
    return b

def rock(seed, lod):
    b = Build(seed)
    import bmesh
    bm = bmesh.new()
    bmesh.ops.create_icosphere(bm, subdivisions=2 if lod == 0 else 1, radius=1)
    shape = Vector((b.rnd.uniform(.8, 1.3), b.rnd.uniform(.7, 1), b.rnd.uniform(.55, .85))) * .05
    for v in bm.verts:
        n = noise.noise(v.co * 1.3 + Vector((seed * 7.1, 0, 0)))
        # Terracing gives broken planes instead of a potato
        r = 1 + .55 * round(n * 3) / 3 + .1 * noise.noise(v.co * 4)
        v.co = Vector((v.co.x * shape.x, v.co.y * shape.y, v.co.z * shape.z)) * r + UP * shape.z * .35
    for f in bm.faces:
        tone = b.rnd.uniform(.85, 1.1)
        color = (.30 * tone, .275 * tone, .24 * tone, 0)
        p = [v.co.copy() for v in f.verts]
        n = f.normal
        s = n.cross(UP if abs(n.z) < .9 else Vector((1, 0, 0))).normalized(); t = n.cross(s)
        b.face(p, [(min(max(.5 + q.dot(s) * 5, 0), 1), min(max(.5 + q.dot(t) * 5, 0), 1)) for q in p], ROCK, color)
    b.occlude(.8, .1)
    return b

# ---------------------------------------------------------------- city

CREAM = [(.80, .69, .52), (.86, .77, .62), (.74, .60, .43), (.83, .72, .58), (.72, .64, .54)]
CLAY = [(.62, .235, .120), (.56, .20, .105), (.68, .28, .15), (.52, .215, .13)]
STONE_COLOR = (.80, .72, .59, 0)
MARBLE = (.90, .86, .78, 0)
DARK = (.045, .036, .030, 0)

def opaque(c): return (*c, 0)

def gable(b, m, w, d, h, rise, roof, wall, over=.008, thick=.006):
    """Roof along local y on top of walls of height h"""
    a, y = w / 2, d / 2
    for s in (-1, 1):  # gable triangles
        p = [m @ Vector(q) for q in ((-a, s * y, h), (a, s * y, h), (0, s * y, h + rise))]
        b.wall(p if s < 0 else [p[1], p[0], p[2]], PLASTER, wall)
    slope = rise / a
    e, z = a + over, h - over * slope
    Y = y + over
    for s in (-1, 1):
        low0, low1 = Vector((s * e, -Y, z)), Vector((s * e, Y, z))
        top0, top1 = Vector((0, -Y, h + rise)), Vector((0, Y, h + rise))
        t = UP * thick
        q = [low0 + t, low1 + t, top1 + t, top0 + t]
        if s < 0: q = [q[1], q[0], q[3], q[2]]
        b.wall([m @ v for v in q], TILES, roof, .15)
        rim = tuple(c * .55 for c in roof[:3]) + (0,)
        side = [low0, low1, low1 + t, low0 + t] if s > 0 else [low1, low0, low0 + t, low1 + t]
        b.wall([m @ v for v in side], PLANKS, rim)
        for end, sign in ((-Y, -1), (Y, 1)):
            r = [Vector((s * e, end, z)), Vector((0, end, h + rise)), Vector((0, end, h + rise)) + t, Vector((s * e, end, z)) + t]
            if s * sign > 0: r = [r[1], r[0], r[3], r[2]]
            b.wall([m @ v for v in r], PLANKS, rim)
    ridge = m @ Matrix.Translation((0, 0, h + rise + thick * .4))
    b.box(ridge, .008, 2 * Y, .006, TILES, tuple(c * .85 for c in roof[:3]) + (0,))

def opening(b, m, x, y, z, w, h, facing, color=DARK):
    """Window or door just in front of a wall; facing is +-1 along local x, or +-2 along local y"""
    o = .0012
    if abs(facing) == 1:
        s = facing
        p = [(x + s * o, y - s * w / 2, z), (x + s * o, y + s * w / 2, z), (x + s * o, y + s * w / 2, z + h), (x + s * o, y - s * w / 2, z + h)]
    else:
        s = facing // 2
        p = [(x + s * w / 2, y + s * o, z), (x - s * w / 2, y + s * o, z), (x - s * w / 2, y + s * o, z + h), (x + s * w / 2, y + s * o, z + h)]
    b.face([m @ Vector(q) for q in p], [(0, 1), (1, 1), (1, 0), (0, 0)], PLANKS, color)

def house(b, m, kind):
    r = b.rnd
    wall, roof = opaque(r.choice(CREAM)), opaque(r.choice(CLAY))
    w, d = r.uniform(.052, .064), r.uniform(.070, .094)
    h = r.choice([.046, .052, .072])
    b.box(m, w + .005, d + .005, .009, STONE, STONE_COLOR)
    b.box(m, w, d, h, PLASTER, wall, top=False)
    gable(b, m, w, d, h, w * r.uniform(.42, .52), roof, wall)
    for storey in range(2 if h > .06 else 1):
        for s in (-1, 1):
            for k in (-1, 1): opening(b, m, s * w / 2, k * d * .26, .020 + .028 * storey, .009, .012, s)
            if storey: opening(b, m, 0, s * d / 2, .020 + .028, .010, .012, 2 * s)
    opening(b, m, 0, -d / 2, .006, .013, .024, -2, (.16, .095, .05, 0))
    if kind == 1:  # wing
        side = r.choice((-1, 1))
        wing = m @ Matrix.Translation((side * (w / 2 + .014), d * .12, 0)) @ Matrix.Rotation(math.pi / 2, 4, 'Z')
        b.box(wing, .042, .040, h * .72, PLASTER, wall, top=False)
        gable(b, wing, .042, .040, h * .72, .018, roof, wall)
    if r.random() < .6:
        b.box(m @ Matrix.Translation((w * .24, d * .2, h + .008)), .010, .010, .032, MASONRY, (.55, .45, .37, 0))

def temple(b, m, w=.15, d=.21):
    for i in range(3): b.box(m @ Matrix.Translation((0, 0, i * .008)), w + .05 - i * .014, d + .05 - i * .014, .008, MASONRY, MARBLE)
    base = m @ Matrix.Translation((0, 0, .024))
    b.box(base, w * .62, d * .70, .072, PLASTER, (.86, .78, .66, 0))
    def column(x, y):
        c = base @ Vector((x, y, 0))
        b.tube([c, c + UP * .007, c + UP * .007, c + UP * .066, c + UP * .072], [.0085, .0085, .0062, .0052, .0085], 7, PLASTER, MARBLE)
    for i in range(6):
        x = (i / 5 - .5) * (w - .015)
        for s in (-1, 1): column(x, s * (d - .015) / 2)
    for i in range(1, 7):
        for s in (-1, 1): column(s * (w - .015) / 2, (i / 7 - .5) * (d - .015))
    b.box(base @ Matrix.Translation((0, 0, .072)), w, d, .012, MASONRY, MARBLE)
    gable(b, base, w, d, .084, .036, (.60, .25, .14, 0), MARBLE, .006, .005)
    opening(b, base, 0, -d * .35, .001, .026, .05, -2, (.10, .06, .035, 0))

def amphitheatre(b, m, radius=.088):
    n = 20
    for ring, (r0, r1, z0, z1) in enumerate(((radius, radius * .97, 0, .062), (radius * .84, radius * .80, .062, .046), (radius * .66, radius * .62, .046, .028))):
        for k in range(n):
            a, c = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
            def at(r, ang, z): return m @ Vector((r * math.cos(ang) * 1.12, r * math.sin(ang) * .9, z))
            if ring == 0:
                b.wall([at(r0, a, 0), at(r0, c, 0), at(r0, c, z1), at(r0, a, z1)], MASONRY, STONE_COLOR)
                b.wall([at(r0, a, z1), at(r0, c, z1), at(radius * .84, c, z1), at(radius * .84, a, z1)], MASONRY, STONE_COLOR)
                mid = (a + c) / 2
                for z in (.006, .034):  # arches
                    q = [at(r0 * 1.012, mid - .07, z), at(r0 * 1.012, mid + .07, z), at(r0 * 1.012, mid + .07, z + .015), at(r0 * 1.012, mid, z + .021), at(r0 * 1.012, mid - .07, z + .015)]
                    b.face(q, [(0, 1), (1, 1), (1, .3), (.5, 0), (0, .3)], WHITE, DARK)
            else:
                b.wall([at(r0, a, z0), at(r0, a, z1), at(r0, c, z1), at(r0, c, z0)][::-1], MASONRY, STONE_COLOR)
                r2 = radius * (.66 if ring == 1 else .46)
                b.wall([at(r0, a, z1), at(r0, c, z1), at(r2, c, z1), at(r2, a, z1)], STONE, (.72, .65, .53, 0))
    for k in range(n):
        a, c = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
        r = radius * .46
        p = [m @ Vector((r * math.cos(t) * 1.12, r * math.sin(t) * .9, z)) for t, z in ((a, .028), (c, .028), (c, .012), (a, .012))]
        b.wall(p, MASONRY, STONE_COLOR)
        b.face([m @ Vector((0, 0, .012)), p[3], p[2]], [(.5, .5), (.3, .3), (.6, .3)], ROCK, (.80, .66, .42, 0))

def city():
    b = Build(12)
    b.disc((0, 0, .004), .74, 28, DIRT, (.52, .42, .29, 0))
    b.disc((0, 0, .006), .20, 18, COBBLE, (.66, .60, .50, 0))
    gates = [math.radians(a) for a in (-90, 35, 155)]
    for g in gates:  # streets
        m = Matrix.Rotation(g, 4, 'Z')
        for i in range(5):
            x0, x1 = .17 + i * .1, .27 + i * .1
            b.wall([m @ Vector(p) for p in ((x0, -.026, .0075), (x1, -.026, .0075), (x1, .026, .0075), (x0, .026, .0075))], COBBLE, (.62, .56, .46, 0), .15)
    R, n = .575, 24
    def ring(k): return Vector((math.cos(2 * math.pi * k / n), math.sin(2 * math.pi * k / n), 0)) * R
    def near_gate(angle, width): return any(abs((angle - g + math.pi) % (2 * math.pi) - math.pi) < width for g in gates)
    for k in range(n):
        p, q = ring(k), ring(k + 1)
        mid = (p + q) / 2
        angle = math.atan2(mid.y, mid.x)
        length = (q - p).length
        m = Matrix.Translation(mid) @ Matrix.Rotation(angle + math.pi / 2, 4, 'Z')
        if not near_gate(angle, math.pi / n):
            b.box(m, length + .006, .022, .070, STONE, STONE_COLOR, .16)
            for i in range(5):  # battlements
                b.box(m @ Matrix.Translation(((i / 4 - .5) * length * .86, -.008, .070)), .014, .007, .011, STONE, STONE_COLOR)
        if k % 2 == 0 and not near_gate(2 * math.pi * k / n, .12):
            b.tube([p, p + UP * .098, p + UP * .100, p + UP * .112], [.027, .025, .030, .030], 9, STONE, STONE_COLOR)
            b.cone(p + UP * .112, .035, .046, 9, TILES, opaque(b.rnd.choice(CLAY)))
    for g in gates:
        for s in (-1, 1):
            m = Matrix.Rotation(g, 4, 'Z') @ Matrix.Translation((R, s * .048, 0))
            b.box(m, .050, .042, .115, MASONRY, STONE_COLOR)
            for x in (-1, 1):
                for y in (-1, 1): b.box(m @ Matrix.Translation((x * .018, y * .015, .115)), .012, .010, .012, MASONRY, STONE_COLOR)
        m = Matrix.Rotation(g, 4, 'Z') @ Matrix.Translation((R, 0, .058))
        b.box(m, .036, .058, .034, MASONRY, STONE_COLOR)
    temple(b, Matrix.Translation((-.01, .035, .004)) @ Matrix.Rotation(math.radians(0), 4, 'Z'))
    spots = [(Matrix.Rotation(math.radians(95), 4, 'Z') @ Vector((.385, 0, 0)), .135)]
    amphitheatre(b, Matrix.Translation(spots[0][0]) @ Matrix.Rotation(math.radians(5), 4, 'Z'))
    houses = 0
    for radius, count in ((.265, 15), (.365, 21), (.475, 28)):
        for i in range(count):
            a = 2 * math.pi * (i + b.rnd.uniform(-.13, .13)) / count
            if near_gate(a, .062 / radius): continue
            p = Vector((math.cos(a), math.sin(a), 0)) * (radius + b.rnd.uniform(-.010, .010))
            if any((p - c).length < keep for c, keep in spots): continue
            turn = a + (math.pi / 2 if b.rnd.random() < .3 else 0) + b.rnd.uniform(-.13, .13)
            house(b, Matrix.Translation(p) @ Matrix.Rotation(turn, 4, 'Z'), 1 if b.rnd.random() < .22 else 0)
            houses += 1
    b.occlude(.78, .13, 48)
    return b

def export(name, models):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for model, build in models: build.emit(model)
    bpy.ops.export_scene.gltf(filepath=f'{OUT}/{name}.glb', export_format='GLB', export_vertex_color='ACTIVE',
                              export_all_vertex_colors=False, export_materials='NONE', export_animations=False)

def single_house(seed):
    b = Build(seed)
    house(b, Matrix.Identity(4), seed % 2)
    b.occlude(.9, .13, 48)
    return b

if __name__ == '__main__':
    GREENS = [(.078, .118, .036), (.105, .132, .038), (.060, .100, .034)]
    nature = []
    for lod in (0, 1):
        for i, (h, w) in enumerate(((.33, .112), (.29, .125), (.36, .100))): nature.append((f'broadleaf{i}_lod{lod}', broadleaf(20 + i, GREENS[i], h, w, lod)))
        for i, (h, w) in enumerate(((.42, .098), (.35, .088))): nature.append((f'conifer{i}_lod{lod}', conifer(40 + i, h, w, lod)))
        for i in range(2): nature.append((f'jungle{i}_lod{lod}', jungle(60 + i, lod)))
        nature.append((f'palm0_lod{lod}', palm(70, lod)))
        nature.append((f'bush0_lod{lod}', bush(80, lod)))
        nature.append((f'tuft0_lod{lod}', tuft(90, lod)))
        for i in range(2): nature.append((f'rock{i}_lod{lod}', rock(100 + i, lod)))
    export('nature', nature)
    export('city', [('city_lod0', city())] + [(f'house{i}_lod0', single_house(200 + i)) for i in range(3)])
