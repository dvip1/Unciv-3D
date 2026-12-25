#!/usr/bin/env python3
"""Draws the icon of the game and its banner (splash screen, About page).

Run from the root of the repository; needs Pillow and the font Noto Serif:
    python3 extraImages/make_branding.py
The name comes from AppInfo.kt, so run this again when that changes.
"""
import math
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
NAME = re.search(r'name = "(.*)"', (ROOT / "core/src/com/unciv/AppInfo.kt").read_text()).group(1)

# Those of the interface, see Hud3D.kt
GOLD, BRIGHT_GOLD, NAVY = (197, 165, 102), (240, 212, 140), (16, 28, 44)
SIZE = 1024  # Everything is drawn large and then scaled down


def hexagon(radius):
    center = SIZE / 2
    return [(center + radius * math.sin(math.radians(60 * i)), center - radius * math.cos(math.radians(60 * i))) for i in range(6)]


def vertical_gradient(size, top, bottom):
    column = Image.new("RGB", (1, size[1]))
    for y in range(size[1]):
        t = y / (size[1] - 1)
        column.putpixel((0, y), tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)))
    return column.resize(size)


def draw_icon():
    """A sun behind two mountains and a river, in a golden hexagon"""
    scene = vertical_gradient((SIZE, SIZE), (30, 58, 92), (112, 150, 172))
    draw = ImageDraw.Draw(scene)
    draw.ellipse((560, 215, 760, 415), fill=BRIGHT_GOLD)
    for x, top, half, light, dark in ((680, 400, 330, (122, 128, 138), (82, 88, 100)), (400, 250, 390, (150, 154, 160), (96, 102, 114))):
        base = top + half * 1.3
        draw.polygon([(x, top), (x - half, base), (x, base)], fill=light)
        draw.polygon([(x, top), (x + half, base), (x, base)], fill=dark)
        snow = 0.33
        left, right, y = x - half * snow, x + half * snow, top + half * 1.3 * snow
        draw.polygon([(x, top), (left, y), (x - half * 0.12, y - 32), (x, y + 24)], fill=(244, 244, 240))
        draw.polygon([(x, top), (right, y), (x + half * 0.12, y - 32), (x, y + 24)], fill=(204, 210, 218))
    draw.polygon([(0, 700), (300, 610), (620, 670), (SIZE, 600), (SIZE, SIZE), (0, SIZE)], fill=(96, 138, 66))
    draw.polygon([(0, 800), (420, 720), (SIZE, 770), (SIZE, SIZE), (0, SIZE)], fill=(74, 114, 54))
    draw.polygon([(540, 668), (590, 672), (520, 760), (680, 860), (640, SIZE), (380, SIZE), (460, 870), (420, 760)], fill=(62, 132, 158))

    mask = Image.new("L", (SIZE, SIZE))
    ImageDraw.Draw(mask).polygon(hexagon(440), fill=255)
    icon = Image.new("RGBA", (SIZE, SIZE))
    ring = ImageDraw.Draw(icon)
    ring.polygon(hexagon(508), fill=NAVY)
    ring.polygon(hexagon(494), fill=BRIGHT_GOLD)
    ring.polygon(hexagon(468), fill=GOLD)
    ring.polygon(hexagon(446), fill=NAVY)
    icon.paste(scene, mask=mask)
    return icon


def draw_banner(icon):
    """A city of the 3D map, with the name on the side"""
    width, height = 1440, 720
    # A picture made with the sandbox, see renderer-3d/README.md. Below the label of the city.
    picture = Image.open(ROOT / "docs/images/atmosphere.jpg").crop((80, 926, 780, 1276)).resize((width, height), Image.Resampling.LANCZOS).convert("RGB")
    shade = Image.new("L", (width, 1))
    for x in range(width):
        shade.putpixel((x, 0), round(225 * (1 - min(1, x / 1000)) ** 0.8))
    picture.paste(NAVY, mask=shade.resize((width, height)))

    font = ImageFont.truetype("/usr/share/fonts/google-noto-vf/NotoSerif[wght].ttf", 190)
    font.set_variation_by_name("SemiBold")
    position = (72, 480)
    shadow = Image.new("L", (width, height))
    ImageDraw.Draw(shadow).text((position[0] + 4, position[1] + 8), NAME, font=font, fill=230, anchor="ls")
    picture.paste((0, 0, 0), mask=shadow.filter(ImageFilter.GaussianBlur(12)))
    letters = Image.new("L", (width, height))
    ImageDraw.Draw(letters).text(position, NAME, font=font, fill=255, anchor="ls")
    picture.paste(vertical_gradient((width, height), BRIGHT_GOLD, GOLD), mask=letters)
    small = icon.resize((170, 170), Image.Resampling.LANCZOS)
    picture.paste(small, (72, 130), small)

    mask = Image.new("L", (width, height))
    ImageDraw.Draw(mask).rounded_rectangle((4, 4, width - 5, height - 5), 28, fill=255)
    banner = Image.new("RGBA", (width, height))
    banner.paste(picture, mask=mask)
    ImageDraw.Draw(banner).rounded_rectangle((4, 4, width - 5, height - 5), 28, outline=GOLD, width=6)
    return banner.resize((720, 360), Image.Resampling.LANCZOS)


icon = draw_icon()
icons = ROOT / "android/assets/ExtraImages/Icons"
for size in (32, 128):
    icon.resize((size, size), Image.Resampling.LANCZOS).save(icons / f"AppIcon{size}.png", optimize=True)
icon.resize((512, 512), Image.Resampling.LANCZOS).save(ROOT / "extraImages/Icons/AppIcon.png", optimize=True)
icon.resize((256, 256), Image.Resampling.LANCZOS).save(ROOT / "extraImages/Icons/AppIcon.ico", sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
draw_banner(icon).save(ROOT / "android/assets/ExtraImages/banner.png", optimize=True)
