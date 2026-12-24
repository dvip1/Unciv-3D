"""Generates units.glb: blender --background --factory-startup --python make_units.py

Built in meters and scaled down at the end, with large heads and weapons to be readable from far above. Units face -y.
The alpha of vertex colors is not sway here but tells unit.vert what a vertex belongs to, see code().
"""
import contextlib, math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from make_structures import *

SCALE = .118
LEFT_LEG, RIGHT_LEG, FRONT_LEG, BACK_LEG = 1, 2, 3, 4
# Moved by unit.vert around the pivot in UnitModel.kt: the arm with a weapon, both arms with a gun or the string of a bow,
# what recoils, what throws, cloth in the wind, what spins
ARM, ARMS, BARREL, THROWER, FLAG, ROTOR = 5, 6, 7, 8, 9, 10
def code(limb=0, team=0): return (limb * 4 + team) * 2 / 255
def team(shade=1.0): return (shade, shade, shade, code(0, 1))       # replaced by the nation's outer color
def second(shade=1.0): return (shade, shade, shade, code(0, 2))     # and by its inner color
def of(color, limb): return (*color[:3], color[3] + code(limb))

SKIN, HAIR, LEATHER, DARK_LEATHER = (.40, .225, .135, 0), (.045, .028, .018, 0), (.20, .105, .05, 0), (.075, .043, .025, 0)
IRON, BRONZE, BLACK, LINEN = (.40, .42, .45, 0), (.62, .38, .13, 0), (.035, .036, .04, 0), (.62, .54, .40, 0)
KHAKI, OLIVE, HAUL_GREY, ARMOR_GREY = (.27, .22, .12, 0), (.115, .135, .065, 0), (.27, .30, .33, 0), (.19, .205, .20, 0)
HORSES = dict(bay=((.21, .095, .045, 0), HAIR), white=((.62, .58, .52, 0), (.42, .38, .33, 0)), black=((.065, .05, .042, 0), HAIR))

class Unit(Build):
    limb = 0
    def face(self, points, uvs, cell, colors, normals=None):
        """Everything belongs to the limb set by part(), unless its color says otherwise"""
        if self.limb and isinstance(colors, tuple) and not colors[3] >= code(1): colors = of(colors, self.limb)
        super().face(points, uvs, cell, colors, normals)

    @contextlib.contextmanager
    def part(self, limb):
        before, self.limb = self.limb, limb
        yield
        self.limb = before

    def sweep(self, points, radii, sides, cell, color, cap=True):
        """Tube of elliptical rings along points; radii are (across, along the other axis)"""
        points = [Vector(p) for p in points]
        rings = []
        for i, p in enumerate(points):
            along = (points[min(i + 1, len(points) - 1)] - points[max(i - 1, 0)]).normalized()
            side = Vector((1, 0, 0)) if abs(along.x) < .9 else Vector((0, 1, 0))
            side = (side - along * side.dot(along)).normalized()
            other = along.cross(side)
            rx, ry = radii[i] if isinstance(radii[i], tuple) else (radii[i], radii[i])
            rx, ry = max(rx, .001), max(ry, .001)
            rings.append([(p + side * math.cos(a) * rx + other * math.sin(a) * ry, (side * math.cos(a) / rx + other * math.sin(a) / ry).normalized())
                          for a in (2 * math.pi * k / sides for k in range(sides + 1))])
        for i in range(len(rings) - 1):
            for k in range(sides):
                q = [rings[i][k], rings[i][k + 1], rings[i + 1][k + 1], rings[i + 1][k]]
                self.face([v[0] for v in q], [(k / sides, .9), ((k + 1) / sides, .9), ((k + 1) / sides, .1), (k / sides, .1)], cell, color, [v[1] for v in q])
        if cap:
            for ring, turn in ((rings[0], -1), (rings[-1], 1)):
                self.face([v[0] for v in ring[:-1]][::turn], [(.5 + .4 * math.cos(6.283 * k / sides), .5 + .4 * math.sin(6.283 * k / sides)) for k in range(sides)][::turn], cell, color)

    def block(self, center, size, cell, color, taper=1.0, turn=I):
        """Box around center"""
        self.box(T(*center) @ turn @ T(0, 0, -size[2] / 2), *size, cell, color, 1.6, taper)

    def plate(self, points, cell, color):
        """Visible from both sides"""
        p = [Vector(q) for q in points]
        # Not quite in the same place, or both sides would flicker
        d = (p[1] - p[0]).cross(p[2] - p[0]).normalized() * .008
        self.wall([q + d for q in p], cell, color, 1.6); self.wall([q - d for q in p[::-1]], cell, color, 1.6)

    def wheel(self, x, y, r, width=.10, spokes=True, color=WOOD, cell=PLANKS):
        n = 12
        at = lambda k, q, s: Vector((x + s * width / 2, y + q * math.cos(6.2832 * k / n), r + q * math.sin(6.2832 * k / n)))
        inner = r * .78 if spokes else 0
        for k in range(n):
            self.wall([at(k, r, -1), at(k, r, 1), at(k + 1, r, 1), at(k + 1, r, -1)], cell, color, 1.6)
            for s in (-1, 1):
                q = [at(k, r, s), at(k + 1, r, s), at(k + 1, inner, s), at(k, inner, s)]
                self.wall((q if s > 0 else q[::-1]) if spokes else (q[:3] if s > 0 else q[:3][::-1]), cell, color, 1.6)
            if spokes: self.wall([at(k + 1, inner, -1), at(k + 1, inner, 1), at(k, inner, 1), at(k, inner, -1)], cell, color, 1.6)
        if spokes:
            for k in range(4):
                a = math.pi * k / 4
                d = Vector((0, math.cos(a), math.sin(a))) * r * .85
                self.sweep([Vector((x, y, r)) - d, Vector((x, y, r)) + d], [.035, .035], 4, cell, color, False)
        self.sweep([(x - width, y, r), (x + width, y, r)], [r * .17, r * .17], 6, METAL, IRON)

# ---------------------------------------------------------------- people

def person(b, at=(0, 0, 0), legs=LINEN, boots=DARK_LEATHER, top=None, skirt=None, sleeves=None, head='bare', hat=None, right=(-.36, -.30, 1.12), left=(.36, -.22, 1.10),
           mounted=False, robe=None, belt=DARK_LEATHER, cape=None, both=False):
    """right and left are where the hands are, which move independently unless both"""
    o = Vector(at)
    top = top or team()
    sleeves = sleeves or top
    P = lambda x, y, z: o + Vector((x, y, z))
    if mounted:
        for s in (-1, 1):
            b.sweep([P(s * .10, 0, .92), P(s * .33, -.16, .80), P(s * .36, -.06, .38)], [.12, .10, .07], 6, CLOTH, legs)
            b.block(P(s * .36, -.12, .36), (.13, .30, .12), CLOTH, boots)
    elif robe:
        b.sweep([P(0, 0, .02), P(0, 0, .5), P(0, 0, .95)], [(.34, .32), (.27, .24), (.21, .17)], 9, CLOTH, robe, False)
    else:
        for s, limb in ((1, LEFT_LEG), (-1, RIGHT_LEG)):
            b.sweep([P(s * .12, .02, .92), P(s * .14, -.02, .50), P(s * .15, .02, .10)], [(.125, .13), (.10, .10), (.075, .08)], 6, CLOTH, of(legs, limb), False)
            b.block(P(s * .15, -.05, .09), (.16, .34, .18), CLOTH, of(boots, limb), .8)
    if skirt: b.sweep([P(0, 0, .55), P(0, 0, .98)], [(.30, .25), (.21, .17)], 9, CLOTH, skirt, False)
    b.sweep([P(0, 0, .88), P(0, 0, 1.08), P(0, -.01, 1.34), P(0, 0, 1.50), P(0, 0, 1.56)], [(.21, .16), (.20, .155), (.28, .19), (.22, .15), (.08, .08)], 9, CLOTH, top)
    if belt: b.sweep([P(0, 0, .93), P(0, 0, 1.01)], [(.225, .175), (.222, .172)], 9, CLOTH, belt, False)
    for s, hand in ((-1, right), (1, left)):
        shoulder, hand = P(s * .29, 0, 1.42), P(*hand)
        elbow = (shoulder + hand) / 2 + Vector((s * .07, .06, -.09))
        with b.part(ARMS if both else ARM if s < 0 else 0):
            b.sweep([shoulder, elbow], [.095, .075], 6, CLOTH, sleeves)
            b.sweep([elbow, hand], [.072, .055], 6, CLOTH, sleeves if robe else SKIN)
            b.block(hand, (.13, .13, .13), CLOTH, SKIN)
    # Head
    b.sweep([P(0, 0, 1.52), P(0, 0, 1.60)], [.08, .08], 6, CLOTH, SKIN, False)
    b.sweep([P(0, -.01, 1.57), P(0, -.02, 1.64), P(0, -.01, 1.78), P(0, 0, 1.90), P(0, 0, 1.95)], [(.08, .08), (.125, .135), (.145, .155), (.12, .13), (.05, .05)], 8, CLOTH, SKIN)
    top_of = lambda low, r, color, cell=METAL, high=2.0: b.sweep([P(0, 0, low), P(0, 0, (low + high) / 2 + .03), P(0, 0, high - .04), P(0, 0, high)],
                                                              [(r, r * 1.08), (r * .95, r), (r * .6, r * .62), .01], 9, cell, color, False)
    if head == 'bare': top_of(1.76, .165, hat or HAIR, CLOTH, 1.99); b.block(P(0, .09, 1.72), (.24, .12, .24), CLOTH, hat or HAIR)
    if head == 'cap': top_of(1.80, .175, hat or LEATHER, CLOTH)
    if head == 'helmet': top_of(1.74, .18, hat or IRON); b.block(P(0, -.165, 1.77), (.035, .03, .16), METAL, hat or IRON)
    if head == 'crest':
        top_of(1.74, .18, hat or BRONZE)
        for s in (-1, 1): b.block(P(s * .135, -.08, 1.68), (.04, .10, .17), METAL, hat or BRONZE)
        b.block(P(0, .03, 2.06), (.05, .42, .17), CLOTH, second(), .8)
    if head == 'great':
        b.sweep([P(0, 0, 1.55), P(0, 0, 1.92), P(0, 0, 2.01)], [(.17, .185), (.175, .19), (.09, .10)], 8, METAL, hat or IRON)
        b.block(P(0, -.186, 1.79), (.25, .02, .035), PLASTER, BLACK)
    if head == 'kettle': top_of(1.80, .16, hat or IRON); b.sweep([P(0, 0, 1.79), P(0, 0, 1.83)], [(.29, .30), (.17, .18)], 10, METAL, hat or IRON)
    if head == 'brim':
        top_of(1.82, .15, hat or LEATHER, CLOTH); b.sweep([P(0, 0, 1.82), P(0, 0, 1.85)], [(.31, .31), (.30, .30)], 10, CLOTH, hat or LEATHER)
    if head == 'tricorne':
        c = [P(.33 * math.sin(a), -.33 * math.cos(a), 1.93) for a in (0, 2.094, 4.189)]
        low = [P(.15 * math.sin(a), -.15 * math.cos(a), 1.80) for a in (0, 2.094, 4.189)]
        for i in range(3): b.plate([low[i], low[(i + 1) % 3], c[(i + 1) % 3], c[i]], CLOTH, hat or BLACK)
        top_of(1.80, .16, hat or BLACK, CLOTH, 2.02)
    if head == 'shako':
        b.sweep([P(0, 0, 1.79), P(0, 0, 2.10)], [(.155, .165), (.165, .175)], 9, CLOTH, hat or BLACK); b.block(P(0, -.20, 1.81), (.20, .13, .025), CLOTH, BLACK)
        b.block(P(0, -.16, 2.17), (.05, .05, .15), CLOTH, second())
    if head == 'steel': top_of(1.78, .19, hat or OLIVE, PLASTER, 2.02); b.sweep([P(0, 0, 1.76), P(0, 0, 1.81)], [(.215, .235), (.19, .20)], 10, PLASTER, hat or OLIVE)
    if head == 'hood': b.sweep([P(0, .02, 1.50), P(0, .04, 1.74), P(0, .05, 1.94), P(0, .08, 2.02)], [(.20, .19), (.175, .165), (.12, .13), .02], 8, CLOTH, hat or team(.8), False)
    if head == 'turban': b.sweep([P(0, 0, 1.78), P(0, 0, 1.86), P(0, 0, 1.97), P(0, 0, 2.05)], [(.17, .18), (.22, .23), (.17, .18), .04], 9, CLOTH, hat or LINEN)
    if head == 'kabuto':
        b.sweep([P(0, .02, 1.72), P(0, .02, 1.84)], [(.27, .27), (.18, .19)], 9, PLASTER, second(.7), False); top_of(1.80, .175, hat or BLACK)
        for s in (-1, 1): b.plate([P(s * .03, -.19, 1.88), P(s * .10, -.20, 1.86), P(s * .24, -.22, 2.20), P(s * .19, -.22, 2.20)], METAL, GOLD)
    if head == 'cone': b.sweep([P(0, 0, 1.80), P(0, 0, 1.92), P(0, 0, 2.06)], [(.34, .34), (.18, .18), .01], 10, THATCH, hat or (.62, .48, .24, 0))
    if head == 'bork':
        b.sweep([P(0, 0, 1.76), P(0, 0, 1.90)], [(.17, .18), (.17, .18)], 9, METAL, GOLD, False); b.sweep([P(0, 0, 1.88), P(0, .02, 2.22), P(0, .12, 2.32)], [(.16, .16), (.17, .13), (.17, .05)], 9, CLOTH, LINEN)
        b.plate([P(-.16, .12, 2.32), P(.16, .12, 2.32), P(.15, .26, 1.62), P(-.15, .26, 1.62)], CLOTH, LINEN)
    if head == 'kepi': b.sweep([P(0, 0, 1.79), P(0, -.01, 2.00)], [(.16, .17), (.145, .15)], 9, CLOTH, hat or LINEN); b.block(P(0, -.21, 1.82), (.20, .14, .025), CLOTH, BLACK); b.plate([P(-.15, .13, 1.84), P(.15, .13, 1.84), P(.17, .20, 1.52), P(-.17, .20, 1.52)], CLOTH, hat or LINEN)
    if head == 'morion':
        top_of(1.80, .16, hat or IRON, high=2.06); b.plate([P(0, -.20, 1.96), P(0, .20, 1.96), P(0, .08, 2.20), P(0, -.08, 2.20)], METAL, hat or IRON)
        for s in (-1, 1): b.plate([P(0, -.36, 1.92), P(s * .20, -.05, 1.80), P(s * .20, .05, 1.80), P(0, .34, 1.92)], METAL, hat or IRON)
    if head == 'fur': b.sweep([P(0, 0, 1.76), P(0, 0, 1.84), P(0, 0, 1.94), P(0, 0, 2.02)], [(.19, .20), (.225, .235), (.20, .21), .10], 9, THATCH, hat or DARK_LEATHER)
    if head == 'plumes':
        b.sweep([P(0, 0, 1.84), P(0, 0, 1.88)], [(.36, .34), (.33, .31)], 10, CLOTH, hat or second()); top_of(1.84, .17, hat or second(), CLOTH)
        for x, tall in ((.12, 2.34), (.22, 2.22), (.0, 2.24)): b.sweep([P(x, .10, 1.94), P(x + .04, .16, tall), P(x + .10, .30, tall + .02)], [(.03, .03), (.075, .05), .02], 5, CLOTH, LINEN if x else team())
    if head == 'mohawk': b.block(P(0, .03, 2.01), (.045, .30, .16), CLOTH, HAIR, .8); b.sweep([P(.02, .16, 2.0), P(.10, .26, 2.24)], [.03, .008], 4, CLOTH, LINEN)
    if head == 'beast':
        c = hat or (.72, .40, .10, 0)
        top_of(1.74, .19, c, THATCH, 2.02); b.sweep([P(0, -.10, 1.92), P(0, -.27, 1.88)], [(.11, .08), (.07, .05)], 7, THATCH, c); b.sweep([P(0, .10, 1.80), P(0, .20, 1.45), P(0, .24, 1.05)], [(.16, .07), (.24, .05), (.16, .03)], 7, THATCH, c)
        for s in (-1, 1): b.sweep([P(s * .11, .0, 1.98), P(s * .14, .0, 2.08)], [.045, .02], 5, THATCH, c)
    if cape: b.plate([P(-.24, .18, 1.46), P(.24, .18, 1.46), P(.33, .36, .55), P(-.33, .36, .55)], CLOTH, cape)

