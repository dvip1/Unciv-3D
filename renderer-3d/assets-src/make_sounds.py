"""
Makes the sounds of the 3D map in android/assets/sounds from recordings on freesound.org, all of them CC0 (see docs/Credits.md).

    python make_sounds.py <directory for downloads> [name...]

Needs numpy and ffmpeg. Missing recordings are downloaded (the high quality preview, no account needed).
Prints level, peak, length and, for loops, how well the end fits the beginning. Fails if any of them is out of bounds.
"""
import os, re, subprocess, sys, urllib.request
import numpy as np

RATE = 24000
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../android/assets/sounds")
RAW = sys.argv[1]
rng = np.random.default_rng(5)


def load(sound_id):
    path = os.path.join(RAW, f"{sound_id}.ogg")
    if not os.path.exists(path):
        page = urllib.request.urlopen(f"https://freesound.org/s/{sound_id}/").read().decode()
        assert "creativecommons.org/publicdomain/zero/1.0" in page, f"{sound_id} is not CC0"
        url = re.search(rf"https://cdn\.freesound\.org/previews/\d+/{sound_id}_\d+-lq\.ogg", page)[0].replace("-lq", "-hq")
        with open(path, "wb") as file: file.write(urllib.request.urlopen(url).read())
    data = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"], capture_output=True, check=True)
    return np.frombuffer(data.stdout, np.float32).astype(np.float64)


def cut(a, start, length): return a[int(start * RATE):int((start + length) * RATE)].copy()
def rms(a): return 20 * np.log10(np.sqrt(np.mean(a ** 2)) + 1e-9)
def gain(a, db): return a * 10 ** (db / 20)
def to_level(a, db): return gain(a, db - rms(a))


def band(a, low=0, high=RATE):
    """Smooth band pass, both edges falling to a half at the given frequency"""
    f = np.fft.rfftfreq(len(a), 1 / RATE)
    with np.errstate(divide="ignore"):
        shape = 1 / (1 + (low / np.maximum(f, 1e-3)) ** 4) / (1 + (f / high) ** 4)
    return np.fft.irfft(np.fft.rfft(a) * shape, len(a))


def fade(a, start, end):
    n, m = int(start * RATE), int(end * RATE)
    if n: a[:n] *= np.sin(np.linspace(0, np.pi / 2, n)) ** 2
    if m: a[-m:] *= np.cos(np.linspace(0, np.pi / 2, m)) ** 2
    return a


