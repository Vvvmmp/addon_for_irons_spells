"""Generates the Hollow Vessel crack overlay: a 64x64 player-skin-layout texture of glowing sculk cracks."""
import os, random, sys
from PIL import Image

OUT = sys.argv[1]  # .../assets/irons_addon
CORE, EDGE, DEEP = (63, 227, 232, 255), (27, 138, 146, 220), (10, 40, 48, 170)

def crack(img, r, x, y, length):
    dx, dy = r.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
    for _ in range(length):
        if not (0 <= x < 64 and 0 <= y < 64):
            return
        img.putpixel((x, y), CORE)
        for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if 0 <= nx < 64 and 0 <= ny < 64 and img.getpixel((nx, ny))[3] == 0:
                img.putpixel((nx, ny), DEEP if r.random() < 0.5 else EDGE)
        if r.random() < 0.35:
            dx, dy = r.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
        if r.random() < 0.08:
            crack(img, r, x, y, length // 2)
        x, y = x + dx, y + dy

img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
r = random.Random(1337)
for _ in range(26):
    crack(img, r, r.randrange(64), r.randrange(64), r.randint(5, 12))
path = os.path.join(OUT, 'textures/entity/hollow_vessel_cracks.png')
os.makedirs(os.path.dirname(path), exist_ok=True)
img.save(path)
print('wrote', path)