def spear(b, x, y, low, high, lean=.0, r=.022, tip=IRON, color=PALE_WOOD):
    with b.part(ARM):
        a, c = Vector((x, y, low)), Vector((x, y - lean, high))
        b.sweep([a, c], [r, r], 5, PLANKS, color)
        d = (c - a).normalized()
        b.sweep([c, c + d * .10, c + d * .32], [(.02, .02), (.065, .022), .004], 4, METAL, tip, False)

def blade(b, hand, tip, width=.05, color=IRON, guard=BRONZE):
    with b.part(ARM):
        h, t = Vector(hand), Vector(tip)
        d = (t - h).normalized()
        b.sweep([h - d * .12, h + d * .08], [.028, .028], 5, CLOTH, DARK_LEATHER)
        b.sweep([h + d * .08, h + d * .12], [(.13, .035), (.13, .035)], 4, METAL, guard)
        b.sweep([h + d * .12, h + (t - h) * .85, t], [(.018, width), (.016, width * .85), .003], 4, METAL, color, False)

def round_shield(b, x, y, z, r, color, boss=BRONZE):
    ring = lambda q, d: [Vector((x + q * math.cos(6.2832 * k / 14), y - d, z + q * math.sin(6.2832 * k / 14))) for k in range(14)]
    outer, mid, c = ring(r, 0), ring(r * .82, .045), Vector((x, y - .085, z))
    out = Vector((0, -1, 0))
    for k in range(14):
        j = (k + 1) % 14
        b.face([outer[k], outer[j], mid[j], mid[k]], [(0, 1), (1, 1), (1, 0), (0, 0)], METAL, boss)
        b.face([mid[k], mid[j], c], [(.2, .8), (.8, .8), (.5, .2)], PLASTER, color, [(out + (v - c) * .8).normalized() for v in (mid[k], mid[j], c)])
        b.face([outer[j], outer[k], Vector((x, y, z))], [(.2, .8), (.8, .8), (.5, .5)], PLANKS, WOOD)
    b.sweep([(x, y - .06, z), (x, y - .14, z)], [r * .24, r * .10], 8, METAL, boss)

def tall_shield(b, x, y, z, w, h, color, emblem):
    cols = 5
    at = lambda i, v: Vector((x + (i / cols - .5) * w, y - .10 * (1 - (2 * i / cols - 1) ** 2), z + v * h / 2))
    for i in range(cols):
        b.plate([at(i, -1), at(i + 1, -1), at(i + 1, 1), at(i, 1)], PLASTER, color)
    b.block((x, y - .115, z), (.07, .03, h * .8), PLASTER, emblem); b.block((x, y - .105, z), (w * .7, .03, .07), PLASTER, emblem)
    b.sweep([(x, y - .10, z), (x, y - .17, z)], [.09, .04], 8, METAL, BRONZE)

def bow(b, x, y, z, size=.62, color=LEATHER):
    points = [Vector((x, y + .34 * (abs(t) ** 1.7) * size / .62, z + t * size)) for t in (-1, -.72, -.36, 0, .36, .72, 1)]
    b.sweep(points, [.012, .02, .027, .030, .027, .02, .012], 5, PLANKS, color)
    b.sweep([points[0], points[-1]], [.006, .006], 3, PLASTER, LINEN, False)

def gun(b, hand, muzzle, bayonet=False, wood=WOOD):
    with b.part(ARMS):
        h, m = Vector(hand), Vector(muzzle)
        d = (m - h).normalized()
        b.sweep([h - d * .42 + Vector((0, 0, -.07)), h - d * .05, h + d * .45], [(.03, .075), (.03, .045), (.026, .03)], 5, PLANKS, wood)
        b.sweep([h, m], [.024, .020], 5, METAL, (.12, .12, .13, 0))
        if bayonet: b.sweep([m, m + d * .30], [(.012, .022), .003], 3, METAL, IRON)

def banner(b, x, y, low, high, length, color, emblem):
    with b.part(FLAG):
        n = 5
        at = lambda i, t: Vector((x, y + length * i / n, low + (high - low) * t - .10 * i / n))
        for i in range(n):
            for t in (0, 1 / 3, 2 / 3): b.plate([at(i, t), at(i + 1, t), at(i + 1, t + 1 / 3), at(i, t + 1 / 3)], CLOTH, emblem if t == 1 / 3 and 0 < i < 4 else color)

def quiver(b, at=(.10, .20, 1.30)):
    x, y, z = at
    b.sweep([(x - .10, y, z - .32), (x + .06, y + .02, z + .22)], [.065, .075], 6, CLOTH, LEATHER)
    b.sweep([(x + .06, y + .02, z + .22), (x + .09, y + .02, z + .34)], [.07, .06], 6, CLOTH, second())

def soldier(kind):
    b = Unit(100)
    if kind == 'warrior':
        person(b, legs=SKIN, boots=LEATHER, top=SKIN, skirt=team(), right=(-.44, -.28, 1.30))
        with b.part(ARM): b.sweep([(-.44, -.20, 1.10), (-.46, -.36, 1.55), (-.48, -.52, 1.95)], [.035, .06, .11], 6, PLANKS, WOOD)
        round_shield(b, .36, -.30, 1.05, .30, team(), LEATHER)
    if kind == 'spearman':
        person(b, legs=SKIN, boots=LEATHER, top=LEATHER, skirt=team(), sleeves=SKIN, head='cap', hat=BRONZE, right=(-.42, -.18, 1.20))
        spear(b, -.42, -.20, .10, 2.35); round_shield(b, .32, -.30, 1.06, .33, team(), LEATHER)
    if kind == 'swordsman':
        person(b, legs=LINEN, boots=LEATHER, top=IRON, skirt=team(), sleeves=team(), head='helmet', hat=IRON, right=(-.42, -.32, 1.15))
        blade(b, (-.42, -.34, 1.15), (-.46, -.72, 1.98), .06); round_shield(b, .34, -.30, 1.06, .37, team(), IRON)
    if kind == 'pikeman':
        person(b, legs=team(.7), boots=DARK_LEATHER, top=IRON, skirt=team(), sleeves=second(), head='kettle', right=(-.34, -.26, 1.28), left=(-.22, -.34, .98))
        spear(b, -.28, -.30, .05, 3.0, .15)
    if kind == 'longswordsman':
        person(b, legs=IRON, boots=IRON, top=team(), skirt=team(), sleeves=IRON, head='great', right=(-.38, -.36, 1.18), left=(.34, -.26, 1.12), cape=None)
        blade(b, (-.38, -.38, 1.18), (-.46, -.82, 2.14), .065)
        q = [Vector(v) for v in ((.10, -.36, 1.42), (.62, -.36, 1.42), (.60, -.38, 1.02), (.36, -.38, .62), (.12, -.38, 1.02))]
        b.face(q[::-1], [(.2, .2), (.8, .2), (.8, .5), (.5, .9), (.2, .5)], PLASTER, team()); b.face(q, [(.2, .2), (.8, .2), (.8, .5), (.5, .9), (.2, .5)], PLANKS, WOOD)
        b.block((.36, -.40, 1.12), (.08, .03, .52), PLASTER, second()); b.block((.36, -.395, 1.20), (.42, .03, .08), PLASTER, second())
    if kind == 'archer':
        person(b, legs=LINEN, boots=LEATHER, top=team(), skirt=team(), sleeves=SKIN, head='bare', right=(-.20, -.30, 1.40), left=(.20, -.62, 1.36)); bow(b, .20, -.66, 1.36); quiver(b)
    if kind == 'longbowman':
        person(b, legs=team(.55), boots=LEATHER, top=LEATHER, skirt=team(), sleeves=team(), head='hood', right=(-.20, -.30, 1.40), left=(.20, -.62, 1.36)); bow(b, .20, -.66, 1.30, .92); quiver(b)
    if kind == 'crossbowman':
        person(b, legs=team(.55), boots=DARK_LEATHER, top=(.24, .25, .27, 0), skirt=team(), sleeves=team(), head='kettle', right=(-.14, -.30, 1.26), left=(.10, -.52, 1.26)); quiver(b)
        b.sweep([(-.05, -.18, 1.27), (-.02, -.86, 1.32)], [(.035, .05), (.03, .04)], 5, PLANKS, WOOD)
        b.sweep([(-.42, -.60, 1.31), (-.22, -.76, 1.32), (-.02, -.82, 1.32), (.18, -.76, 1.32), (.38, -.60, 1.31)], [.015, .027, .03, .027, .015], 5, METAL, STEEL)
        b.sweep([(-.42, -.60, 1.31), (.38, -.60, 1.31)], [.007, .007], 3, PLASTER, LINEN, False)
    if kind == 'musketman':
        person(b, legs=LINEN, boots=BLACK, top=team(), skirt=team(), sleeves=team(), head='tricorne', right=(-.22, -.30, 1.10), left=(.14, -.46, 1.28), belt=LINEN, both=True)
        gun(b, (-.22, -.30, 1.10), (.42, -.72, 1.72), True)
        for s in (-1, 1): b.sweep([(s * .20, -.13, 1.45), (0, -.20, 1.2), (-s * .19, -.16, .98)], [(.035, .012)] * 3, 4, CLOTH, LINEN)
    if kind == 'rifleman':
        person(b, legs=(.12, .13, .17, 0), boots=BLACK, top=team(), skirt=team(), sleeves=team(), head='shako', right=(-.24, -.28, 1.12), left=(.12, -.52, 1.26), belt=LINEN, both=True)
        gun(b, (-.24, -.28, 1.12), (.32, -.95, 1.50), True); b.block((0, .26, 1.28), (.36, .18, .40), CLOTH, LEATHER)
    if kind in ('infantry', 'modern'):
        cloth = KHAKI if kind == 'infantry' else OLIVE
        person(b, legs=cloth, boots=BLACK, top=cloth, skirt=None if kind == 'modern' else cloth, sleeves=cloth, head='steel', hat=cloth, right=(-.20, -.30, 1.16), left=(.12, -.54, 1.24), both=True)
        gun(b, (-.20, -.30, 1.16), (.16, -1.02, 1.36), wood=WOOD if kind == 'infantry' else BLACK)
        b.block((0, .27, 1.25), (.40, .22, .48), CLOTH, team()); b.sweep([(0, 0, 1.84), (0, 0, 1.88)], [(.200, .212), (.192, .204)], 10, CLOTH, team(), False)
        for s in (-1, 1): b.block((s * .12, -.19, 1.12), (.13, .08, .18), CLOTH, DARK_LEATHER)
    if kind == 'scout':
        person(b, legs=LEATHER, boots=DARK_LEATHER, top=(.17, .20, .08, 0), skirt=(.17, .20, .08, 0), head='hood', right=(-.42, -.30, 1.22), cape=team())
        b.sweep([(-.42, -.28, .02), (-.42, -.32, 2.05)], [.03, .025], 5, PLANKS, WOOD); b.block((.24, .16, .86), (.24, .18, .26), CLOTH, LEATHER)
    if kind == 'worker':
        person(b, legs=(.16, .17, .22, 0), boots=LEATHER, top=LINEN, sleeves=LINEN, head='brim', hat=(.66, .48, .20, 0), right=(-.38, -.34, 1.22))
        b.block((0, -.17, 1.12), (.30, .06, .46), CLOTH, team())
        with b.part(ARM):
            b.sweep([(-.38, -.22, .92), (-.40, -.48, 1.78)], [.028, .024], 5, PLANKS, PALE_WOOD)
            b.sweep([(-.40, -.86, 1.62), (-.40, -.48, 1.80), (-.40, -.12, 1.82)], [.012, .045, .012], 5, METAL, IRON)
    if kind == 'settler':
        person(b, robe=team(), top=team(), head='hood', hat=LINEN, right=(-.30, -.32, 1.10), left=(.32, -.30, 1.06)); b.block((.34, -.36, 1.00), (.34, .30, .24), THATCH, (.62, .44, .20, 0))
    if kind == 'pilgrim':
        person(b, robe=LINEN, top=LINEN, head='hood', hat=team(), right=(-.40, -.32, 1.24), left=(.24, -.34, 1.18), belt=second())
        b.sweep([(-.40, -.32, .02), (-.40, -.34, 2.22)], [.028, .024], 5, PLANKS, WOOD); b.sweep([(-.40, -.34, 2.18), (-.40, -.34, 2.34), (-.40, -.34, 2.50)], [.02, .10, .02], 6, METAL, GOLD)
        b.block((.24, -.40, 1.22), (.24, .08, .30), CLOTH, LEATHER); b.plate([(-.13, -.20, 1.44), (.13, -.20, 1.44), (.14, -.32, .30), (-.14, -.32, .30)], CLOTH, team())
    if kind == 'scholar':
        person(b, robe=team(), top=team(), head='cap', hat=second(), right=(-.34, -.36, 1.26), left=(.30, -.34, 1.18), belt=GOLD, cape=second(.9))
        b.block((.24, -.42, 1.24), (.30, .08, .34), PLASTER, LINEN); b.sweep([(-.36, -.40, 1.10), (-.34, -.42, 1.62)], [.04, .04], 6, PLASTER, LINEN)
    return b

