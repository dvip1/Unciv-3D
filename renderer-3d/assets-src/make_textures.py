"""Builds resources/textures3d from downloaded Poly Haven maps (CC0). Usage: make_textures.py <download dir> [props]

Ground scans become *detail* maps: color relative to their own average, with large blotches removed so they tile invisibly.
The palette stays in terrain.frag. Needs numpy and Pillow.
"""
import math, os, random, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../resources/textures3d')
GROUND = ['grass_ground', 'withered_grass', 'aerial_beach_01', 'aerial_grass_rock', 'snow_02', 'rock_face_03', 'forrest_ground_01', 'sand_01']

def load(name, kind, size):
    image = Image.open(f'{SRC}/{name}.{kind}.jpg').convert('L' if kind == 'disp' else 'RGB').resize((size, size), Image.LANCZOS)
    return np.asarray(image, dtype=np.float32) / 255

def blur(a, sigma):
    """Wrapping gaussian via FFT"""
    n = a.shape[0]
    f = np.fft.fftfreq(n)
    g = np.exp(-2 * (math.pi * sigma) ** 2 * (f[:, None] ** 2 + f[None, :] ** 2))
    if a.ndim == 2: return np.fft.ifft2(np.fft.fft2(a) * g).real.astype(np.float32)
    return np.stack([blur(a[..., i], sigma) for i in range(a.shape[2])], -1)

def ground():
    size = 1024
    for i, name in enumerate(GROUND):
        color = load(name, 'diff', size) ** 2.2
        luma = color @ np.array([.2126, .7152, .0722], dtype=np.float32)
        flat = blur(color, size / 9) * 0.85 + color.mean((0, 1)) * 0.15
        ratio = color / np.maximum(flat, 1e-3)
        grey = (luma / np.maximum(blur(luma, size / 9), 1e-3))[..., None]
        ratio = np.clip(grey + (ratio - grey) * 0.55, 0, 2)  # keep some of the hue variation
        contrast = 0.24 / max(float(grey.std()), 1e-3)  # scans differ wildly in contrast
        ratio = 1 + (ratio - 1) * min(max(contrast, 0.5), 2.2)
        if name.startswith('snow'): ratio = np.maximum(ratio, 0.86)  # twigs poking out look like scribbles
        Image.fromarray((np.clip(ratio * 0.5, 0, 1) * 255).astype(np.uint8)).save(f'{OUT}/ground{i}_detail.jpg', quality=88)
        height = load(name, 'disp', size)
        height = height - blur(height, size / 6)
        height = 0.5 + height / (5 * max(float(height.std()), 1e-4))
        packed = load(name, 'nor', size)
        packed[..., 2] = np.clip(height, 0, 1)
        Image.fromarray((packed * 255).astype(np.uint8)).save(f'{OUT}/ground{i}_relief.jpg', quality=88)

CELL = 512

def leaf(draw, x, y, length, width, angle, color, vein):
    ca, sa = math.cos(angle), math.sin(angle)
    def at(u, v): return (x + u * ca - v * sa, y + u * sa + v * ca)
    side = [(t / 8 * length, math.sin(math.pi * (t / 8) ** 0.8) * width) for t in range(9)]
    draw.polygon([at(u, v) for u, v in side] + [at(u, -v) for u, v in reversed(side)], fill=color)
    draw.line([at(0, 0), at(length * .9, 0)], fill=vein, width=2)

def finish(image):
    """Extends colors under transparent pixels, so mipmaps do not get dark fringes"""
    a = np.asarray(image.resize((CELL, CELL), Image.LANCZOS), dtype=np.float32) / 255
    alpha = a[..., 3:]
    base = (a[..., :3] * alpha).sum((0, 1)) / max(alpha.sum(), 1)
    spread, weight = blur(a[..., :3] * alpha, 12), blur(alpha[..., 0], 12)[..., None]
    fill = (spread + base * 0.01) / (weight + 0.01)
    return np.dstack([a[..., :3] * alpha + fill * (1 - alpha), alpha[..., 0]])

