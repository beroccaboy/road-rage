"""Turns the icon layers from IconRender into Android launcher icons and the splash logo.

Usage: python3 tools/icons/make_icons.py build/icons res
"""
import os, sys
from PIL import Image, ImageDraw

src, res = sys.argv[1], sys.argv[2]
bg = Image.open(os.path.join(src, 'background.png')).convert('RGBA')
fg = Image.open(os.path.join(src, 'foreground.png')).convert('RGBA')
full = Image.alpha_composite(bg, fg)

ADAPTIVE = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}
LEGACY = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}

# The legacy icon shows the middle 72 of the 108 dp art, as a launcher would, on a rounded square.
crop = full.crop((432 * 18 // 108, 432 * 18 // 108, 432 * 90 // 108, 432 * 90 // 108))
for d, px in ADAPTIVE.items():
    out = os.path.join(res, 'mipmap-' + d)
    os.makedirs(out, exist_ok=True)
    bg.resize((px, px), Image.LANCZOS).save(os.path.join(out, 'ic_launcher_background.png'), optimize=True)
    fg.resize((px, px), Image.LANCZOS).save(os.path.join(out, 'ic_launcher_foreground.png'), optimize=True)
    lp = LEGACY[d]
    big = crop.resize((lp * 4, lp * 4), Image.LANCZOS)
    mask = Image.new('L', big.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, big.size[0] - 1, big.size[1] - 1), radius=big.size[0] * 0.22, fill=255)
    big.putalpha(mask)
    big.resize((lp, lp), Image.LANCZOS).save(os.path.join(out, 'ic_launcher.png'), optimize=True)

# Splash logo: the round icon, 160 dp across, at xxhdpi (Android scales it for other screens).
os.makedirs(os.path.join(res, 'drawable-xxhdpi'), exist_ok=True)
size = 480
logo = crop.resize((size * 2, size * 2), Image.LANCZOS)
mask = Image.new('L', logo.size, 0)
ImageDraw.Draw(mask).ellipse((0, 0, logo.size[0] - 1, logo.size[1] - 1), fill=255)
logo.putalpha(mask)
logo.resize((size, size), Image.LANCZOS).save(os.path.join(res, 'drawable-xxhdpi', 'splash_logo.png'), optimize=True)
print('icons written')