# ---------------------------------------------------------------- riders

def horse(b, coat='bay', tack=None, barding=None, y=0.0, x=0.0, tall=1.0):
    body, mane = HORSES[coat]
    P = lambda px, py, pz: (x + px, y + py, pz * tall)
    skin = barding or body
    b.sweep([P(0, .84, 1.12), P(0, .66, 1.18), P(0, .25, 1.12), P(0, -.25, 1.12), P(0, -.62, 1.20), P(0, -.80, 1.26)], [(.08, .10), (.25, .30), (.26, .30), (.26, .31), (.22, .29), (.10, .14)], 9, CLOTH, skin)
    b.sweep([P(0, -.55, 1.26), P(0, -.85, 1.58), P(0, -1.02, 1.86)], [(.17, .27), (.12, .19), (.09, .13)], 7, CLOTH, skin)
    b.sweep([P(0, -.94, 1.93), P(0, -1.14, 1.80), P(0, -1.36, 1.56), P(0, -1.40, 1.50)], [(.09, .11), (.105, .14), (.07, .09), (.05, .06)], 7, CLOTH, IRON if barding else body)
    for s in (-1, 1): b.sweep([P(s * .06, -.96, 1.98), P(s * .075, -.98, 2.14)], [.035, .005], 4, CLOTH, body)
    b.plate([P(0, -.40, 1.52), P(0, -.92, 2.04), P(0, -.74, 1.90), P(0, -.32, 1.38)], CLOTH, mane)
    b.sweep([P(0, .84, 1.24), P(0, 1.02, 1.05), P(0, 1.06, .55)], [.05, .085, .03], 5, CLOTH, mane)
    for s in (-1, 1):
        for fy, limb in ((-.55, FRONT_LEG if s > 0 else BACK_LEG), (.62, BACK_LEG if s > 0 else FRONT_LEG)):
            b.sweep([P(s * .15, fy, 1.10), P(s * .16, fy + (.05 if fy > 0 else -.02), .58), P(s * .16, fy, .10)], [(.10, .15), (.06, .07), (.05, .055)], 6, CLOTH, of(body, limb), False)
            b.sweep([P(s * .16, fy, .12), P(s * .16, fy - .02, .0)], [.065, .085], 6, CLOTH, of(BLACK, limb))
    if tack: b.sweep([P(0, .34, 1.13), P(0, -.30, 1.13)], [(.285, .335), (.285, .335)], 9, CLOTH, tack, False)
    if barding:
        for s in (-1, 1): b.plate([P(s * .27, .74, 1.2), P(s * .28, -.64, 1.2), P(s * .33, -.70, .62), P(s * .33, .80, .62)], CLOTH, barding)

def rider(kind):
    b = Unit(200)
    seat = (0, .05, .62)
    hand = lambda x, y, z: (seat[0] + x, seat[1] + y, seat[2] + z)
    if kind == 'horseman':
        horse(b, 'bay', team()); person(b, seat, LINEN, LEATHER, LEATHER, team(), SKIN, 'crest', mounted=True, right=(-.42, -.24, 1.24), left=(.22, -.34, 1.10), cape=team(.85)); spear(b, -.42, -.22, 1.05, 3.05, .55)
        round_shield(b, .40, -.12, 1.66, .28, team())
    if kind == 'knight':
        horse(b, 'white', None, team()); person(b, seat, IRON, IRON, IRON, team(), IRON, 'great', mounted=True, right=(-.42, -.20, 1.10), left=(.24, -.34, 1.10)); spear(b, -.44, .45, 1.45, 2.55, 2.0, .035, IRON, second())
        b.block((.40, -.10, 1.72), (.07, .44, .54), PLASTER, second())
    if kind == 'horse_archer':
        horse(b, 'bay', team()); person(b, seat, LEATHER, DARK_LEATHER, team(), team(), team(), 'helmet', mounted=True, right=(-.16, -.26, 1.38), left=(.24, -.56, 1.34)); bow(b, *hand(.24, -.60, 1.34), .55); quiver(b, hand(.10, .20, 1.24))
    if kind == 'cavalry':
        horse(b, 'black', team()); person(b, seat, LINEN, BLACK, team(), team(), team(), 'shako', mounted=True, right=(-.46, -.22, 1.52), left=(.20, -.34, 1.10), belt=GOLD)
        blade(b, hand(-.46, -.22, 1.52), hand(-.56, -.66, 2.42), .05); b.sweep([hand(s * .30, 0, 1.45) for s in (-1, 1)], [(.09, .13)] * 2, 5, CLOTH, GOLD)
    if kind == 'lancer':
        horse(b, 'bay', team()); person(b, seat, team(.6), BLACK, IRON, team(), team(), 'kettle', mounted=True, right=(-.44, -.20, 1.16), left=(.22, -.34, 1.10)); spear(b, -.44, .10, .95, 3.35, .8)
        with b.part(ARM): b.plate([(-.44, -.50, 3.10), (-.44, -.58, 3.28), (-.44, .06, 3.16), (-.44, .04, 2.98)], CLOTH, second())
    if kind == 'general':
        horse(b, 'white', team()); person(b, seat, LINEN, BLACK, team(), team(), team(), 'crest', GOLD, mounted=True, right=(-.42, -.22, 1.24), left=(.22, -.34, 1.10), cape=second(), belt=GOLD)
        b.sweep([(-.42, -.18, .9), (-.42, -.18, 3.45)], [.03, .025], 5, PLANKS, WOOD); banner(b, -.42, -.16, 2.62, 3.38, .98, team(), second())
        b.sweep([(-.42, -.18, 3.44), (-.42, -.18, 3.62)], [.06, .01], 5, METAL, GOLD)
    if kind == 'camel':
        fur = (.46, .29, .14, 0)
        b.sweep([(0, .75, 1.40), (0, .40, 1.50), (0, 0, 1.62), (0, -.40, 1.46), (0, -.72, 1.42)], [(.10, .12), (.26, .30), (.24, .40), (.25, .30), (.12, .16)], 9, CLOTH, fur)
        b.sweep([(0, -.60, 1.42), (0, -.98, 1.36), (0, -1.22, 1.72), (0, -1.28, 2.10)], [(.13, .17), (.10, .13), (.08, .10), (.07, .09)], 7, CLOTH, fur); b.sweep([(0, -1.20, 2.18), (0, -1.46, 2.10), (0, -1.64, 2.0)], [(.09, .11), (.09, .10), (.06, .06)], 7, CLOTH, fur)
        for s in (-1, 1):
            for fy, limb in ((-.48, FRONT_LEG if s > 0 else BACK_LEG), (.52, BACK_LEG if s > 0 else FRONT_LEG)): b.sweep([(s * .15, fy, 1.36), (s * .16, fy, .70), (s * .16, fy, 0)], [(.10, .13), .06, .08], 6, CLOTH, of(fur, limb), False)
        b.sweep([(0, .30, 1.60), (0, -.28, 1.60)], [(.29, .42), (.29, .42)], 9, CLOTH, team(), False)
        person(b, (0, .02, 1.06), LINEN, LEATHER, LINEN, team(), LINEN, 'turban', team(), mounted=True, right=(-.16, -.26, 1.38), left=(.24, -.56, 1.34)); bow(b, .24, -.60, 2.40, .55)
    if kind == 'elephant':
        hide = (.19, .175, .165, 0)
        b.sweep([(0, 1.15, 1.55), (0, .80, 1.80), (0, .1, 1.90), (0, -.60, 1.86), (0, -.95, 1.80)], [(.18, .30), (.55, .70), (.62, .74), (.55, .68), (.30, .40)], 10, CLOTH, hide)
        b.sweep([(0, -.85, 2.05), (0, -1.15, 2.12), (0, -1.50, 1.95)], [(.34, .42), (.38, .46), (.24, .30)], 9, CLOTH, hide)
        b.sweep([(0, -1.48, 1.92), (0, -1.76, 1.50), (0, -1.80, .95), (0, -1.98, .62)], [.19, .15, .11, .07], 7, CLOTH, hide)
        for s in (-1, 1):
            b.sweep([(s * .20, -1.46, 1.72), (s * .28, -1.86, 1.42), (s * .26, -2.20, 1.52)], [.07, .06, .01], 6, PLASTER, (.75, .70, .58, 0))
            b.plate([(s * .34, -1.08, 2.42), (s * .82, -.92, 2.36), (s * .78, -.88, 1.62), (s * .36, -1.02, 1.70)], CLOTH, hide)
            for fy, limb in ((-.62, FRONT_LEG if s > 0 else BACK_LEG), (.72, BACK_LEG if s > 0 else FRONT_LEG)): b.sweep([(s * .32, fy, 1.60), (s * .33, fy, .80), (s * .33, fy, 0)], [.23, .18, .20], 8, CLOTH, of(hide, limb), False)
        b.sweep([(0, .62, 1.90), (0, -.42, 1.90)], [(.65, .77), (.65, .77)], 10, CLOTH, team(), False)
        b.box(T(0, .10, 2.58), .95, .95, .50, PLANKS, WOOD, 1.6, 1.1, False); b.box(T(0, .10, 2.62), .90, .90, .10, PLANKS, DARK_WOOD, 1.6)
        for s in (-1, 1): b.block((0, .10 + s * .50, 2.90), (1.0, .05, .24), CLOTH, second())
        person(b, (0, .10, 2.05), LINEN, LEATHER, team(), None, SKIN, 'helmet', right=(-.16, -.26, 1.38), left=(.24, -.56, 1.34)); bow(b, .24, -.50, 3.40, .55)
    if kind == 'chariot':
        for s in (-1, 1): horse(b, 'bay' if s < 0 else 'white', team(), y=-1.05, x=s * .40)
        b.sweep([(0, .75, .62), (0, -1.0, .95)], [.04, .035], 5, PLANKS, WOOD); b.sweep([(-.45, -1.35, 1.36), (.45, -1.35, 1.36)], [.035, .035], 5, PLANKS, WOOD)
        for s in (-1, 1): b.wheel(s * .62, 1.0, .50)
        b.box(T(0, 1.05, .55), 1.0, .80, .10, PLANKS, WOOD, 1.6); b.block((0, .64, .98), (1.0, .06, .80), PLANKS, team())
        for s in (-1, 1): b.block((s * .50, .95, .90), (.06, .62, .62), PLANKS, team())
        person(b, (.05, 1.02, .62), LINEN, LEATHER, LEATHER, team(), SKIN, 'helmet', BRONZE, right=(-.16, -.26, 1.38), left=(.24, -.56, 1.34)); bow(b, .29, .42, 1.96, .55)
    return b

