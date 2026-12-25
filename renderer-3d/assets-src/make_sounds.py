"""
Makes the sounds of the 3D map in android/assets/sounds from recordings on freesound.org, all of them CC0 (see docs/Credits.md).

    python make_sounds.py <directory for downloads> [name...]

Needs numpy and ffmpeg. Missing recordings are downloaded (the high quality preview, no account needed).
Prints level, peak, length and, for loops, how well the end fits the beginning. Fails if any of them is out of bounds.
"""
import os, re, subprocess, sys, urllib.request
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../android/assets/sounds")
RAW = sys.argv[1]


def load(sound_id):
    path = os.path.join(RAW, f"{sound_id}.ogg")
    if not os.path.exists(path):
        page = urllib.request.urlopen(f"https://freesound.org/s/{sound_id}/").read().decode()
        assert "creativecommons.org/publicdomain/zero/1.0" in page, f"{sound_id} is not CC0"
        url = re.search(rf"https://cdn\.freesound\.org/previews/\d+/{sound_id}_\d+-lq\.ogg", page)[0].replace("-lq", "-hq")
        with open(path, "wb") as file: file.write(urllib.request.urlopen(url).read())
    return decode(path)


def decode(path):
    """One column per channel. Recordings stay as they are otherwise: narrow filters and mono made them sound artificial."""
    channels = int(subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=channels", "-of", "csv=p=0", path],
                                  capture_output=True, check=True, text=True).stdout.strip().strip(","))
    data = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-ar", str(RATE), "-f", "f32le", "-"], capture_output=True, check=True)
    return np.frombuffer(data.stdout, np.float32).astype(np.float64).reshape(-1, channels)


def cut(a, start, length): return a[int(start * RATE):int((start + length) * RATE)].copy()
def rms(a): return 20 * np.log10(np.sqrt(np.mean(a ** 2)) + 1e-9)
def gain(a, db): return a * 10 ** (db / 20)
def to_level(a, db): return gain(a, db - rms(a))


def low_cut(a, low):
    """Takes out rumble and nothing else"""
    f = np.fft.rfftfreq(len(a), 1 / RATE)
    shape = 1 / (1 + (low / np.maximum(f, 1e-3)) ** 4)
    return np.fft.irfft(np.fft.rfft(a, axis=0) * shape[:, None], len(a), axis=0)


def fade(a, start, end):
    n, m = int(start * RATE), int(end * RATE)
    if n: a[:n] *= np.sin(np.linspace(0, np.pi / 2, n))[:, None] ** 2
    if m: a[-m:] *= np.cos(np.linspace(0, np.pi / 2, m))[:, None] ** 2
    return a


def level_curve(a, seconds):
    a = a.mean(axis=1)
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
    return gain(a, (-np.maximum(0, curve - np.median(curve) - headroom) * 0.8)[:, None])


def loop(a, seconds=4):
    """Blends the end into the beginning"""
    n = int(seconds * RATE)
    t = np.linspace(0, np.pi / 2, n)[:, None]
    head = a[:n] * np.sin(t) + a[-n:] * np.cos(t)
    return np.concatenate([head, a[n:-n]])


def soft_limit(a, peak_db):
    peak = 10 ** (peak_db / 20)
    return np.tanh(a / peak) * peak


def onset(a, start):
    """Seconds at which the next sudden sound after [start] begins"""
    curve = level_curve(a, 0.01)[int(start * RATE):int((start + 2) * RATE)]
    return start + np.argmax(curve > curve.max() - 12) / RATE


# region ambience, played in loops at a low volume

def ambience(a, seconds, low=50, headroom=7, level=-30):
    return soft_limit(to_level(loop(even(low_cut(calm(a, seconds + 4), low), headroom)), level), -6)


def wind(): return ambience(load(697217), 36)
def forest(): return ambience(load(385280), 88, 150, headroom=9)
def jungle(): return ambience(load(583930), 70, 120, headroom=8)
def sea(): return ambience(load(578524), 82, headroom=8)
def river(): return ambience(load(446019), 48, 80)
def town(): return ambience(load(849935), 76, 100)
def industry(): return ambience(load(393398), 62)
def traffic(): return ambience(load(330427), 84)

# endregion
# region movement, as long as it takes a unit to arrive plus some time to fade. Several takes, so the same one is not heard again and again.

def finish(a, start, end, level, peak):
    a = fade(a, start, end)
    active = a[np.abs(a) > np.abs(a).max() * 0.02]
    return soft_limit(gain(a, level - rms(active)), peak)