def cluster(seed, count, length, width, spread, narrow=False):
    """Leaves radiating from a middle, dark ones first. Near white: tint comes from vertex colors."""
    rnd = random.Random(seed)
    image = Image.new('RGBA', (1024, 1024), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    for i in range(count):
        depth = i / count
        r = spread * math.sqrt(rnd.random())
        a = rnd.random() * 2 * math.pi
        x, y = 512 + r * math.cos(a), 512 + r * math.sin(a)
        shade = 125 + 65 * depth + rnd.uniform(-38, 34)
        warm = rnd.uniform(-12, 8)
        color = (int(min(shade + warm, 255)), int(min(shade + 8, 255)), int(max(shade * .82 - warm, 0)), 255)
        vein = tuple(int(min(c * 1.14, 255)) for c in color[:3]) + (255,)
        leaf(draw, x, y, length * rnd.uniform(.7, 1.15), width * rnd.uniform(.8, 1.15), a + rnd.uniform(-1.6, 1.6), color, vein)
    return finish(image)

def conifer():
    """A drooping branch, stem along the vertical axis starting at the top edge"""
    rnd = random.Random(5)
    image = Image.new('RGBA', (1024, 1024), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    for layer in range(3):
        for i in range(150):
            t = i / 150
            y = 20 + t * 900
            reach = (90 + 330 * math.sin(math.pi * min(t * .80 + .12, 1)) ** .8) * (1 - .22 * layer) * rnd.uniform(.72, 1.08)
            for side in (-1, 1):
                shade = 135 + 22 * layer + rnd.uniform(-30, 30)
                color = (int(shade * .92), int(shade), int(shade * .88), 255)
                bend = rnd.uniform(.35, .75)
                x1 = 512 + side * reach * rnd.uniform(.65, 1)
                draw.line([(512, y), ((512 + x1) / 2, y + reach * bend * .35), (x1, y + reach * bend)], fill=color, width=rnd.choice([6, 8, 10]))
    return finish(image)

def frond():
    rnd = random.Random(9)
    image = Image.new('RGBA', (1024, 1024), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    for i in range(70):
        t = i / 70
        y = 30 + t * 880
        reach = 60 + 380 * math.sin(math.pi * (t * .8 + .15)) ** .7
        for side in (-1, 1):
            shade = 135 + 70 * t + rnd.uniform(-25, 25)
            angle = math.pi / 2 - side * rnd.uniform(.85, 1.1)
            leaf(draw, 512, y, reach, 17, angle, (int(shade * .95), int(shade), int(shade * .75), 255), (int(shade * .8),) * 3 + (255,))
    draw.line([(512, 0), (512, 930)], fill=(150, 150, 110, 255), width=10)
    return finish(image)

def tuft():
    rnd = random.Random(3)
    image = Image.new('RGBA', (1024, 1024), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    for i in range(90):
        x = 512 + rnd.gauss(0, 150)
        lean, tall = (x - 512) * rnd.uniform(.3, 1.0), rnd.uniform(420, 940)
        shade = 110 + i + rnd.uniform(-20, 20)
        draw.polygon([(x - 13, 1023), (x + 13, 1023), (x + lean * .4 + 7, 1023 - tall * .6), (x + lean, 1023 - tall), (x + lean * .4 - 7, 1023 - tall * .6)],
                     fill=(int(shade), int(shade), int(shade * .7), 255))
    return finish(image)

def surface(name, saturation=1.0, brightness=0.62, crop=1.0):
    """Tileable material as a near white multiplier; vertex colors bring the tint"""
    a = load(name, 'diff', int(CELL / crop))[:CELL, :CELL]
    grey = a.mean(-1, keepdims=True)
    a = grey + (a / np.maximum(a.mean((0, 1)), 1e-3) * a.mean() - grey) * saturation
    return np.dstack([np.clip(a * brightness / a.mean(), 0, 1), np.ones((CELL, CELL))])

def patch(name):
    """Ground disc fading out irregularly towards the rim"""
    a = surface(name, .8)
    y, x = np.mgrid[0:CELL, 0:CELL] / CELL * 2 - 1
    noise = blur(np.random.default_rng(4).standard_normal((CELL, CELL)).astype(np.float32), 14)
    r = np.hypot(x, y) + noise / noise.std() * .05
    a[..., 3] = np.clip((.93 - r) / .22, 0, 1)
    return a

def strip(kind):
    """Roads and rails, running along v, with ragged transparent verges"""
    rng = np.random.default_rng(8)
    a = surface('dry_ground_rocks' if kind == 'rail' else 'brown_mud_dry', .5, .60)
    u = np.abs(np.arange(CELL) / CELL * 2 - 1)[None, :]
    ragged = blur(rng.standard_normal((CELL, CELL)).astype(np.float32), 9)
    ragged = ragged / ragged.std() * .05
    if kind == 'road':
        rut = np.exp(-((u - .34 + ragged * .4) / .11) ** 2)
        a[..., :3] *= (1 - .22 * rut)[..., None]
        a[..., :3] *= (1 + .16 * np.exp(-(u / .16) ** 2))[..., None]
    else:
        v = np.arange(CELL) / CELL
        sleeper = ((v * 7) % 1 < .42)[:, None] & (u < .60)
        a[..., :3] = np.where(sleeper[..., None], np.array([.34, .25, .18]) * (.8 + .4 * surface('brown_planks_03', .5)[..., :1]), a[..., :3])
        rail = np.abs(u - .38) < .045
        a[..., :3] = np.where(np.broadcast_to(rail[..., None], (CELL, CELL, 1)), np.array([.62, .62, .64]), a[..., :3])
    a[..., 3] = np.clip((.80 + ragged * 1.6 - u) / .45, 0, 1)
    return a

def crops(kind):
    """Rows along v"""
    rng = np.random.default_rng({'wheat': 1, 'green': 2, 'soil': 3}[kind])
    x = np.arange(CELL) / CELL
    rows = {'wheat': 16, 'green': 8, 'soil': 12}[kind]
    grain = rng.standard_normal((CELL, CELL)).astype(np.float32)
    grain = np.stack([blur(grain, 1.2) for _ in range(1)], 0)[0]
    grain /= grain.std()
    clumps = blur(rng.standard_normal((CELL, CELL)).astype(np.float32), 5); clumps /= clumps.std()
    wave = .5 + .5 * np.cos(2 * math.pi * rows * x[None, :] + clumps * .35)
    soil = surface('brown_mud_dry', .5, .5)[..., :3]
    if kind == 'soil': c = soil * (.84 + .28 * wave)[..., None]
    else:
        plant = np.clip((wave - (.10 if kind == 'wheat' else .30) + clumps * .12) * 3, 0, 1)[..., None]
        leaf = (.62 + .20 * wave + .09 * grain)[..., None] * np.array([1.0, 1.0, .86])
        c = soil * .80 * (1 - plant) + leaf * plant
    return np.dstack([np.clip(c, 0, 1), np.ones((CELL, CELL))])

def metal():
    a = surface('white_plaster_02', .2, .60)
    x = np.arange(CELL) / CELL
    seam = (np.abs((x * 4) % 1 - .5) > .47)
    a[:, seam, :3] *= .72
    a[seam, :, :3] *= .72
    return a

def cloth():
    rng = np.random.default_rng(6)
    y, x = np.mgrid[0:CELL, 0:CELL] / CELL
    folds = blur(rng.standard_normal((CELL, CELL)).astype(np.float32), 24)
    folds /= folds.std()
    c = .70 + .06 * folds + .025 * np.sin(x * 2 * math.pi * 90) + .025 * np.sin(y * 2 * math.pi * 90)
    return np.dstack([np.clip(c, 0, 1)] * 3 + [np.ones((CELL, CELL))])

def props():
    white = np.ones((CELL, CELL, 4))
    cells = [
        cluster(1, 620, 92, 27, 420), cluster(2, 330, 150, 42, 380), conifer(), frond(),
        surface('bark_brown_02', .25), surface('white_plaster_02', .8, .78), surface('clay_roof_tiles_02', .5, .66), surface('stone_wall', .5, .64),
        surface('brown_planks_03', .5, .62), surface('thatch_roof_angled', .5, .64), patch('brown_mud_dry'), surface('cobblestone_floor_04', .5, .62),
        surface('rustic_stone_wall_02', .5, .64), surface('rock_face_03', .4, .64), tuft(), white,
        strip('road'), strip('rail'), crops('wheat'), crops('green'), crops('soil'), metal(), cloth(), surface('snow_field_aerial', .4, .72),
    ]
    rows = [np.concatenate(cells[i:i + 4], 1) for i in range(0, len(cells), 4)]
    Image.fromarray((np.clip(np.concatenate(rows, 0), 0, 1) * 255).astype(np.uint8), 'RGBA').save(f'{OUT}/props.png', optimize=True)

if 'props' not in sys.argv: ground()
props()