# ---------------------------------------------------------------- machines

def tracks(b, x, length, width, height, color=BLACK):
    r = height / 2
    outline = [(-length / 2 + r * (1 - math.sin(a)), r - r * math.cos(a)) for a in (0, .8, 1.57, 2.34, 3.14)] + [(length / 2 - r * (1 - math.sin(a)), r + r * math.cos(a)) for a in (0, .8, 1.57, 2.34, 3.14)]
    n = len(outline)
    for i in range(n):
        (y0, z0), (y1, z1) = outline[i], outline[(i + 1) % n]
        b.wall([Vector(p) for p in ((x + width / 2, y0, z0), (x - width / 2, y0, z0), (x - width / 2, y1, z1), (x + width / 2, y1, z1))], METAL, color, .5)
    for s in (-1, 1):
        ring = [Vector((x + s * width / 2, y, z)) for y, z in outline]
        b.face(ring[::-1] if s > 0 else ring, [(.5 + .4 * y / length, .5 - .4 * (z / height - .5)) for y, z in outline][::-1 if s > 0 else 1], METAL, tuple(c * 1.5 for c in color[:3]) + (0,))
        for k in range(5): b.sweep([(x + s * width * .45, (k - 2) * length * .17, r * .85), (x + s * (width / 2 + .03), (k - 2) * length * .17, r * .85)], [r * .60, r * .58], 9, METAL, STEEL)

def barrel(b, p, q, r, color=ARMOR_GREY, brake=True, cell=METAL):
    p, q = Vector(p), Vector(q)
    with b.part(BARREL):
        # Longer than visible, as it recoils
        b.sweep([p - (q - p).normalized() * .15, q], [r * 1.25, r], 8, cell, color)
        if brake: b.sweep([q - (q - p) * .10, q], [r * 1.5, r * 1.5], 8, cell, color)

def machine(kind):
    b = Unit(300)
    if kind == 'catapult':
        for s in (-1, 1):
            b.block((s * .45, 0, .62), (.14, 2.1, .18), PLANKS, WOOD); b.sweep([(s * .45, .10, .66), (s * .45, -.22, 1.62)], [.07, .06], 5, PLANKS, WOOD); b.sweep([(s * .45, -.82, .66), (s * .45, -.24, 1.55)], [.055, .055], 5, PLANKS, WOOD)
            for y in (-.72, .72): b.wheel(s * .62, y, .42)
        for y in (-.95, 0, .95): b.block((0, y, .62), (.86, .12, .14), PLANKS, DARK_WOOD)
        b.sweep([(-.52, -.22, 1.60), (.52, -.22, 1.60)], [.08, .08], 6, PLANKS, WOOD); b.sweep([(-.42, .05, .72), (.42, .05, .72)], [.13, .13], 8, THATCH, (.55, .42, .24, 0))
        
        with b.part(THROWER): b.sweep([(0, .02, .70), (0, .55, 1.45), (0, .95, 1.95)], [.075, .06, .05], 6, PLANKS, PALE_WOOD); b.sweep([(0, .92, 1.90), (0, 1.02, 2.08)], [.10, .21], 8, PLANKS, WOOD); b.sweep([(0, .96, 1.96), (0, 1.03, 2.12), (0, 1.07, 2.22)], [.14, .15, .05], 7, ROCK, GREY_STONE)
        b.block((0, -1.02, .80), (.70, .05, .30), CLOTH, team())
    if kind == 'trebuchet':
        for s in (-1, 1):
            b.block((s * .55, 0, .12), (.16, 2.6, .18), PLANKS, WOOD)
            for y in (-1.0, 1.0): b.sweep([(s * .55, y, .16), (s * .35, 0, 2.55)], [.075, .06], 5, PLANKS, WOOD)
            b.sweep([(s * .47, -.55, 1.2), (s * .47, .55, 1.2)], [.05, .05], 5, PLANKS, DARK_WOOD)
        for y in (-1.1, 1.1): b.block((0, y, .12), (1.1, .16, .16), PLANKS, DARK_WOOD)
        b.sweep([(-.48, 0, 2.55), (.48, 0, 2.55)], [.07, .07], 6, METAL, IRON)
        with b.part(THROWER): b.sweep([(0, -.85, 2.05), (0, 0, 2.55), (0, 2.1, 3.75)], [.10, .09, .04], 6, PLANKS, PALE_WOOD); b.block((0, -.85, 1.62), (.62, .60, .72), PLANKS, team()); b.sweep([(0, 2.1, 3.75), (0, 2.0, 2.75)], [.012, .012], 3, PLASTER, LINEN); b.sweep([(0, 2.0, 2.78), (0, 2.0, 2.62), (0, 2.0, 2.5)], [.06, .15, .06], 7, ROCK, GREY_STONE)
    if kind == 'ram':
        for s in (-1, 1):
            for y in (-.8, .8): b.wheel(s * .66, y, .38); b.sweep([(s * .55, y, .40), (s * .45, y, 1.55)], [.06, .06], 5, PLANKS, WOOD)
            b.plate([(s * .82, -1.30, 1.36), (s * .82, 1.20, 1.36), (0, 1.20, 1.98), (0, -1.30, 1.98)], CLOTH, team())
            b.plate([(s * .60, -1.2, .45), (s * .60, 1.1, .45), (s * .62, 1.1, 1.0), (s * .62, -1.2, 1.0)], PLANKS, WOOD)
        with b.part(BARREL): b.sweep([(0, 1.15, .95), (0, -1.55, .95)], [.17, .17], 8, BARK, WOOD); b.sweep([(0, -1.50, .95), (0, -1.78, .95), (0, -2.02, .95)], [.21, .18, .06], 8, METAL, IRON)
    if kind == 'cannon':
        for s in (-1, 1): b.wheel(s * .46, 0, .58, .11); b.sweep([(s * .20, .05, .66), (s * .12, 1.45, .10)], [(.055, .09), (.05, .07)], 5, PLANKS, team())
        with b.part(BARREL): b.sweep([(0, .62, .74), (0, .48, .78), (0, .10, .83), (0, -.95, .98), (0, -1.02, .99)], [.10, .20, .185, .12, .15], 10, METAL, BRONZE); b.sweep([(0, -1.02, .99), (0, -1.025, .99)], [.085, .08], 8, PLASTER, BLACK)
    if kind in ('artillery', 'at_gun'):
        low = kind == 'at_gun'
        for s in (-1, 1): b.wheel(s * .58, 0, .42 if low else .52, .15, False, BLACK, METAL); b.sweep([(s * .14, .10, .50), (s * .52, 1.85, .08)], [(.06, .09), (.05, .07)], 5, METAL, OLIVE)
        z = .72 if low else .92
        b.plate([(-.62, -.22, .35), (.62, -.22, .35), (.52, -.06, z + .52), (-.52, -.06, z + .52)], METAL, OLIVE); b.block((0, -.24, z + .18), (.34, .03, .30), PLASTER, team())
        b.sweep([(0, .62, z - .04), (0, .05, z)], [.13, .13], 7, METAL, OLIVE); barrel(b, (0, .1, z), (0, -1.7, z + (.10 if low else .75)), .06 if low else .10, OLIVE)
    if kind == 'rocket_artillery':
        b.block((0, .1, .72), (1.0, 3.2, .28), METAL, OLIVE); b.block((0, -1.15, 1.22), (1.02, .85, .82), METAL, OLIVE, .9); b.block((0, -1.56, 1.36), (.82, .08, .34), PLASTER, (.03, .05, .07, 0)); b.block((0, -1.15, 1.66), (.6, .5, .05), PLASTER, team())
        for s in (-1, 1):
            for y in (-1.15, .55, 1.25): b.wheel(s * .52, y, .36, .24, False, BLACK, METAL)
        tilt = T(0, .60, 1.55) @ R(-28, 'X')
        b.box(tilt @ T(0, 0, -.25), 1.05, 1.9, .52, METAL, OLIVE, 1.6)
        for i in range(4):
            for j in range(2): c = [tilt @ Vector(((i - 1.5) * .24, y, -.12 + j * .24)) for y in (-.94, -1.00)]; b.sweep(c, [.10, .085], 7, METAL, BLACK)
    if kind == 'gatling':
        for s in (-1, 1): b.wheel(s * .46, 0, .50, .09)
        b.sweep([(0, 0, .55), (0, 1.25, .10)], [(.10, .09), (.07, .06)], 5, PLANKS, team()); b.sweep([(0, .50, .84), (0, -.10, .84)], [.17, .17], 9, METAL, BRONZE)
        for k in range(6): b.sweep([(.09 * math.cos(k * 1.047), -.10, .84 + .09 * math.sin(k * 1.047)), (.09 * math.cos(k * 1.047), -1.0, .84 + .09 * math.sin(k * 1.047))], [.035, .032], 5, METAL, STEEL, True)
        b.block((0, .12, 1.10), (.10, .22, .34), METAL, IRON)
    if kind == 'machine_gun':
        for a in (0, 2.1, 4.2): b.sweep([(0, 0, .55), (.50 * math.sin(a), .50 * math.cos(a), .02)], [.035, .03], 5, METAL, BLACK)
        b.block((0, .05, .66), (.15, .60, .20), METAL, ARMOR_GREY); b.sweep([(0, -.22, .68), (0, -.95, .72)], [.075, .07], 8, METAL, ARMOR_GREY); b.block((.20, .02, .56), (.22, .26, .22), METAL, team())
        for x in (-.7, -.35, 0, .35, .7): b.sweep([(x - .20, -.62 + .25 * x * x, .12), (x + .20, -.62 + .25 * x * x, .12)], [(.13, .12), (.13, .12)], 6, CLOTH, (.42, .34, .20, 0))
    if kind in ('tank', 'modern_tank', 'landship', 'apc', 'aa_gun', 'sam'):
        paint = dict(tank=OLIVE, modern_tank=(.27, .235, .15, 0), landship=(.20, .19, .125, 0), apc=OLIVE, aa_gun=OLIVE, sam=(.27, .235, .15, 0))[kind]
        if kind == 'landship':
            for s in (-1, 1):
                outline = [(-1.95, .62), (-1.70, 1.30), (-1.35, 1.50), (.75, 1.45), (1.75, .62), (1.55, .15), (1.2, 0), (-1.1, 0), (-1.75, .28)]
                for x in (s * .62, s * 1.02):
                    ring = [Vector((x, y, z)) for y, z in outline]; b.face(ring if x * s < .7 * 1 and s > 0 or x * s > .7 and s < 0 else ring[::-1], [(.5 + y / 5, .5 - z / 5) for y, z in outline][:: 1 if x * s < .7 and s > 0 or x * s > .7 and s < 0 else -1], METAL, paint)
                for i in range(9):
                    (y0, z0), (y1, z1) = outline[i], outline[(i + 1) % 9]; b.wall([Vector(p) for p in ((min(s * .62, s * 1.02), y0, z0), (max(s * .62, s * 1.02), y0, z0), (max(s * .62, s * 1.02), y1, z1), (min(s * .62, s * 1.02), y1, z1))], METAL, BLACK, .5)
                b.block((s * 1.12, -.35, .85), (.36, .70, .52), METAL, paint); barrel(b, (s * 1.15, -.65, .88), (s * 1.18, -1.45, .90), .07, paint, False); b.block((s * 1.03, .75, .88), (.03, .6, .40), PLASTER, team())
            b.block((0, -.1, .85), (1.26, 2.9, .95), METAL, paint); b.block((0, -.75, 1.52), (.80, .65, .42), METAL, paint, .9); b.block((0, .4, 1.36), (.7, .7, .06), PLASTER, team())
        else:
            long = 3.3 if kind == 'modern_tank' else 2.9
            for s in (-1, 1): tracks(b, s * .80, long, .40, .68); b.block((s * .82, 0, .74), (.46, long * .92, .07), METAL, paint)
            b.box(T(0, .05, .38), 1.25, long * .92, .52, METAL, paint, 1.6, .92)
            if kind in ('tank', 'modern_tank'):
                modern = kind == 'modern_tank'
                if modern: b.sweep([(0, .95, 1.12), (0, .2, 1.14), (0, -.50, 1.10), (0, -.82, 1.04)], [(.55, .22), (.66, .25), (.60, .22), (.22, .12)], 6, METAL, paint)
                else: b.sweep([(0, .12, .86), (0, .08, 1.12), (0, .08, 1.36), (0, .08, 1.42)], [(.60, .74), (.60, .72), (.42, .52), .25], 10, METAL, paint)
                barrel(b, (0, -.5, 1.12), (0, -2.5 if modern else -2.0, 1.20), .085, paint); b.sweep([(.22, .25, 1.36 if not modern else 1.32), (.22, .25, 1.52)], [.17, .16], 8, METAL, paint)
                for s in (-1, 1): b.block((s * (.60 if not modern else .64), .22, 1.13), (.08, .42, .26), PLASTER, team())
                b.block((0, 1.05, .93), (.70, .42, .07), PLASTER, team())
            if kind == 'apc':
                b.box(T(0, .15, .88), 1.30, 2.4, .42, METAL, paint, 1.6, .86); b.sweep([(0, -.1, 1.28), (0, -.1, 1.50)], [.34, .28], 8, METAL, paint); barrel(b, (0, -.3, 1.42), (0, -1.15, 1.46), .045, paint, False); b.block((0, .75, 1.32), (.7, .6, .05), PLASTER, team())
                for s in (-1, 1): b.block((s * .63, .3, 1.07), (.08, .6, .22), PLASTER, team())
            if kind == 'aa_gun':
                b.sweep([(0, .1, .86), (0, .1, 1.12)], [.56, .50], 8, METAL, paint); b.block((0, .15, 1.28), (.78, .60, .50), METAL, paint, .9); b.block((0, .15, 1.55), (.5, .4, .05), PLASTER, team())
                for s in (-1, 1): barrel(b, (s * .30, -.1, 1.36), (s * .30, -1.35, 2.45), .055, BLACK); b.block((s * .42, .15, 1.30), (.05, .4, .3), PLASTER, team())
            if kind == 'sam':
                b.box(T(0, .2, .88), 1.1, 1.5, .28, METAL, paint, 1.6, .9); b.block((0, .85, 1.18), (.6, .3, .06), PLASTER, team())
                for x in (-.33, 0, .33): b.sweep([(x, .85, 1.32), (x, -1.0, 2.05), (x, -1.32, 2.18)], [.12, .12, .01], 8, PLASTER, (.70, .70, .68, 0)); b.sweep([(x, -.90, 2.01), (x, -.98, 2.04)], [.126, .126], 8, PLASTER, team(), False)
                b.block((0, .1, 1.35), (.9, .15, .60), METAL, paint)
    if kind == 'robot':
        paint = ARMOR_GREY
        for s, limb in ((1, LEFT_LEG), (-1, RIGHT_LEG)):
            b.sweep([(s * .55, 0, 2.05), (s * .68, -.25, 1.20)], [.24, .20], 7, METAL, of(paint, limb)); b.sweep([(s * .68, -.25, 1.25), (s * .70, .08, .30)], [.22, .30], 7, METAL, of(HAUL_GREY, limb)); b.block((s * .70, -.12, .14), (.60, .95, .28), METAL, of(paint, limb), .85)
        b.block((0, 0, 2.05), (.95, .62, .40), METAL, HAUL_GREY); b.block((0, 0, 2.75), (1.55, .95, 1.10), METAL, paint, 1.15); b.block((0, -.52, 2.85), (.80, .10, .55), PLASTER, team()); b.block((0, -.10, 3.48), (.52, .52, .40), METAL, HAUL_GREY, .85); b.block((0, -.36, 3.50), (.36, .05, .10), PLASTER, (1, .10, .04, 0))
        for s in (-1, 1): b.block((s * 1.12, 0, 3.10), (.62, .75, .55), PLASTER, team(), .85); b.sweep([(s * 1.18, 0, 2.95), (s * 1.24, -.10, 2.20)], [.17, .16], 7, METAL, HAUL_GREY); b.block((s * 1.24, -.45, 2.05), (.38, 1.0, .38), METAL, paint); barrel(b, (s * 1.24, -.9, 2.05), (s * 1.24, -1.65, 2.08), .11, BLACK)
        for s in (-1, 1): b.block((s * .5, .55, 3.35), (.40, .40, .70), METAL, HAUL_GREY)
    if kind == 'helicopter':
        z = 1.35
        b.sweep([(0, -1.55, z - .10), (0, -1.35, z), (0, -.75, z + .12), (0, .25, z + .16), (0, .75, z + .14), (0, 2.35, z + .20)], [(.10, .10), (.25, .28), (.34, .46), (.36, .46), (.22, .28), (.08, .11)], 9, METAL, OLIVE)
        b.sweep([(0, -1.30, z + .18), (0, -.95, z + .40), (0, -.55, z + .46)], [(.12, .06), (.24, .16), (.20, .12)], 8, PLASTER, (.03, .06, .08, 0)); b.sweep([(0, 0, z + .5), (0, 0, z + .82)], [.13, .06], 7, METAL, BLACK)
        for k in range(4):
            a = .4 + k * 1.5708; d, n = Vector((math.cos(a), math.sin(a), 0)), Vector((-math.sin(a), math.cos(a), 0)) * .08; c = Vector((0, 0, z + .82))
            with b.part(ROTOR): b.plate([c - n, c + d * 2.1 - n + UP * .05, c + d * 2.1 + n + UP * .05, c + n], METAL, BLACK)
        b.plate([(0, 2.15, z + .2), (0, 2.6, z + .85), (0, 2.8, z + .85), (0, 2.5, z + .15)], METAL, team())
        for s in (-1, 1): b.plate([(s * .25, -.15, z + .10), (s * 1.0, -.10, z), (s * 1.0, .25, z), (s * .25, .35, z + .10)], METAL, OLIVE); b.sweep([(s * .78, -.55, z - .14), (s * .78, .45, z - .14)], [.13, .13], 8, METAL, ARMOR_GREY); b.block((s * .37, .25, z + .16), (.06, .40, .30), PLASTER, team())
    if kind == 'rocket_part':
        b.block((0, .1, .55), (1.1, 3.0, .20), METAL, ARMOR_GREY)
        for s in (-1, 1):
            for y in (-1.1, -.5, .7, 1.3): b.wheel(s * .50, y, .30, .22, False, BLACK, METAL)
        b.sweep([(0, 1.55, 1.15), (0, 1.30, 1.18), (0, -.90, 1.18), (0, -1.55, 1.18), (0, -1.95, 1.18)], [.32, .50, .50, .30, .02], 12, PLASTER, (.78, .78, .76, 0)); b.sweep([(0, .6, 1.18), (0, .3, 1.18)], [.508, .508], 12, PLASTER, team(), False); b.sweep([(0, 1.80, 1.15), (0, 1.52, 1.15)], [.42, .22], 10, METAL, BLACK)
    if kind == 'wagon':
        for s in (-1, 1):
            b.wheel(s * .62, -.55, .42); b.wheel(s * .62, .80, .50)
        b.box(T(0, .15, .52), 1.0, 2.2, .42, PLANKS, WOOD, 1.6, 1.08); b.block((0, -.98, .72), (1.0, .05, .30), PLANKS, team())
        n = 8
        arch = lambda y, k: Vector((.60 * math.cos(math.pi * k / n), y * (1 + .10 * math.sin(math.pi * k / n)) + .15, .92 + .95 * math.sin(math.pi * k / n)))
        for y0, y1 in ((-1.12, -.4), (-.4, .4), (.4, 1.12)):
            for k in range(n): b.plate([arch(y0, k), arch(y1, k), arch(y1, k + 1), arch(y0, k + 1)], CLOTH, (.74, .66, .50, 0) if y0 != -.4 else team())
        ox, dark = (.34, .20, .11, 0), (.10, .07, .05, 0)
        for s in (-1, 1):
            x = s * .36; y = -2.0
            b.sweep([(x, y + .75, .85), (x, y + .55, .92), (x, y - .4, .95), (x, y - .65, .98)], [(.10, .12), (.27, .32), (.28, .34), (.15, .20)], 8, CLOTH, ox); b.sweep([(x, y - .62, 1.08), (x, y - .92, 1.02), (x, y - 1.12, .88)], [(.13, .16), (.13, .15), (.08, .08)], 7, CLOTH, ox)
            b.sweep([(x - .30, y - .80, 1.32), (x - .16, y - .76, 1.16), (x + .16, y - .76, 1.16), (x + .30, y - .80, 1.32)], [.008, .03, .03, .008], 5, PLASTER, LINEN)
            for t in (-1, 1):
                for fy, limb in ((-.38, FRONT_LEG if t > 0 else BACK_LEG), (.50, BACK_LEG if t > 0 else FRONT_LEG)): b.sweep([(x + t * .15, y + fy, .85), (x + t * .15, y + fy, 0)], [.10, .065], 6, CLOTH, of(ox, limb), False)
        b.sweep([(0, -.9, .65), (0, -2.4, .95)], [.04, .04], 5, PLANKS, WOOD); b.sweep([(-.6, -2.42, 1.20), (.6, -2.42, 1.20)], [.05, .05], 5, PLANKS, WOOD)
    return b

