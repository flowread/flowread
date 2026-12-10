# -*- coding: utf-8 -*-
"""Downscale device screenshots / promo stills for the README."""
import os
from PIL import Image

SRC = "promo/readme_raw"
OUT = "docs/images"
os.makedirs(OUT, exist_ok=True)

SHOTS = [
    ("list.png", "home-list.jpg", 480),
    ("calendar.png", "home-calendar.jpg", 480),
    ("stats.png", "stats.jpg", 480),
    ("speak.png", "reader-speak.jpg", 480),
    ("listen.png", "reader-listen.jpg", 480),
    ("import.png", "import.jpg", 480),
    ("settings.png", "settings.jpg", 480),
    ("remote-settings.png", "remote-settings.jpg", 480),
    ("multi-select.png", "home-multi-select.jpg", 480),
    ("../raw/score.jpg", "score.jpg", 480),
    ("../raw/done.jpg", "done.jpg", 480),
]

for src, dst, width in SHOTS:
    path = os.path.join(SRC, src)
    im = Image.open(path).convert("RGB")
    h = round(im.height * width / im.width)
    im = im.resize((width, h), Image.LANCZOS)
    im.save(os.path.join(OUT, dst), quality=87, optimize=True, progressive=True)
    print(dst, im.size)

STILLS = [
    ("promo/build/f_2.9.jpg", "promo-intro.jpg", 360),
    ("promo/build/f_16.5.jpg", "promo-score.jpg", 360),
    ("promo/build/f_27.8.jpg", "promo-calendar.jpg", 360),
]

for src, dst, width in STILLS:
    im = Image.open(src).convert("RGB")
    h = round(im.height * width / im.width)
    im = im.resize((width, h), Image.LANCZOS)
    im.save(os.path.join(OUT, dst), quality=88, optimize=True, progressive=True)
    print(dst, im.size)

# cropped sentence + score card, used in the scoring section
im = Image.open("promo/raw/score.jpg").convert("RGB")
im = im.crop((40, 500, 1040, 1510))
h = round(im.height * 520 / im.width)
im.resize((520, h), Image.LANCZOS).save(
    os.path.join(OUT, "score-detail.jpg"), quality=88, optimize=True, progressive=True
)
print("score-detail.jpg", (520, h))

# hero = intro still at slightly larger size
im = Image.open("promo/build/f_2.9.jpg").convert("RGB")
h = round(im.height * 420 / im.width)
im.resize((420, h), Image.LANCZOS).save(
    os.path.join(OUT, "hero.jpg"), quality=88, optimize=True, progressive=True
)
print("hero.jpg", (420, h))