def level_curve(a, seconds):
    n = int(seconds * RATE)
    padded = np.pad(a ** 2, n, mode="reflect")
    window = np.hanning(n) / np.hanning(n).sum()
    size = 2 ** int(np.ceil(np.log2(len(padded) + n)))
    power = np.fft.irfft(np.fft.rfft(padded, size) * np.fft.rfft(window, size), size)[n + n // 2:][:len(a)]
    return 10 * np.log10(np.maximum(power, 0) + 1e-12)


def calm(a, seconds):
    """The part without voices nearby, handling noise and the like"""
    n = int(seconds * RATE)
    if len(a) <= n: return a
    curve = level_curve(a, 0.4)
    starts = range(int(0.5 * RATE), len(a) - n, RATE)
    best = min(starts, key=lambda s: np.percentile(curve[s:s + n:240], 99.5) - np.percentile(curve[s:s + n:240], 30))
    return a[best:best + n].copy()


def even(a, headroom):
    """Turns down whatever is louder than [headroom] above the usual"""
    curve = level_curve(a, 0.4)
    return gain(a, -np.maximum(0, curve - np.median(curve) - headroom) * 0.8)


def loop(a, seconds=4):
    """Blends the end into the beginning"""
    n = int(seconds * RATE)
    t = np.linspace(0, np.pi / 2, n)
    head = a[:n] * np.sin(t) + a[-n:] * np.cos(t)
    return np.concatenate([head, a[n:-n]])


def mix(length, *parts):
    """Parts are (sound, start in seconds, decibels)"""
    out = np.zeros(int(length * RATE))
    for a, start, db in parts:
        i = int(start * RATE)
        a = gain(a, db)[:max(0, len(out) - i)]
        out[i:i + len(a)] += a
    return out


def soft_limit(a, peak_db):
    peak = 10 ** (peak_db / 20)
    return np.tanh(a / peak) * peak


def hits(a, spacing=0.25, threshold=12):
    """Splits a recording into its single hits"""
    curve = level_curve(a, 0.02)
    floor = np.percentile(curve, 25)
    peaks = []
    for i in np.argsort(-curve[::120]) * 120:
        if curve[i] < max(floor + threshold, curve.max() - 14): break
        if all(abs(i - p) > spacing * RATE for p in peaks): peaks.append(i)
    return [fade(a[max(0, p - 700):p + int(spacing * RATE)].copy(), 0.01, spacing * 0.6) for p in sorted(peaks)]


# region ambience, played in loops at a low volume

def ambience(a, seconds, low=60, high=RATE, headroom=5, level=-30):
    return soft_limit(to_level(loop(even(band(calm(a, seconds + 4), low, high), headroom)), level), -6)


def wind(): return ambience(load(697217), 36, 70, 5000)
def forest(): return ambience(load(385280), 88, 250, headroom=7)
def jungle(): return ambience(load(583930), 70, 200, headroom=6)
def sea(): return ambience(load(578524), 82, 50, 9000, headroom=6)
def river(): return ambience(load(446019), 48, 120, 9000)
def town(): return ambience(load(849935), 76, 150, 5000)
def industry(): return ambience(load(393398), 62, 70, 4000)
def traffic(): return ambience(load(330427), 84, 50, 4000)

# endregion
# region movement, as long as it takes a unit to arrive plus some time to fade

def march():
    """Several people, thus never quite in step"""
    steps = [to_level(s, -20) for s in hits(band(load(530589), 80, 7000), 0.3)]
    parts = [(steps[rng.integers(len(steps))], 0.02 + beat * 0.27 + rng.uniform(0, 0.09), rng.uniform(-9, 0) - beat * 1.5)
             for beat in range(5) for _ in range(5)]
    return finish(mix(1.6, *parts), 0.01, 0.4, -27, -8)


def horses():
    a = band(load(159498), 90, 7000)
    return finish(mix(1.9, (cut(a, 3.0, 1.9), 0, 0), (cut(a, 5.3, 1.8), 0.11, -4)), 0.05, 0.8, -26, -8)


def wheels(): return finish(band(calm(cut(load(437078), 5, 42), 2), 70, 6000), 0.15, 0.8, -26, -8)
def engine(): return finish(band(cut(load(187676), 1, 2.2), 45, 5000), 0.2, 1.2, -25, -8)


def helicopter():
    a = load(573942)
    loudest = np.argmax(level_curve(a, 1)) / RATE
    return finish(band(cut(a, max(0, loudest - 1.1), 2.4), 50, 6000), 0.3, 1.2, -25, -8)


def sail():
    water = calm(band(load(360631), 80, 8000), 2.4)
    creak = calm(band(load(483355), 90, 3000), 1.6)
    return finish(mix(2.4, (to_level(water, -26), 0, 0), (fade(to_level(creak, -26), 0.3, 0.6), 0.2, -5)), 0.25, 1.1, -27, -9)


def oars():
    a = band(load(249707), 90, 8000)
    strokes = hits(a, 0.7)
    water = calm(band(load(360631), 80, 6000), 2.4)
    return finish(mix(2.4, (to_level(strokes[0], -22), 0.05, 0), (to_level(strokes[-1], -22), 1.0, -3), (to_level(water, -34), 0, 0)), 0.02, 0.9, -28, -9)


def steamer():
    water = calm(band(load(360631), 80, 8000), 2.6)
    return finish(mix(2.6, (to_level(cut(band(load(587171), 45, 3000), 1, 2.6), -26), 0, 0), (to_level(water, -26), 0, -3)), 0.25, 1.2, -26, -9)

# endregion
# region impacts

def finish(a, start, end, level, peak):
    a = fade(a, start, end)
    active = a[np.abs(a) > np.abs(a).max() * 0.02]
    a = gain(a, level - rms(active))
    return soft_limit(a, peak)


def arrows():
    single = cut(load(534956), 0.06, 0.6)
    thud = cut(load(205938), 0.0, 0.55)
    parts = [(to_level(single, -20), 0.02 + 0.13 * i + rng.uniform(0, .05), rng.uniform(-7, 0)) for i in range(5)]
    return finish(mix(1.3, *parts, (to_level(thud, -22), 0.1, -4)), 0, 0.4, -22, -4)


def blast():
    boom = cut(band(load(372086), 35, 5000), 0, 1.45)
    debris = cut(band(load(336023), 120, 8000), 0.7, 2.0)
    return finish(mix(2.4, (to_level(fade(boom, 0.002, 0.6), -16), 0, 0), (to_level(fade(debris, 0.1, 1.2), -24), 0.25, 0)), 0.002, 0.9, -20, -3)


def splash(): return finish(band(load(442773), 60, 9000), 0.01, 0.6, -22, -4)
def fall(): return finish(band(cut(load(504626), 0.3, 1.2), 50, 6000), 0.02, 0.4, -24, -5)

# endregion

def select():
    """A dull tock, softer than the usual click"""
    return finish(band(cut(load(534956), 0.08, 0.2), 120, 1300), 0.004, 0.14, -32, -16)


LOOPS = dict(ambienceWind=wind, ambienceForest=forest, ambienceJungle=jungle, ambienceSea=sea, ambienceRiver=river,
             ambienceTown=town, ambienceIndustry=industry, ambienceTraffic=traffic)
SOUNDS = dict(moveMarch=march, moveHorses=horses, moveWheels=wheels, moveEngine=engine, moveHelicopter=helicopter,
              moveSail=sail, moveOars=oars, moveSteamer=steamer,
              impactArrows=arrows, impactBlast=blast, impactSplash=splash, impactFall=fall, select=select)


def check(name, path, is_loop):
    a = np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "f32le", "-ac", "1", "-"], capture_output=True, check=True).stdout, np.float32)
    # A click is a jump larger than those between any other two samples nearby
    jump = abs(a[0] - a[-1]) / (max(np.abs(np.diff(a[-RATE // 2:])).max(), np.abs(np.diff(a[:RATE // 2])).max()) + 1e-9)
    seconds = [rms(a[i:i + RATE]) for i in range(0, max(1, len(a) - RATE + 1), RATE)]
    difference = seconds[0] - seconds[-1]
    ends = max(abs(a[:4]).max(), abs(a[-240:]).max())
    peak = 20 * np.log10(abs(a).max())
    print(f"{name:18} {len(a) / RATE:6.2f} s {rms(a):6.1f} dB, peak {peak:6.1f} dB, {os.path.getsize(path) // 1024:4} KB"
          + (f", seam: jump {jump:.2f}, level {difference:+.1f} dB" if is_loop else f", ends at {ends:.4f}"))
    assert peak < -1, "clipping"
    # No bigger change than between any other two seconds
    if is_loop: assert jump <= 1 and abs(difference) <= max(1, np.abs(np.diff(seconds)).max()), "bad loop"
    else: assert ends < 0.02, "clicks"


wanted = sys.argv[2:]
os.makedirs(RAW, exist_ok=True)
for name, make in {**LOOPS, **SOUNDS}.items():
    if wanted and name not in wanted: continue
    path = os.path.join(OUT, name + ".ogg")
    quality = "2" if name in LOOPS else "3"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis",
                    "-q:a", quality, path], input=make().astype(np.float32).tobytes(), check=True)
    check(name, path, name in LOOPS)