# ---------------------------------------------------------------- ships

def hull(b, stations, color, deck, cell=PLANKS, stripe=None, keel=-.45):
    """stations: y, half width, height of the side; the first is the bow"""
    def rib(y, w, h): return [Vector((-w, y, h)), Vector((-w * .97, y, h * .62)), Vector((-w * .75, y, 0)), Vector((-w * .25, y, keel)), Vector((w * .25, y, keel)), Vector((w * .75, y, 0)), Vector((w * .97, y, h * .62)), Vector((w, y, h))]
    ribs = [rib(*s) for s in stations]
    for p, q in zip(ribs, ribs[1:]):
        for k in range(7): b.wall([p[k + 1], p[k], q[k], q[k + 1]][::-1], cell, stripe if stripe and k in (0, 6) else color, 1.6)
        lower = Vector((0, 0, -.10))
        b.wall([p[0] * .98 + lower, p[7] * .98 + lower, q[7] * .98 + lower, q[0] * .98 + lower][::-1], cell, deck, 1.6)
        for k, s in ((0, 1), (7, -1)): b.wall([p[k], q[k], q[k] + lower, p[k] + lower][::s], cell, color, 1.6)
    for ends, turn in ((ribs[0], 1), (ribs[-1], -1)): b.face(ends[::-turn], [(.5 + .3 * v.x, .5 - .3 * v.z) for v in ends][::-turn], cell, stripe or color)

def mast(b, y, base, height, sails, sail_color, width=1.0, r=.05, flag=True):
    """sails: bottom, top and relative width"""
    b.sweep([(0, y, base), (0, y, height)], [r, r * .6], 6, PLANKS, WOOD)
    for low, high, w in sails:
        half = width * w / 2
        b.sweep([(-half, y, high), (half, y, high)], [.03, .03], 5, PLANKS, WOOD)
        n = 4
        belly = lambda i, t: Vector(((i / n * 2 - 1) * half * (1 + .06 * (1 - t)), y - .06 - .26 * w * math.sin(math.pi * min(t + .12, 1)) * (1 - .35 * (i / n * 2 - 1) ** 2), low + (high - low) * t))
        for i in range(n):
            for t in (0, .5): b.plate([belly(i, t), belly(i + 1, t), belly(i + 1, t + .5), belly(i, t + .5)], CLOTH, sail_color)
    if flag:
        with b.part(FLAG):
            for t in (0, .16, .32): b.plate([(0, y + t, height - t * .1), (0, y + t + .16, height - t * .1 - .016), (0, y + t + .16, height - .24 - t * .04), (0, y + t, height - .24 - t * .04)], CLOTH, team())

def oars(b, count, x, z, length=.75):
    for i in range(count):
        for s in (-1, 1):
            y = -1.05 + i * 2.1 / (count - 1)
            b.sweep([(s * x, y, z), (s * (x + length), y + .12, -.10)], [.022, .022], 4, PLANKS, PALE_WOOD); b.block((s * (x + length), y + .12, -.08), (.16, .035, .10), PLANKS, PALE_WOOD)

def turret(b, y, z, size=1.0, guns=2, color=HAUL_GREY, forward=True):
    s = -1 if forward else 1
    b.sweep([(0, y, z), (0, y, z + .20 * size)], [.25 * size, .25 * size], 9, METAL, color); b.block((0, y, z + .28 * size), (.50 * size, .56 * size, .22 * size), METAL, color, .85)
    for i in range(guns): x = (i - (guns - 1) / 2) * .15 * size; barrel(b, (x, y + s * .2 * size, z + .30 * size), (x, y + s * .90 * size, z + .36 * size), .032 * size, ARMOR_GREY, False)

