"""Generates the Deepbound armor: GeckoLib geo model, texture, glow texture and idle animation."""
import json, random, sys, os
from PIL import Image

OUT = sys.argv[1]  # .../assets/irons_addon

def hx(h, a=255):
    h = h.lstrip('#'); return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (a,)
T = (0, 0, 0, 0)
BONE = [hx(c) for c in ('#f0e4c4', '#dccb9e', '#c2ab7c', '#97805a', '#665538')]
CL = [hx(c) for c in ('#1b2225', '#222b2f', '#283338')]
SMOKE = [hx(c) for c in ('#3d4146', '#565b61', '#757a80')]
VOID = hx('#0a0f11'); LEATHER = hx('#2b2623'); LEATHER2 = hx('#3a332e')
WRAP = [hx(c) for c in ('#262b2e', '#30363a', '#3b4246')]; STRAP = hx('#5a6066')
SOUL = hx('#3fe3e8'); SOUL_D = hx('#1b8a92')

def fill(w, h, c): return [[c] * w for _ in range(h)]
def cloth(w, h, seed=0):
    r = random.Random(seed)
    return [[CL[(u * 2 + (v // 4) + r.choice((0, 0, 0, 1))) % 3] for u in range(w)] for v in range(h)]

def ragged(px, top_rows, seed, lo, hi, fade=2):
    """Cut a jagged hem: each column ends somewhere in [lo, hi]; the last rows fade into shroud smoke."""
    r = random.Random(seed)
    h = len(px); w = len(px[0])
    for u in range(w):
        end = r.randint(lo, hi)
        for v in range(top_rows, h):
            if v > end: px[v][u] = T
            elif v == end: px[v][u] = SMOKE[1]
            elif v >= end - fade + 1: px[v][u] = SMOKE[0]
    return px

# ---------------------------------------------------------------- model description
# cube: bone, origin, size, inflate, faces {face: (pixels, glow_pixels or None)}
CUBES = []
def cube(bone, origin, size, inflate=0.0, **faces):
    CUBES.append(dict(bone=bone, origin=origin, size=size, inflate=inflate, faces=faces))

def plain(w, h, c): return (fill(w, h, c), None)

# ---- mask: a full-face cracked bone mask; dark sockets with a sculk glow, teal cracks between the plates, a dark strap
CRACK = hx('#4a3f30'); VEIN = hx('#1d6a72')
K = {'0': BONE[0], '1': BONE[1], '2': BONE[2], '3': BONE[3], '4': BONE[4], 'o': VOID, 'c': SOUL, 'd': SOUL_D, 't': VEIN, 'x': CRACK}
MASK = ["31000t13",
        "200t0012",
        "2oo1too2",
        "3oc10co3",
        "21t0012t",
        "310oo0t3",
        "2t1221d2",
        "43x33x34"]
mpx = [[K[ch] for ch in row] for row in MASK]
mgl = [[SOUL if ch == 'c' else SOUL_D if ch in 'dt' else T for ch in row] for row in MASK]
cube('armorHead', [-4, 24, -4.8], [8, 8, 0.6], 0,
     north=(mpx, mgl), south=plain(8, 8, BONE[4]), east=plain(1, 8, BONE[3]), west=plain(1, 8, BONE[3]),
     up=plain(8, 1, BONE[2]), down=plain(8, 1, BONE[4]))
brow = [[BONE[3], BONE[1], BONE[0], VEIN, BONE[0], BONE[0], BONE[1], BONE[3]]]
cube('armorHead', [-4, 30, -5.2], [8, 1, 0.4], 0,
     north=(brow, [[T, T, T, SOUL_D, T, T, T, T]]), up=plain(8, 1, BONE[0]), down=plain(8, 1, BONE[4]),
     east=plain(1, 1, BONE[3]), west=plain(1, 1, BONE[3]))
cube('armorHead', [-4, 28, -4], [8, 1, 8], 0.65,
     north=plain(8, 1, T), south=plain(8, 1, LEATHER), east=plain(8, 1, LEATHER), west=plain(8, 1, LEATHER),
     up=plain(8, 8, T), down=plain(8, 8, T))

# ---- chestplate: robe with an open chest
front = cloth(8, 12, 1)
for v in range(1, 9):
    for u in range(1, 7): front[v][u] = VOID
glow_front = fill(8, 12, T)
for (u, v, c) in ((1, 3, SOUL), (6, 3, SOUL), (2, 3, SOUL_D), (5, 3, SOUL_D), (1, 5, SOUL), (6, 5, SOUL),
                  (2, 7, SOUL), (5, 7, SOUL), (1, 7, SOUL_D), (6, 7, SOUL_D)):
    front[v][u] = c; glow_front[v][u] = c
cube('armorBody', [-4, 12, -2], [8, 12, 4], 0.35,
     north=(front, glow_front), south=(cloth(8, 12, 2), None), east=(cloth(4, 12, 3), None), west=(cloth(4, 12, 4), None),
     up=(cloth(8, 4, 5), None), down=plain(8, 4, T))
for y, x0, w in ((21, -4, 8), (19, -4, 8), (17, -4, 8), (15, -3, 6)):
    row = [BONE[3] if u in (0, w - 1) else BONE[2] if u in (1, w - 2) else BONE[0] for u in range(w)]
    cube('armorBody', [x0, y, -3], [w, 1, 1], 0,
         north=([row], None), up=plain(w, 1, BONE[1]), down=plain(w, 1, BONE[3]),
         east=plain(1, 1, BONE[3]), west=plain(1, 1, BONE[3]))
cube('armorBody', [-1, 15, -3.3], [2, 8, 1], 0,
     north=([[BONE[1], BONE[2]] for _ in range(8)], None), east=plain(1, 8, BONE[3]), west=plain(1, 8, BONE[3]),
     up=plain(2, 1, BONE[1]), down=plain(2, 1, BONE[3]))
cube('armorBody', [-1, 14, 2.3], [2, 10, 1], 0,
     south=([[BONE[2], BONE[3]] for _ in range(10)], None), east=plain(1, 10, BONE[3]), west=plain(1, 10, BONE[3]),
     up=plain(2, 1, BONE[2]), down=plain(2, 1, BONE[3]))
for y in (22, 19, 16):
    cube('armorBody', [-2, y, 2.5], [4, 1, 1], 0,
         south=([[BONE[3], BONE[2], BONE[2], BONE[3]]], None), up=plain(4, 1, BONE[2]), down=plain(4, 1, BONE[4]),
         east=plain(1, 1, BONE[4]), west=plain(1, 1, BONE[4]))
cube('armorBody', [-4, 12, -2], [8, 1, 4], 0.6,
     north=([[LEATHER, LEATHER2] * 4], None), south=plain(8, 1, LEATHER), east=plain(4, 1, LEATHER), west=plain(4, 1, LEATHER),
     up=plain(8, 4, T), down=plain(8, 4, T))
cube('armorBody', [-1, 11.9, -3.1], [2, 1, 1], 0,
     north=([[BONE[1], BONE[2]]], None), up=plain(2, 1, BONE[2]), down=plain(2, 1, BONE[3]),
     east=plain(1, 1, BONE[3]), west=plain(1, 1, BONE[3]))

def flap(seed, w, h):
    px = ragged(cloth(w, h, seed), 0, seed, h - 3, h - 1)
    for u in range(w): px[0][u] = LEATHER
    return (px, None)
for name, z, seed in (('flapFront', -2.75, 60), ('flapBack', 2.75, 61)):
    f = flap(seed, 6, 9)
    CUBES.append(dict(bone=name, origin=[-3, 3, z], size=[6, 9, 0], inflate=0, faces=dict(north=f, south=f)))

# ---- arms: torn sleeves, forearm wraps, bone pauldrons (right arm; the left is mirrored)
def sleeve(seed, glow_u=None):
    px = ragged(cloth(4, 12, seed), 0, seed, 4, 7)
    gl = fill(4, 12, T)
    for v in (10, 11):
        for u in range(4): px[v][u] = WRAP[(u + v) % 3]
    if glow_u is not None: px[10][glow_u] = SOUL_D; gl[10][glow_u] = SOUL_D
    return (px, gl)
ARM = [
    dict(origin=[-8, 12, -2], size=[4, 12, 4], inflate=0.3,
         faces=lambda s: dict(north=sleeve(10 + s, 1), south=sleeve(11 + s), east=sleeve(12 + s), west=sleeve(13 + s),
                              up=(cloth(4, 4, 14), None), down=plain(4, 4, T))),
    dict(origin=[-9, 23, -3], size=[5, 1, 6], inflate=0,
         faces=lambda s: dict(up=([[BONE[3] if u in (0, 4) or v in (0, 5) else BONE[(u + v) % 2] for u in range(5)] for v in range(6)], None),
                              north=plain(5, 1, BONE[3]), south=plain(5, 1, BONE[3]), east=plain(6, 1, BONE[3]), west=plain(6, 1, BONE[2]),
                              down=plain(5, 6, BONE[4]))),
    dict(origin=[-8, 24, -2], size=[4, 1, 4], inflate=0,
         faces=lambda s: dict(up=([[BONE[(u + v) % 2 + 1] for u in range(4)] for v in range(4)], None),
                              north=plain(4, 1, BONE[3]), south=plain(4, 1, BONE[3]), east=plain(4, 1, BONE[3]), west=plain(4, 1, BONE[3]),
                              down=plain(4, 4, BONE[4]))),
]
def mirror_x(o, s): return [-(o[0] + s[0])] + o[1:]
def swap_ew(f):
    f = dict(f); e, w = f.get('east'), f.get('west')
    f['east'], f['west'] = w, e
    return {k: v for k, v in f.items() if v is not None}
for i, a in enumerate(ARM):   # the sleeve sits in its own bone so it can be narrowed for slim (Alex) arms
    cube('sleeveR' if i == 0 else 'armorRightArm', a['origin'], a['size'], a['inflate'], **a['faces'](0))
    cube('sleeveL' if i == 0 else 'armorLeftArm', mirror_x(a['origin'], a['size']), a['size'], a['inflate'], **swap_ew(a['faces'](100)))

# ---- leggings: the robe's lower half, tattered, dissolving into smoke; loose strips sway (animated)
def skirt(seed, slit_u=None):
    px = ragged(cloth(4, 8, seed), 0, seed, 3, 7)
    if slit_u is not None:
        for v in range(3, 8): px[v][slit_u] = T
    return (px, None)
def strip(seed, h):
    px = ragged(cloth(2, h, seed), 0, seed, h - 3, h - 1)
    return (px, None)
for side, bone, x0, slit, s, inf in (('R', 'armorRightLeg', -4, 0, 20, 0.45), ('L', 'armorLeftLeg', 0, 3, 40, 0.5)):
    cube(bone, [x0, 4, -2], [4, 8, 4], inf,
         north=skirt(s, slit), south=skirt(s + 1), east=skirt(s + 2), west=skirt(s + 3), up=plain(4, 4, T), down=plain(4, 4, T))
    sx = x0 - 0.65 if side == 'R' else x0 + 4.65
    st = strip(s + 4, 7)
    st = ([r[:] for r in st[0]], None)
    CUBES.append(dict(bone='tatter' + side, origin=[sx, 1, -1], size=[0, 7, 2], inflate=0,
                      faces=dict(east=st, west=([r[::-1] for r in st[0]], None))))

# ---- boots: grey wraps with a faint sculk mark
def boot(seed, glow_u=None):
    px = [[WRAP[(u + v + seed) % 3] for u in range(4)] for v in range(4)]
    px[1] = [STRAP] * 4
    gl = fill(4, 4, T)
    if glow_u is not None: px[2][glow_u] = SOUL_D; gl[2][glow_u] = SOUL_D
    return (px, gl)
for bone, x0, gu, inf in (('armorRightBoot', -4, 1, 0.3), ('armorLeftBoot', 0, 2, 0.35)):
    cube(bone, [x0, 0, -2], [4, 4, 4], inf,
         north=boot(0, gu), south=boot(1), east=boot(2), west=boot(3), up=plain(4, 4, T), down=plain(4, 4, WRAP[0]))

# ---------------------------------------------------------------- pack faces into the atlas
W = 128
atlas = Image.new('RGBA', (W, 128), T); glow = Image.new('RGBA', (W, 128), T)
x = y = rowh = 0
def alloc(w, h):
    global x, y, rowh
    if x + w > W: x, y, rowh = 0, y + rowh, 0
    pos = (x, y); x += w; rowh = max(rowh, h)
    return pos
import math
PX = lambda d: 0 if d == 0 else max(1, math.ceil(d - 1e-6))
DIMS = dict(north=lambda s: (PX(s[0]), PX(s[1])), south=lambda s: (PX(s[0]), PX(s[1])), east=lambda s: (PX(s[2]), PX(s[1])),
            west=lambda s: (PX(s[2]), PX(s[1])), up=lambda s: (PX(s[0]), PX(s[2])), down=lambda s: (PX(s[0]), PX(s[2])))
geo_cubes = {}
for c in CUBES:
    uv = {}
    for face, (px, gl) in c['faces'].items():
        w, h = DIMS[face](c['size'])
        if w == 0 or h == 0: continue
        assert len(px) == h and len(px[0]) == w, (c['bone'], face, w, h, len(px), len(px[0]))
        u, v = alloc(w, h)
        for j in range(h):
            for i in range(w):
                atlas.putpixel((u + i, v + j), px[j][i])
                if gl: glow.putpixel((u + i, v + j), gl[j][i])
        uv[face] = {'uv': [u, v], 'uv_size': [w, h]} if face not in ('up', 'down') else {'uv': [u + w, v + h], 'uv_size': [-w, -h]}
    entry = {'origin': c['origin'], 'size': c['size'], 'uv': uv}
    if c['inflate']: entry['inflate'] = c['inflate']
    geo_cubes.setdefault(c['bone'], []).append(entry)
H = 1
while H < y + rowh: H *= 2
atlas = atlas.crop((0, 0, W, H)); glow = glow.crop((0, 0, W, H))

def bone(name, parent, pivot, rot=None):
    b = {'name': name, 'pivot': pivot}
    if parent: b['parent'] = parent
    if name in geo_cubes: b['cubes'] = geo_cubes[name]
    return b
bones = [
    bone('bipedHead', None, [0, 24, 0]), bone('armorHead', 'bipedHead', [0, 24, 0]),
    bone('bipedBody', None, [0, 24, 0]), bone('armorBody', 'bipedBody', [0, 24, 0]),
    bone('flapFront', 'armorBody', [0, 12, -2.75]), bone('flapBack', 'armorBody', [0, 12, 2.75]),
    bone('bipedRightArm', None, [-5, 22, 0]), bone('armorRightArm', 'bipedRightArm', [-5, 22, 0]), bone('sleeveR', 'armorRightArm', [-4, 22, 0]),
    bone('bipedLeftArm', None, [5, 22, 0]), bone('armorLeftArm', 'bipedLeftArm', [5, 22, 0]), bone('sleeveL', 'armorLeftArm', [4, 22, 0]),
    bone('bipedRightLeg', None, [-2, 12, 0]), bone('armorRightLeg', 'bipedRightLeg', [-2, 12, 0]),
    bone('tatterR', 'armorRightLeg', [-4.65, 8, 0]),
    bone('armorRightBoot', 'bipedRightLeg', [-2, 12, 0]),
    bone('bipedLeftLeg', None, [2, 12, 0]), bone('armorLeftLeg', 'bipedLeftLeg', [2, 12, 0]),
    bone('tatterL', 'armorLeftLeg', [4.65, 8, 0]),
    bone('armorLeftBoot', 'bipedLeftLeg', [2, 12, 0]),
]
geo = {'format_version': '1.12.0', 'minecraft:geometry': [{
    'description': {'identifier': 'geometry.deepbound_armor', 'texture_width': W, 'texture_height': H,
                    'visible_bounds_width': 4, 'visible_bounds_height': 6, 'visible_bounds_offset': [0, 2, 0]},
    'bones': bones}]}

anim = {'format_version': '1.8.0', 'animations': {'idle': {'loop': True, 'bones': {}}}}

os.makedirs(f'{OUT}/geo', exist_ok=True); os.makedirs(f'{OUT}/animations', exist_ok=True)
os.makedirs(f'{OUT}/textures/models/armor', exist_ok=True)
json.dump(geo, open(f'{OUT}/geo/deepbound_armor.geo.json', 'w'), indent=1)
json.dump(anim, open(f'{OUT}/animations/deepbound_armor.animation.json', 'w'), indent=1)
atlas.save(f'{OUT}/textures/models/armor/deepbound.png')
glow.save(f'{OUT}/textures/models/armor/deepbound_glow.png')
print('texture', W, H, 'cubes', len(CUBES))
