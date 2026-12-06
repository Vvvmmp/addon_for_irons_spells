"""Generates the Deep Burrow screen vignette: a dark edge with sculk-cyan veins creeping in, clear in the middle."""
import math, os, random, sys
from PIL import Image

OUT = sys.argv[1]  # .../assets/irons_addon
W, H = 256, 256
DARK = (3, 8, 12)
VEIN = (41, 223, 235)

img = Image.new('RGBA', (W, H), (0, 0, 0, 0))
px = img.load()
for y in range(H):
    for x in range(W):
        dx, dy = (x - W / 2) / (W / 2), (y - H / 2) / (H / 2)
        d = math.sqrt(dx * dx + dy * dy)
        a = min(1.0, max(0.0, (d - 0.55) / 0.6)) ** 1.6
        px[x, y] = (*DARK, int(235 * a))

r = random.Random(4242)
def vein(x, y, angle, length):
    for _ in range(length):
        ix, iy = int(x), int(y)
        if not (0 <= ix < W and 0 <= iy < H):
            return
        d = math.hypot((ix - W / 2) / (W / 2), (iy - H / 2) / (H / 2))
        if d < 0.62:
            return
        alpha = int(255 * min(1.0, (d - 0.62) / 0.35))
        px[ix, iy] = (*VEIN, max(px[ix, iy][3], alpha))
        angle += r.uniform(-0.5, 0.5)
        x, y = x + math.cos(angle), y + math.sin(angle)
        if r.random() < 0.04:
            vein(x, y, angle + r.choice((-1, 1)) * 0.8, length // 2)

for _ in range(36):
    t = r.uniform(0, 2 * math.pi)
    sx, sy = W / 2 + math.cos(t) * W * 0.72, H / 2 + math.sin(t) * H * 0.72
    sx, sy = min(W - 1, max(0, sx)), min(H - 1, max(0, sy))
    vein(sx, sy, t + math.pi + r.uniform(-0.4, 0.4), r.randint(25, 60))

path = os.path.join(OUT, 'textures/misc/burrow_vignette.png')
os.makedirs(os.path.dirname(path), exist_ok=True)
img.save(path)
print('wrote', path)