def ship(kind):
    b = Unit(400)
    timber, decks = (.23, .125, .062, 0), (.42, .29, .16, 0)
    if kind in ('galley', 'dromon'):
        hull(b, [(-2.35, .05, .85), (-1.95, .22, .62), (-1.2, .42, .48), (0, .48, .44), (1.2, .42, .50), (1.85, .26, .78), (2.15, .10, 1.10)], timber, decks, stripe=team())
        b.sweep([(0, -2.2, .02), (0, -2.75, .06)], [.10, .02], 6, METAL, BRONZE); b.sweep([(0, 2.10, 1.05), (0, 2.35, 1.45), (0, 2.12, 1.70)], [.07, .06, .02], 6, PLANKS, team()); oars(b, 8, .44, .36)
        mast(b, -.05, .3, 2.35, [(.95, 2.05, 1.5)], LINEN if kind == 'galley' else second()); b.block((0, -.42, 1.50), (.40, .02, .40), CLOTH, team())
        if kind == 'dromon': b.block((0, -1.25, .72), (.52, .50, .46), PLANKS, WOOD); b.sweep([(0, -1.45, .95), (0, -1.95, 1.02)], [.07, .10], 7, METAL, BRONZE); b.block((0, 1.45, .85), (.55, .70, .45), PLANKS, WOOD)
    if kind in ('caravel', 'frigate', 'privateer'):
        big = kind == 'frigate'
        hull(b, [(-1.95, .05, 1.05), (-1.65, .28, .92), (-1.0, .52, .68), (0, .60, .60), (.9, .57, .68), (.95, .57, 1.02), (1.65, .46, 1.18), (1.85, .40, 1.25)], timber, decks, stripe=team() if not big else (.62, .50, .30, 0))
        b.sweep([(0, -1.85, .95), (0, -2.75, 1.45)], [.055, .025], 6, PLANKS, WOOD); b.plate([(0, -2.65, 1.36), (0, -1.15, .95), (0, -1.05, 2.10)], CLOTH, LINEN)
        sail = LINEN if kind != 'privateer' else (.10, .10, .11, 0)
        for y, h in ((-.95, 2.7), (.10, 3.1), (1.15, 2.6)) if big else ((-.70, 2.5), (.50, 2.7)): mast(b, y, .5, h, [(.95, h * .60, 1.35), (h * .63, h * .90, 1.0)], sail)
        b.block((0, -.36, 1.50) if big else (0, -1.02, 1.28), (.44, .02, .44), CLOTH, team())
        for s in (-1, 1):
            for i in range(6 if big else 3): y = -1.05 + i * (.38 if big else .6); b.sweep([(s * .50, y, .42), (s * .70, y, .43)], [.05, .045], 6, METAL, BLACK); b.block((s * .575, y, .42), (.03, .17, .17), PLASTER, second() if big else team())
        b.block((0, 1.86, .95), (.62, .05, .30), PLASTER, GOLD)
    if kind == 'turtle_ship':
        hull(b, [(-1.75, .20, .62), (-1.35, .48, .56), (0, .60, .52), (1.35, .50, .56), (1.75, .28, .62)], timber, decks, stripe=team()); oars(b, 6, .55, .34)
        for i in range(5):
            for s in (-1, 1): y = -1.4 + i * .56; b.plate([(s * .56, y, .56), (s * .56, y + .56, .56), (0, y + .56, 1.08), (0, y, 1.08)], TILES, (.10, .22, .17, 0)); b.sweep([(s * .30, y + .28, .80), (s * .38, y + .28, 1.02)], [.03, .003], 4, METAL, IRON)
        b.sweep([(0, -1.70, .70), (0, -2.00, 1.15), (0, -2.28, 1.22)], [.13, .11, .09], 7, PLASTER, team()); mast(b, .2, .9, 2.5, [(1.3, 2.25, 1.2)], LINEN)
    if kind == 'ironclad':
        hull(b, [(-2.2, .06, .34), (-1.6, .40, .32), (0, .56, .30), (1.6, .44, .32), (2.1, .14, .34)], (.115, .12, .125, 0), (.20, .15, .10, 0), METAL)
        b.sweep([(0, -.75, .22), (0, -.75, .72)], [.44, .44], 12, METAL, ARMOR_GREY); b.sweep([(0, -.75, .725), (0, -.75, .735)], [.445, .3], 12, PLASTER, team())
        for x in (-.13, .13): barrel(b, (x, -1.0, .48), (x, -1.62, .50), .07, BLACK, False)
        b.sweep([(0, .65, .2), (0, .65, 1.45)], [.19, .17], 9, METAL, BLACK); b.sweep([(0, .65, 1.22), (0, .65, 1.34)], [.19, .19], 9, PLASTER, team(), False); b.block((0, 1.25, .45), (.5, .5, .40), METAL, ARMOR_GREY)
        b.sweep([(0, 1.95, .3), (0, 1.95, 1.1)], [.02, .02], 4, PLANKS, WOOD); b.plate([(0, 1.95, 1.1), (0, 2.45, 1.05), (0, 2.45, .78), (0, 1.95, .80)], CLOTH, team())
    if kind in ('destroyer', 'battleship', 'missile_cruiser'):
        big = kind == 'battleship'; w = 1.35 if big else 1.0
        hull(b, [(-2.75, .03, .80), (-2.0, .24 * w, .62), (-.9, .42 * w, .50), (.6, .44 * w, .46), (1.9, .36 * w, .46), (2.45, .24 * w, .48)], HAUL_GREY, (.17, .185, .20, 0), METAL)
        b.block((0, -.25, .72), (.56 * w, .95, .50), METAL, HAUL_GREY, .92); b.block((0, -.32, 1.12), (.46 * w, .55, .36), METAL, HAUL_GREY, .88); b.block((0, -.58, 1.16), (.38 * w, .06, .11), PLASTER, (.03, .05, .07, 0))
        b.sweep([(0, -.15, 1.2), (0, -.10, 2.15)], [.05, .02], 5, METAL, ARMOR_GREY); b.block((0, -.12, 1.72), (.42, .05, .09), METAL, ARMOR_GREY); b.plate([(0, -.10, 2.12), (0, .38, 2.08), (0, .38, 1.84), (0, -.10, 1.88)], CLOTH, team())
        for y in ((.45, 1.0) if big else (.52,)): b.sweep([(0, y, .45), (0, y + .06, 1.38)], [(.17, .22), (.15, .20)], 9, METAL, HAUL_GREY); b.sweep([(0, y + .045, 1.10), (0, y + .055, 1.25)], [(.170, .220), (.165, .215)], 9, PLASTER, team(), False)
        if kind == 'missile_cruiser':
            for y in (-1.35, 1.35):
                for i in range(3):
                    for j in range(2): b.block(((j - .5) * .24, y + (i - 1) * .24, .56), (.18, .18, .12), PLASTER, (.68, .68, .66, 0) if (i + j) % 2 else team())
            turret(b, -1.85, .50, .7, 1); b.block((0, .15, 1.02), (.50, .30, .50), METAL, HAUL_GREY); b.block((0, -.02, 1.10), (.34, .05, .30), PLASTER, ARMOR_GREY)
        else:
            turret(b, -1.62, .52, 1.15 if big else .75, 3 if big else 2); turret(b, 1.75, .42, 1.15 if big else .75, 3 if big else 2, forward=False)
            if big: turret(b, -1.02, .74, 1.05, 3)
        b.block((0, 2.12 if kind != 'battleship' else 2.3, .45), (.40, .30, .02), PLASTER, team())
    if kind == 'carrier':
        hull(b, [(-2.9, .10, .72), (-2.2, .40, .66), (0, .56, .62), (2.3, .52, .62), (2.7, .40, .66)], HAUL_GREY, (.12, .125, .13, 0), METAL)
        b.box(T(0, 0, .66), 1.55, 5.3, .10, METAL, (.105, .11, .12, 0), 1.6); b.block((-.12, 0, .775), (.05, 4.9, .012), PLASTER, (.75, .75, .70, 0))
        for i in range(8): b.block((.18, -2.2 + i * .6, .775), (.04, .30, .012), PLASTER, (.75, .55, .10, 0))
        b.block((.58, .15, 1.02), (.30, 1.0, .55), METAL, HAUL_GREY, .92); b.block((.58, 0, 1.42), (.24, .5, .28), METAL, HAUL_GREY); b.sweep([(.58, .2, 1.5), (.58, .2, 2.1)], [.04, .02], 5, METAL, BLACK); b.block((.42, .15, 1.05), (.03, .5, .3), PLASTER, team()); b.block((-.1, 2.35, .78), (.9, .35, .012), PLASTER, team())
        for x, y in ((-.48, 1.6), (-.48, .9), (.45, 1.7), (-.45, -1.5)):
            m = R(20); b.sweep([(x, y - .28, .86), (x, y, .87), (x, y + .30, .88)], [.03, .06, .02], 6, METAL, ARMOR_GREY); b.plate([(x - .30, y + .06, .87), (x + .30, y + .06, .87), (x + .05, y - .10, .87), (x - .05, y - .10, .87)], METAL, ARMOR_GREY)
    if kind == 'submarine':
        b.sweep([(0, -2.4, .04), (0, -2.15, .05), (0, -1.5, .06), (0, 1.2, .06), (0, 2.2, .08), (0, 2.5, .10)], [.06, .24, .36, .36, .16, .04], 11, METAL, (.075, .085, .10, 0)); b.block((0, -.35, .60), (.26, .80, .52), METAL, (.085, .095, .11, 0), .9)
        b.sweep([(0, -.4, .85), (0, -.4, 1.35)], [.03, .03], 5, METAL, BLACK); b.block((0, -.35, .68), (.275, .36, .20), PLASTER, team()); b.plate([(0, 2.05, .1), (0, 2.45, .1), (0, 2.45, .60), (0, 2.25, .60)], METAL, team())
        for y in (-1.5, 1.2): b.block((0, y, .41), (.30, .5, .04), METAL, ARMOR_GREY)
    if kind == 'work_boat':
        hull(b, [(-1.45, .05, .72), (-1.0, .32, .55), (0, .46, .44), (1.0, .38, .48), (1.3, .24, .58)], timber, decks, stripe=team()); mast(b, .05, .3, 2.0, [], LINEN); b.plate([(0, .12, .75), (0, 1.15, .85), (0, .95, 1.35), (0, .12, 1.85)], CLOTH, LINEN)
        b.block((0, -.62, .55), (.42, .36, .26), PLANKS, PALE_WOOD); b.block((.05, .72, .56), (.36, .32, .24), THATCH, (.55, .45, .28, 0))
        for i in (0,): person(b, (0, .38, .22), LINEN, LEATHER, team(), head='brim', hat=(.66, .48, .20, 0))
    if kind == 'transport':
        hull(b, [(-1.75, .42, .62), (-1.5, .58, .50), (0, .66, .42), (1.3, .60, .46), (1.7, .42, .62)], timber, decks, stripe=team()); oars(b, 4, .60, .34, .6)
        mast(b, .10, .3, 2.3, [(.95, 2.0, 1.35)], LINEN); b.block((0, -.32, 1.48), (.42, .02, .42), CLOTH, team())
        for x, y in ((-.25, -.95), (.25, -.80), (-.22, .85), (.24, .95)): person(b, (x, y, .20), LINEN, LEATHER, team(), head='helmet')
        b.block((0, 1.3, .52), (.5, .35, .3), PLANKS, PALE_WOOD)
    if kind == 'transport_modern':
        hull(b, [(-1.95, .10, .85), (-1.4, .50, .66), (0, .60, .58), (1.6, .52, .60), (1.9, .38, .64)], ARMOR_GREY, (.20, .17, .13, 0), METAL); b.block((0, 1.10, .92), (.80, .70, .75), METAL, (.60, .60, .57, 0), .94); b.block((0, .74, 1.14), (.66, .05, .14), PLASTER, (.03, .05, .07, 0))
        b.sweep([(0, 1.25, 1.2), (0, 1.28, 1.75)], [.15, .14], 9, METAL, team()); b.block((0, -.15, .68), (.75, .95, .28), CLOTH, OLIVE); b.block((0, -.95, .66), (.55, .4, .22), PLANKS, WOOD); b.sweep([(0, -1.45, .6), (0, -1.45, 1.4)], [.035, .02], 5, METAL, BLACK); b.plate([(0, -1.45, 1.4), (0, -1.0, 1.36), (0, -1.0, 1.12), (0, -1.45, 1.15)], CLOTH, team())
    return b

# ---------------------------------------------------------------- unique to nations

def two_handed(b, low, high):
    with b.part(ARM): b.sweep([low, high], [.028, .025], 5, PLANKS, WOOD)

def axe(b, x, y, z, size=.20, double=False):
    with b.part(ARM):
        for s in (-1, 1) if double else (-1,):
            p = [Vector((x, y + s * q * size, z + h * size)) for q, h in ((.15, -.25), (1.0, -.75), (1.15, 0), (1.0, .75), (.15, .25))]
            b.plate(p, METAL, IRON)