def march(start): return finish(cut(low_cut(load(480656), 60), start, 2.0), 0.08, 0.9, -28, -8)
def horses(start): return finish(cut(low_cut(load(479737), 60), start, 2.0), 0.08, 0.9, -27, -8)
def wheels(start): return finish(cut(low_cut(load(437078), 60), start, 2.2), 0.12, 0.9, -27, -8)
def engine(): return finish(cut(low_cut(load(187676), 40), 1, 2.4), 0.2, 1.3, -26, -8)


def helicopter():
    a = low_cut(load(573942), 40)
    loudest = np.argmax(level_curve(a, 1)) / RATE
    return finish(cut(a, max(0, loudest - 1.1), 2.6), 0.3, 1.4, -26, -8)


def sail(start): return finish(cut(low_cut(load(360631), 60), start, 2.6), 0.25, 1.2, -28, -9)
def oars(start): return finish(cut(low_cut(load(249707), 60), start, 2.6), 0.15, 1.0, -28, -9)
def steamer(): return finish(cut(low_cut(load(587171), 40), 1, 2.8), 0.25, 1.3, -27, -9)

# endregion
# region impacts, each a single recording from beginning to end

def arrows(): return finish(cut(load(534956), 0.06, 1.4), 0.001, 0.5, -24, -4)


def blast(start):
    a = low_cut(load(483295), 30)
    return finish(cut(a, max(0, onset(a, start) - 0.01), 2.8), 0.003, 1.6, -21, -3)


def splash(): return finish(low_cut(load(442773), 40), 0.01, 0.6, -23, -4)
def fall(): return finish(low_cut(cut(load(504626), 0.3, 1.3), 40), 0.02, 0.5, -25, -5)

# endregion

LOOPS = dict(ambienceWind=wind, ambienceForest=forest, ambienceJungle=jungle, ambienceSea=sea, ambienceRiver=river,
             ambienceTown=town, ambienceIndustry=industry, ambienceTraffic=traffic)
# Those with numbers are chosen from at random, see Soundscape.TAKES
SOUNDS = dict(moveMarch1=lambda: march(6), moveMarch2=lambda: march(15), moveMarch3=lambda: march(24),
              moveHorses1=lambda: horses(8.2), moveHorses2=lambda: horses(10.4), moveHorses3=lambda: horses(12.4),
              moveWheels1=lambda: wheels(10), moveWheels2=lambda: wheels(22), moveWheels3=lambda: wheels(34),
              moveEngine=engine, moveHelicopter=helicopter, moveSail1=lambda: sail(20), moveSail2=lambda: sail(48),
              moveOars1=lambda: oars(8), moveOars2=lambda: oars(20), moveSteamer=steamer,
              impactArrows=arrows, impactBlast1=lambda: blast(3.6), impactBlast2=lambda: blast(12), impactBlast3=lambda: blast(19.6),
              impactSplash=splash, impactFall=fall)


def check(name, path, is_loop):
    channels = decode(path)
    a = channels[:, 0]
    # A click is a jump larger than those between any other two samples nearby
    jump = abs(a[0] - a[-1]) / (max(np.abs(np.diff(a[-RATE // 2:])).max(), np.abs(np.diff(a[:RATE // 2])).max()) + 1e-9)
    seconds = [rms(a[i:i + RATE]) for i in range(0, max(1, len(a) - RATE + 1), RATE)]
    difference = seconds[0] - seconds[-1]
    ends = max(abs(a[:4]).max(), abs(a[-240:]).max())
    peak = 20 * np.log10(abs(a).max())
    print(f"{name:18} {len(a) / RATE:6.2f} s {rms(a):6.1f} dB, peak {peak:6.1f} dB, {channels.shape[1]} ch, {os.path.getsize(path) // 1024:4} KB"
          + (f", seam: jump {jump:.2f}, level {difference:+.1f} dB" if is_loop else f", ends at {ends:.4f}"))
    assert peak < -1, "clipping"
    # No bigger change than between any other two seconds
    if is_loop: assert jump <= 1 and abs(difference) <= max(1, np.abs(np.diff(seconds)).max()), "bad loop"
    else: assert ends < 0.03, "clicks"


wanted = sys.argv[2:]
os.makedirs(RAW, exist_ok=True)
for name, make in {**LOOPS, **SOUNDS}.items():
    if wanted and name not in wanted: continue
    path = os.path.join(OUT, name + ".ogg")
    quality = "4" if name in LOOPS else "5"
    sound = make()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", str(sound.shape[1]), "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis",
                    "-q:a", quality, path], input=sound.astype(np.float32).tobytes(), check=True)
    check(name, path, name in LOOPS)