def unique_soldier(kind):
    b = Unit(500)
    if kind == 'legion':
        person(b, legs=SKIN, boots=LEATHER, top=IRON, skirt=team(), sleeves=team(), head='crest', hat=IRON, right=(-.42, -.32, 1.15), cape=team(.85))
        blade(b, (-.42, -.34, 1.15), (-.46, -.72, 1.86), .06); tall_shield(b, .28, -.30, 1.00, .62, 1.05, team(), GOLD)
    if kind == 'hoplite':
        person(b, legs=SKIN, boots=BRONZE, top=(.55, .36, .16, 0), skirt=team(), sleeves=SKIN, head='crest', right=(-.42, -.18, 1.20), cape=team(.8))
        spear(b, -.42, -.20, .10, 2.5); round_shield(b, .28, -.33, 1.08, .43, team(), BRONZE); b.block((.28, -.43, 1.10), (.30, .03, .07), PLASTER, second())
    if kind == 'immortal':
        person(b, robe=team(), top=team(), sleeves=second(), head='turban', hat=(.70, .48, .12, 0), right=(-.42, -.18, 1.20), belt=GOLD); spear(b, -.42, -.20, .10, 2.35, tip=GOLD); quiver(b)
        for x in (.18, .30, .42): b.block((x, -.34, .98), (.115, .05, .92), THATCH, (.52, .36, .17, 0))
        b.block((.30, -.375, .98), (.36, .02, .08), CLOTH, second())
    if kind == 'jaguar':
        person(b, legs=SKIN, boots=LEATHER, top=(.72, .40, .10, 0), skirt=team(), sleeves=SKIN, head='beast', right=(-.44, -.28, 1.30))
        with b.part(ARM):
            b.sweep([(-.44, -.20, 1.10), (-.47, -.56, 2.02)], [(.03, .03), (.035, .09)], 5, PLANKS, WOOD)
            for i in range(4): t = .35 + i * .2; b.block((-.44 - .03 * t, -.20 - .36 * t - .07, 1.10 + .92 * t + .03), (.02, .07, .10), PLASTER, BLACK); b.block((-.44 - .03 * t, -.20 - .36 * t + .07, 1.10 + .92 * t - .03), (.02, .07, .10), PLASTER, BLACK)
        round_shield(b, .36, -.30, 1.08, .33, team(), LEATHER)
        for i in range(4): b.sweep([(.21 + i * .10, -.33, .82), (.21 + i * .10, -.34, .52)], [(.035, .02), .01], 4, CLOTH, second())
        for x, z in ((-.12, 1.32), (.08, 1.22), (.13, 1.38), (-.04, 1.14), (-.17, 1.18)): b.block((x, -.185, z), (.06, .02, .06), CLOTH, BLACK)
    if kind == 'mohawk':
        person(b, legs=LEATHER, boots=LEATHER, top=SKIN, skirt=team(), sleeves=SKIN, head='mohawk', right=(-.44, -.30, 1.25), left=(.40, -.30, 1.12))
        two_handed(b, (-.44, -.20, .98), (-.47, -.56, 1.90)); axe(b, -.465, -.52, 1.80, .19); blade(b, (.40, -.30, 1.12), (.44, -.66, 1.42), .035); b.sweep([(-.20, -.14, 1.45), (0, -.20, 1.2), (.19, -.16, .98)], [(.04, .014)] * 3, 4, CLOTH, second())
    if kind == 'landsknecht':
        person(b, legs=second(), boots=BLACK, top=team(), skirt=team(), sleeves=second(), head='plumes', right=(-.34, -.26, 1.28), left=(-.22, -.34, .98))
        for s in (-1, 1): b.sweep([(s * .27, 0, 1.46), (s * .37, -.03, 1.36), (s * .40, -.06, 1.22)], [.10, .16, .09], 7, CLOTH, team()); b.sweep([(s * .13, 0, .86), (s * .15, 0, .70), (s * .15, 0, .54)], [.13, .18, .10], 7, CLOTH, of(team(), LEFT_LEG if s > 0 else RIGHT_LEG))
        spear(b, -.28, -.30, .05, 3.0, .15)
    if kind == 'samurai':
        person(b, legs=(.08, .08, .10, 0), boots=BLACK, top=team(), skirt=team(.85), sleeves=(.10, .10, .12, 0), head='kabuto', right=(-.30, -.40, 1.24), left=(-.20, -.42, 1.08), belt=second())
        for s in (-1, 1): b.block((s * .36, .0, 1.32), (.07, .28, .32), PLASTER, team(), 1.0, R(s * 14, 'Y'))
        for z in (1.10, 1.22, 1.34): b.block((0, -.18, z), (.40, .06, .035), PLASTER, second())
        blade(b, (-.27, -.42, 1.18), (-.60, -.66, 2.22), .06, (.55, .57, .60, 0), GOLD)
        b.sweep([(.08, .22, 1.0), (.08, .24, 2.62)], [.02, .018], 4, PLANKS, WOOD)
        with b.part(FLAG): b.plate([(.08, .24, 2.60), (.40, .24, 2.60), (.40, .24, 1.95), (.08, .24, 1.95)], CLOTH, team()); b.plate([(.17, .225, 2.38), (.31, .225, 2.38), (.31, .225, 2.20), (.17, .225, 2.20)], CLOTH, second()); b.plate([(.17, .255, 2.38), (.31, .255, 2.38), (.31, .255, 2.20), (.17, .255, 2.20)], CLOTH, second())
    if kind == 'berserker':
        person(b, legs=LEATHER, boots=DARK_LEATHER, top=SKIN, skirt=team(), sleeves=SKIN, head='beast', hat=(.11, .065, .035, 0), right=(-.38, -.36, 1.20), left=(-.06, -.42, 1.02))
        b.sweep([(.0, -.17, 1.60), (0, -.20, 1.42)], [(.10, .05), .02], 6, THATCH, (.42, .20, .06, 0)); two_handed(b, (.10, -.34, .72), (-.52, -.56, 2.05)); axe(b, -.50, -.55, 1.94, .26, True); round_shield(b, .10, .30, 1.15, .34, team(), IRON)
    if kind == 'chukonu':
        person(b, legs=(.12, .13, .17, 0), boots=BLACK, top=team(), skirt=team(.8), sleeves=team(), head='cone', right=(-.14, -.30, 1.26), left=(.10, -.52, 1.26), belt=second()); quiver(b)
        b.sweep([(-.05, -.18, 1.27), (-.02, -.80, 1.32)], [(.04, .05), (.035, .04)], 5, PLANKS, WOOD); b.block((-.03, -.50, 1.42), (.09, .38, .20), PLANKS, PALE_WOOD); b.sweep([(-.03, -.40, 1.50), (-.03, -.16, 1.60)], [.02, .02], 4, PLANKS, WOOD)
        b.sweep([(-.40, -.58, 1.31), (-.02, -.78, 1.32), (.36, -.58, 1.31)], [.015, .03, .015], 5, PLANKS, WOOD); b.sweep([(-.40, -.58, 1.31), (.36, -.58, 1.31)], [.007, .007], 3, PLASTER, LINEN, False)
    if kind == 'slinger':
        person(b, legs=SKIN, boots=LEATHER, top=team(), skirt=team(), sleeves=SKIN, head='cap', hat=second(), right=(-.44, -.20, 1.62), left=(.34, -.34, 1.12)); b.block((.22, .10, .90), (.22, .20, .26), CLOTH, LEATHER)
        with b.part(ARMS): b.sweep([(-.44, -.20, 1.62), (-.52, .02, 1.98), (-.50, .22, 2.18)], [.014, .012, .012], 4, CLOTH, LEATHER); b.sweep([(-.50, .18, 2.14), (-.50, .28, 2.22)], [.05, .05], 6, PLASTER, (.42, .41, .39, 0))
        b.plate([(-.20, -.20, 1.46), (.20, -.20, 1.46), (.24, -.24, .92), (-.24, -.24, .92)], CLOTH, second())
    if kind == 'musketeer':
        person(b, legs=(.10, .10, .13, 0), boots=DARK_LEATHER, top=team(), skirt=team(), sleeves=LINEN, head='brim', hat=BLACK, right=(-.22, -.30, 1.10), left=(.14, -.46, 1.28), both=True, cape=team(.8))
        gun(b, (-.22, -.30, 1.10), (.42, -.72, 1.72)); b.sweep([(.10, .05, 1.92), (.24, .18, 2.10), (.26, .36, 2.02)], [.03, .07, .02], 5, CLOTH, LINEN); b.block((0, -.205, 1.24), (.07, .02, .32), CLOTH, second()); b.block((0, -.205, 1.28), (.24, .02, .07), CLOTH, second())
    if kind == 'janissary':
        person(b, robe=team(), top=team(), sleeves=team(), head='bork', right=(-.22, -.30, 1.10), left=(.14, -.46, 1.28), belt=second(), both=True); gun(b, (-.22, -.30, 1.10), (.42, -.72, 1.72)); b.sweep([(.24, .0, .98), (.40, .14, .70), (.36, .30, .44)], [(.03, .05)] * 3, 4, CLOTH, LEATHER)
    if kind == 'tercio':
        person(b, legs=(.55, .40, .10, 0), boots=LEATHER, top=IRON, skirt=team(), sleeves=team(), head='morion', right=(-.22, -.30, 1.10), left=(.14, -.46, 1.28), belt=second(), both=True); gun(b, (-.22, -.30, 1.10), (.42, -.72, 1.72))
        b.sweep([(s * .20, -.13, 1.45) for s in (-1,)] + [(0, -.21, 1.2), (.19, -.17, .98)], [(.045, .014)] * 3, 4, CLOTH, second())
    if kind == 'minuteman':
        person(b, legs=LINEN, boots=BLACK, top=(.26, .16, .08, 0), skirt=(.26, .16, .08, 0), sleeves=LINEN, head='tricorne', hat=DARK_LEATHER, right=(-.22, -.30, 1.10), left=(.14, -.46, 1.28), both=True)
        gun(b, (-.22, -.30, 1.10), (.42, -.72, 1.72)); b.block((.02, -.19, 1.24), (.20, .05, .42), CLOTH, team()); b.sweep([(-.20, -.14, 1.45), (0, -.225, 1.2), (.19, -.17, .98)], [(.035, .012)] * 3, 4, CLOTH, LEATHER); b.block((.26, .02, .92), (.12, .22, .22), CLOTH, second())
    if kind == 'ski':
        white = (.66, .68, .70, 0)
        person(b, legs=white, boots=BLACK, top=white, skirt=white, sleeves=white, head='hood', hat=white, right=(-.20, -.30, 1.16), left=(.12, -.54, 1.24), both=True); gun(b, (-.20, -.30, 1.16), (.16, -1.02, 1.36)); b.block((0, .26, 1.25), (.36, .20, .44), CLOTH, team())
        for s in (-1, 1): b.sweep([(s * .15, .62, .03), (s * .15, -.70, .03), (s * .15, -.92, .14)], [(.055, .015)] * 3, 4, PLANKS, WOOD); b.sweep([(s * .20, .30, .95), (s * .10, .36, 2.0)], [.012, .012], 4, PLANKS, PALE_WOOD)
        b.sweep([(0, 0, 1.52), (0, 0, 1.62)], [(.17, .17), (.15, .15)], 8, CLOTH, team())
    if kind == 'foreign_legion':
        person(b, legs=(.52, .44, .28, 0), boots=BLACK, top=KHAKI, skirt=KHAKI, sleeves=KHAKI, head='kepi', right=(-.20, -.30, 1.16), left=(.12, -.54, 1.24), both=True, belt=team()); gun(b, (-.20, -.30, 1.16), (.16, -1.02, 1.36), True)
        b.block((0, .27, 1.25), (.40, .22, .48), CLOTH, team()); b.sweep([(0, 0, 1.52), (0, 0, 1.60)], [(.15, .15), (.13, .13)], 8, CLOTH, team())
    return b

def unique_rider(kind):
    b = Unit(600)
    seat = (0, .05, .62)
    hand = lambda x, y, z: (seat[0] + x, seat[1] + y, seat[2] + z)
    if kind == 'keshik':
        horse(b, 'bay', team(), tall=.94); person(b, seat, LEATHER, DARK_LEATHER, (.30, .20, .11, 0), team(), team(), 'fur', mounted=True, right=(-.16, -.26, 1.38), left=(.24, -.56, 1.34), belt=second()); bow(b, *hand(.24, -.60, 1.34), .55); quiver(b, hand(.10, .20, 1.24))
        b.sweep([hand(0, 0, 1.98), hand(0, 0, 2.12), hand(0, .04, 2.30)], [(.10, .10), .05, .01], 6, METAL, IRON); round_shield(b, .42, .10, 1.55, .24, team(), LEATHER)
        for z in (1.12, 1.22, 1.32): b.block(hand(0, -.185, z), (.36, .03, .05), PLASTER, second())
    if kind == 'conquistador':
        horse(b, 'bay', second()); person(b, seat, (.55, .10, .06, 0), LEATHER, IRON, team(), team(), 'morion', mounted=True, right=(-.44, -.24, 1.36), left=(.22, -.34, 1.10), belt=second(), cape=team(.8)); blade(b, hand(-.44, -.24, 1.36), hand(-.54, -.72, 2.20), .045, STEEL, GOLD)
        round_shield(b, .40, -.10, 1.66, .25, second(), IRON)
    if kind == 'cataphract':
        horse(b, 'black', None, (.36, .37, .38, 0)); person(b, seat, IRON, IRON, IRON, team(), IRON, 'crest', IRON, mounted=True, right=(-.42, -.20, 1.10), left=(.24, -.34, 1.10), cape=team()); spear(b, -.44, .55, 1.42, 2.60, 2.2, .032, IRON, WOOD)
        for s in (-1, 1):
            b.plate([(s * .345, .70, .74), (s * .345, -.62, .74), (s * .35, -.62, .62), (s * .35, .70, .62)], CLOTH, team())
        b.sweep([(0, .34, 1.13), (0, -.30, 1.13)], [(.29, .34), (.29, .34)], 9, CLOTH, team(), False); round_shield(b, .42, -.08, 1.66, .24, team(), GOLD)
    if kind == 'sipahi':
        horse(b, 'white', team()); person(b, seat, second(.8), LEATHER, team(), team(), team(), 'turban', mounted=True, right=(-.44, -.20, 1.16), left=(.22, -.34, 1.10), belt=GOLD); spear(b, -.44, .10, .95, 3.2, .8, tip=GOLD); round_shield(b, .40, -.10, 1.62, .27, team(), GOLD)
        b.sweep([hand(0, -.16, 1.92), hand(0, -.14, 2.20)], [(.04, .02), .01], 4, CLOTH, second())
    if kind == 'cossack':
        horse(b, 'bay', (.10, .08, .07, 0)); person(b, seat, (.07, .08, .14, 0), BLACK, team(), team(), team(), 'fur', BLACK, mounted=True, right=(-.46, -.22, 1.52), left=(.20, -.34, 1.10), belt=second()); blade(b, hand(-.46, -.22, 1.52), hand(-.56, -.66, 2.42), .05)
        b.sweep([hand(-.22, .22, .95), hand(.26, .24, 1.75)], [.024, .018], 5, METAL, BLACK)
        for s in (-1, 1): b.block(hand(s * .11, -.18, 1.34), (.12, .04, .06), METAL, STEEL)
    if kind == 'hussar':
        horse(b, 'white', team()); person(b, seat, second(.8), BLACK, team(), None, team(), 'shako', (.09, .06, .045, 0), mounted=True, right=(-.46, -.22, 1.52), left=(.20, -.34, 1.10), belt=GOLD); blade(b, hand(-.46, -.22, 1.52), hand(-.56, -.66, 2.42), .05)
        for z in (1.10, 1.20, 1.30, 1.40): b.block(hand(0, -.185, z), (.26, .03, .03), PLASTER, GOLD)
        b.plate([hand(.12, .16, 1.48), hand(.44, .06, 1.46), hand(.50, .16, .92), hand(.18, .28, .90)], CLOTH, second()); b.sweep([hand(.12, .14, 1.50), hand(.44, .04, 1.48)], [.05, .05], 5, THATCH, (.09, .06, .045, 0))
    if kind == 'mandekalu':
        horse(b, 'bay', None, team()); person(b, seat, LINEN, LEATHER, second(), second(), second(), 'turban', mounted=True, right=(-.42, -.24, 1.24), left=(.22, -.34, 1.10), belt=GOLD); spear(b, -.42, -.22, 1.05, 3.05, .55)
        for s in (-1, 1):
            for i in range(4): b.block((s * .325, -.48 + i * .36, .86), (.02, .15, .15), CLOTH, second(), 1.0, R(45, 'X'))
        round_shield(b, .40, -.10, 1.62, .27, LINEN, LEATHER)
    return b

def unique_machine(kind):
    b = Unit(700)
    if kind == 'panzer':
        paint = (.34, .29, .16, 0)
        for s in (-1, 1): tracks(b, s * .86, 3.2, .46, .70); b.block((s * .90, .05, .80), (.54, 3.0, .08), METAL, paint); b.block((s * 1.13, .10, .66), (.05, 2.5, .28), METAL, paint)
        b.box(T(0, .05, .40), 1.35, 2.95, .60, METAL, paint, 1.6, .97); b.block((0, -1.34, .82), (1.30, .30, .26), METAL, paint, .9)
        b.sweep([(0, .20, .98), (0, .20, 1.42)], [(.62, .80), (.52, .66)], 7, METAL, paint); b.block((0, .92, 1.20), (.66, .28, .34), METAL, paint); b.block((0, -.60, 1.20), (.62, .16, .32), METAL, paint)
        barrel(b, (0, -.62, 1.22), (0, -2.55, 1.28), .085, paint); b.sweep([(.24, .42, 1.40), (.24, .42, 1.56)], [.16, .15], 8, METAL, paint)
        for s in (-1, 1): b.block((s * .61, .30, 1.18), (.08, .44, .28), PLASTER, team())
        b.block((0, 1.10, 1.03), (.80, .50, .07), PLASTER, team()); b.block((-.45, -1.0, 1.02), (.10, .40, .05), PLANKS, WOOD)
    if kind == 'hwacha':
        for s in (-1, 1): b.wheel(s * .62, 0, .55); b.block((s * .32, .75, .55), (.09, 1.5, .10), PLANKS, WOOD)
        b.sweep([(-.66, 0, .55), (.66, 0, .55)], [.05, .05], 5, PLANKS, WOOD); b.block((0, .10, .80), (.80, .80, .14), PLANKS, WOOD)
        with b.part(BARREL):
            m = R(-28, 'X'); c = Vector((0, -.05, 1.22)); b.block(c, (1.05, .85, .62), PLANKS, PALE_WOOD, 1.0, m)
            for i in range(7):
                for j in range(4):
                    p = c + m @ Vector(((i - 3) * .14, -.40, (j - 1.5) * .14)); d = m @ Vector((0, -1, 0)); b.sweep([p, p + d * .20], [.022, .018], 4, PLANKS, BLACK, False); b.sweep([p + d * .20, p + d * .32], [.035, .003], 4, METAL, IRON, False)
            for s in (-1, 1): b.block(c + m @ Vector((s * .54, 0, 0)), (.04, .60, .40), PLASTER, team(), 1.0, m)
    if kind == 'ballista':
        for s in (-1, 1): b.wheel(s * .62, .25, .42); b.block((s * .36, .10, .62), (.12, 1.7, .14), PLANKS, WOOD); b.block((s * .30, -.30, 1.0), (.14, .16, .70), PLANKS, WOOD)
        b.block((0, -.30, 1.36), (.90, .22, .12), PLANKS, WOOD); b.block((0, -.30, .72), (.90, .22, .12), PLANKS, WOOD); b.block((0, .15, 1.04), (.16, 2.1, .12), PLANKS, PALE_WOOD)
        with b.part(BARREL): b.sweep([(0, .75, 1.13), (0, -1.15, 1.13)], [.03, .03], 5, PLANKS, WOOD); b.sweep([(0, -1.15, 1.13), (0, -1.45, 1.13)], [.07, .004], 4, METAL, IRON)
        for s in (-1, 1): b.sweep([(s * .30, -.30, 1.10), (s * .72, -.18, 1.12), (s * 1.02, .12, 1.12)], [.06, .05, .03], 5, PLANKS, WOOD); b.sweep([(s * 1.02, .12, 1.12), (0, .72, 1.13)], [.014, .014], 3, PLASTER, LINEN, False); b.sweep([(s * .30, -.30, .78), (s * .30, -.30, 1.32)], [.12, .12], 8, THATCH, (.55, .42, .24, 0))
        b.sweep([(-.40, 1.08, .92), (.40, 1.08, .92)], [.04, .04], 5, PLANKS, WOOD); b.block((0, -.42, 1.04), (.42, .03, .40), PLASTER, team())
    return b

def unique_ship(kind):
    b = Unit(800)
    timber, decks, pale = (.20, .105, .05, 0), (.42, .29, .16, 0), (.62, .50, .30, 0)
    if kind == 'ship_of_the_line':
        hull(b, [(-2.35, .05, 1.30), (-2.0, .34, 1.16), (-1.2, .62, .96), (0, .70, .88), (1.05, .66, .96), (1.10, .66, 1.32), (2.0, .54, 1.52), (2.25, .46, 1.62)], timber, decks, stripe=pale)
        b.sweep([(0, -2.2, 1.18), (0, -3.15, 1.78)], [.06, .025], 6, PLANKS, WOOD)
        for y0, y1 in ((-3.0, -1.35), (-2.6, -1.25)): b.plate([(0, y0, 1.66 if y0 < -2.8 else 1.44), (0, y1, 1.15), (0, y1 + .1, 2.5 if y0 < -2.8 else 2.1)], CLOTH, LINEN)
        for y, h in ((-1.15, 3.25), (.10, 3.65), (1.40, 3.0)): mast(b, y, .7, h, [(1.15, h * .52, 1.6), (h * .54, h * .75, 1.25), (h * .77, h * .92, .85)], LINEN)
        b.block((0, -.40, 1.55), (.50, .02, .46), CLOTH, team())
        for s in (-1, 1):
            for z, w in ((.34, .60), (.62, .66)):
                for i in range(8): y = -1.45 + i * .39; b.sweep([(s * (w - .08), y, z), (s * (w + .13), y, z + .01)], [.045, .04], 6, METAL, BLACK); b.block((s * (w + .015), y, z), (.03, .16, .15), PLASTER, second())
        b.block((0, 2.27, 1.22), (.78, .06, .58), PLASTER, GOLD)
        for x in (-.22, 0, .22): b.block((x, 2.31, 1.26), (.13, .02, .18), PLASTER, (.03, .05, .07, 0))
        with b.part(FLAG): b.plate([(0, 2.35, 2.35), (0, 3.0, 2.28), (0, 3.0, 1.80), (0, 2.35, 1.86)], CLOTH, team())
        b.sweep([(0, 2.3, 1.5), (0, 2.38, 2.40)], [.025, .02], 5, PLANKS, WOOD)
    if kind == 'quinquereme':
        hull(b, [(-2.75, .05, 1.05), (-2.25, .28, .80), (-1.3, .54, .62), (0, .62, .58), (1.3, .54, .66), (2.1, .32, 1.0), (2.45, .12, 1.45)], timber, decks, stripe=team())
        b.sweep([(0, -2.6, .02), (0, -3.25, .06)], [.13, .02], 6, METAL, BRONZE); b.sweep([(0, 2.4, 1.4), (0, 2.7, 1.9), (0, 2.4, 2.2)], [.09, .08, .02], 6, PLANKS, team()); oars(b, 10, .54, .42, .85); oars(b, 9, .56, .26, .62)
        mast(b, .15, .4, 2.75, [(1.1, 2.4, 1.8)], second()); b.block((0, -.28, 1.75), (.50, .02, .50), CLOTH, team()); mast(b, -1.75, .7, 1.9, [(1.15, 1.7, .8)], LINEN, flag=False)
        b.block((0, -1.05, .98), (.66, .60, .72), PLANKS, WOOD)
        for x in (-.26, 0, .26): b.block((x, -1.33, 1.42), (.14, .06, .16), PLANKS, WOOD); b.block((x, -.78, 1.42), (.14, .06, .16), PLANKS, WOOD)
    return b

MODELS = [(soldier, 'warrior spearman swordsman pikeman longswordsman archer longbowman crossbowman musketman rifleman infantry modern scout worker settler pilgrim scholar'),
          (rider, 'horseman knight horse_archer cavalry lancer general camel elephant chariot'),
          (machine, 'catapult trebuchet ram cannon artillery at_gun rocket_artillery gatling machine_gun tank modern_tank landship apc aa_gun sam robot helicopter rocket_part wagon'),
          (ship, 'galley dromon caravel privateer frigate turtle_ship ironclad destroyer battleship missile_cruiser carrier submarine work_boat transport transport_modern'),
          (unique_soldier, 'legion hoplite immortal jaguar mohawk landsknecht samurai berserker chukonu slinger musketeer janissary tercio minuteman ski foreign_legion'),
          (unique_rider, 'keshik conquistador cataphract sipahi cossack hussar mandekalu'),
          (unique_machine, 'panzer hwacha ballista'),
          (unique_ship, 'ship_of_the_line quinquereme')]

# People are giants compared to machines, but one has to recognize them
SIZES = {soldier: 1.38, rider: 1.2, machine: 1.0, ship: 1.42}
SIZES.update({unique_soldier: 1.38, unique_rider: 1.2, unique_machine: 1.0, unique_ship: 1.30})

if __name__ == '__main__':
    built = []
    for make, names in MODELS:
        for name in names.split():
            b = make(name)
            s = SCALE * SIZES[make]
            b.verts = [v * s for v in b.verts]
            b.occlude(.80, .07, 24)
            built.append((name + '_lod0', b))
    export('units', built)
