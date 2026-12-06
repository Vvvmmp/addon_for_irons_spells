"""Generates the 16x16 item icons and the Hollow Vessel spell icon.

Style follows Iron's Spellbooks: no black outline (each shape is outlined with the darkest tone of its own ramp),
5-6 tone ramps lit from the top-left, muted sculk glow used sparingly. Hand-drawn character maps for most icons,
small shaded 3D rasterizers for the ingot, crystal and orb.
Usage: python tools/gen_item_icons.py <.../assets/echo_of_the_deep> [preview.png]
"""
import math, os, random, sys
from PIL import Image

def hx(h): h = h.lstrip('#'); return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)
T = (0, 0, 0, 0)
METAL = [hx(c) for c in ('#121319', '#1f212a', '#2e3140', '#424657', '#5c6175', '#7c8296')]
BONE = [hx(c) for c in ('#4a4234', '#6e6450', '#958869', '#b9ac89', '#d6cbab', '#eee6cf')]
SCULK = [hx(c) for c in ('#0b2c31', '#155158', '#24808a', '#45b3b8', '#8fe0dc')]
CLOTH = [hx(c) for c in ('#0e141a', '#16232b', '#20333d', '#2d4650', '#3d5a63')]
COPPER = [hx(c) for c in ('#3d1f12', '#6b3820', '#995632', '#c07a4c', '#dea076')]
CHAIN = [hx(c) for c in ('#1c1b26', '#34323f', '#4f4c5c', '#6f6c7d')]

PAL = {'.': T}
for chars, ramp in (('012345', METAL), ('abcdef', BONE), ('vwxyz', SCULK), ('pqrst', CLOTH), ('klmno', COPPER), ('ghij', CHAIN)):
    PAL.update(zip(chars, ramp))

def charmap(rows):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [(i, len(r), r) for i, r in enumerate(rows) if len(r) != 16]
    im = Image.new('RGBA', (16, 16), T)
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            im.putpixel((x, y), PAL[ch])
    return im

def put(im, pts, c):
    for x, y in pts: im.putpixel((x, y), c)

def unit(v): n = math.sqrt(sum(a * a for a in v)); return [a / n for a in v]
LIGHT = unit((-0.55, -0.7, 0.45))  # screen space: x right, y down, z toward the viewer

def outline(im, ramp_of):
    """Darken every opaque pixel that touches transparency to the darkest tone of its own ramp."""
    src = im.copy()
    for y in range(16):
        for x in range(16):
            p = src.getpixel((x, y))
            if p[3] == 0: continue
            edge = any(not (0 <= x + dx < 16 and 0 <= y + dy < 16) or src.getpixel((x + dx, y + dy))[3] == 0
                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if edge: im.putpixel((x, y), ramp_of(p)[0])
    return im

def mesh(faces, ramp, lo=1, scale=1.0):
    """Rasterize convex planar faces (lists of screen-space (x, y, z) points, z toward the viewer) with flat shading."""
    im = Image.new('RGBA', (16, 16), T); zbuf = [[-1e9] * 16 for _ in range(16)]
    for f in faces:
        a, b, c = f[0], f[1], f[2]
        u = [b[i] - a[i] for i in range(3)]; v = [c[i] - a[i] for i in range(3)]
        n = unit((u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]))
        if n[2] < 0: n = [-k for k in n]
        if abs(n[2]) < 1e-6: continue
        s = max(0.0, sum(n[i] * LIGHT[i] for i in range(3)))
        tone = max(lo, min(len(ramp) - 1, lo + int(s * (len(ramp) - lo) * scale)))
        xs = [p[0] for p in f]; ys = [p[1] for p in f]
        for py in range(max(0, int(min(ys))), min(16, int(max(ys)) + 1)):
            for px in range(max(0, int(min(xs))), min(16, int(max(xs)) + 1)):
                cx, cy = px + 0.5, py + 0.5
                sign = 0; inside = True
                for i in range(len(f)):
                    p0, p1 = f[i], f[(i + 1) % len(f)]
                    cr = (p1[0] - p0[0]) * (cy - p0[1]) - (p1[1] - p0[1]) * (cx - p0[0])
                    if abs(cr) < 1e-9: continue
                    if sign == 0: sign = 1 if cr > 0 else -1
                    elif (cr > 0) != (sign > 0): inside = False; break
                if not inside: continue
                z = a[2] - (n[0] * (cx - a[0]) + n[1] * (cy - a[1])) / n[2]
                if z > zbuf[py][px]:
                    zbuf[py][px] = z; im.putpixel((px, py), ramp[tone])
    return im

def project(p, ox=8.0, oy=8.0):
    """Item-icon projection: the object's x runs to the lower-left -> upper-right diagonal, z is up."""
    x, y, z = p
    return (ox + 0.82 * x - 0.62 * y, oy - 0.38 * x - 0.47 * y - 0.95 * z, 0.3 * x + 0.75 * y + 0.6 * z)

def box_faces(lo, hi, top_lo=None, top_hi=None):
    """A box whose top face may be inset (an ingot). Returns 3D faces in object space."""
    x0, y0, z0 = lo; x1, y1, z1 = hi
    tx0, ty0 = top_lo or (x0, y0); tx1, ty1 = top_hi or (x1, y1)
    B = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)]
    U = [(tx0, ty0, z1), (tx1, ty0, z1), (tx1, ty1, z1), (tx0, ty1, z1)]
    return [U, B[::-1]] + [[B[i], B[(i + 1) % 4], U[(i + 1) % 4], U[i]] for i in range(4)]

def ramp_of_factory(*ramps):
    def f(p):
        for r in ramps:
            if p in r: return r
        return ramps[0]
    return f

# ------------------------------------------------------------------ icons
def mask():
    return charmap([
        "................",
        "....aabbbbaa....",
        "...aefffeddca...",
        "..aeffffeydccba.",
        "..aefffyedcccba.",
        ".aef1221dd1221a.",
        ".aed1wz1ed1zw1a.",
        ".aedd11dyed11ca.",
        ".aeddddcyddyccba",
        "..aedd21cdcyba..",
        "..aeddcdcycccb..",
        "...aed1d1d1cb...",
        "...aabcdcdcba...",
        "....aabbbbaa....",
        "................",
        "................"])

def robe():
    return charmap([
        "................",
        ".ppppp....ppppp.",
        "ptssrqp00pqrrqqp",
        "psrrqq0wx0qqrqqp",
        "psrqdee0x0ddcqqp",
        "pqrqq01yz10qqqqp",
        "ppqrdee0x0ddcqpp",
        "..pqq01xy10qqp..",
        "..prqdec0cdcqp..",
        "..prqq0ww0qqqp..",
        "..prqqbccbqqqp..",
        "..prqqqq0qqqqp..",
        "..prrqqqqqqqrp..",
        "..pqrqpqqrqpqp..",
        "..pwp.pqp.pwpp..",
        "...p...p....p..."])

def leggings():
    return charmap([
        "................",
        "..acdddyzddddca.",
        "..abccbwxbccba..",
        "..ptssrrrqqqqp..",
        "..psrrq00qqqqp..",
        "..psrqp..pqqqp..",
        "..psrqp..pqqqp..",
        "..psrqp..psqqp..",
        "..psrqp..psqqp..",
        "..psrqp..psrqp..",
        "..psrqp..psrqp..",
        "..psrqp..psrqp..",
        "..psxqp..psxqp..",
        "..pwrwp..pwrwp..",
        "..ppppp..ppppp..",
        "................"])

def boots():
    return charmap([
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "...aeda..aeda...",
        "...abca..abca...",
        "...ptrp..ptrp...",
        "...psqp..psqp...",
        "...psxp..psxp...",
        "...psqp..psqp...",
        "..ptsqp.ptsqp...",
        ".ptsrqqpptrqqp..",
        ".pppppp.pppppp..",
        "................"])

def codex():
    return charmap([
        "................",
        "................",
        "..adb0000000bda.",
        "..de43333332bdc.",
        "..b443322222ccf.",
        "..0433zy3322eff.",
        "..043y32y322eff.",
        "..0433yz2322eef.",
        "..0433y32222eee.",
        "..043y3z2222eee.",
        "..04332y2222dee.",
        "..b432222221dde.",
        "..de32222211bdd.",
        "..adb1111111abc.",
        "....fffeeeeddc..",
        "................"])

def amulet():
    im = charmap([
        "................",
        ".....hijjih.....",
        "....hg....gh....",
        "...ih......hi...",
        "...h........h...",
        "...i........i...",
        "...h........h...",
        "....hi....ih....",
        ".....hjiijh.....",
        "......aeda......",
        ".....aexwda.....",
        ".....dxzyxc.....",
        ".....cwyxwb.....",
        ".....acwwca.....",
        "......abba......",
        "................"])
    return im

def condensed_echo():
    top, bot = (0, -7), (0, 6.5)
    ring = [(-5.5, -0.5, 0.0), (-1, -1.5, 3.0), (5, -0.5, 0.0), (1, 1, -3.0)]
    faces = []
    for i in range(4):
        a, b = ring[i], ring[(i + 1) % 4]
        faces.append([(8 + top[0], 8 + top[1], 0), (8 + a[0], 8 + a[1], a[2]), (8 + b[0], 8 + b[1], b[2])])
        faces.append([(8 + bot[0], 8 + bot[1], 0), (8 + a[0], 8 + a[1], a[2]), (8 + b[0], 8 + b[1], b[2])])
    im = mesh(faces, SCULK, lo=1)
    outline(im, lambda p: SCULK)
    put(im, [(7, 4), (7, 5)], SCULK[4])
    put(im, [(2, 6), (1, 7), (1, 8), (2, 9), (13, 6), (14, 7), (14, 8), (13, 9)], SCULK[1])
    return im

def ingot():
    """A chunky 3/4 ingot drawn from hand-placed face polygons: lit top, mid end, dark front."""
    from PIL import ImageDraw
    faces = dict(under=[(1, 10), (7, 13), (14, 8)], end=[(2, 6), (7, 9), (7, 13), (1, 10)],
                 front=[(7, 9), (14, 4), (14, 8), (7, 13)], top=[(2, 6), (9, 2), (14, 4), (7, 9)])
    tone = dict(under=1, end=3, front=2, top=4)
    im = Image.new('RGBA', (16, 16), T); which = {}
    for name, poly in faces.items():
        m = Image.new('L', (16, 16), 0); ImageDraw.Draw(m).polygon(poly, fill=255)
        for y in range(16):
            for x in range(16):
                if m.getpixel((x, y)): im.putpixel((x, y), METAL[tone[name]]); which[(x, y)] = name
    rnd = random.Random(3)
    for (x, y), n in which.items():       # light falloff and grain
        if n == 'top' and x + 2 * y < 15: im.putpixel((x, y), METAL[5])
        elif n == 'front' and y - (13 - x) * 0.7 > 4.5: im.putpixel((x, y), METAL[1])
        elif rnd.random() < 0.12: im.putpixel((x, y), METAL[max(1, tone[n] - 1)])
    for _ in range(2):                    # clip one-pixel spikes so the silhouette reads as a rounded bar
        for (x, y) in list(which):
            nb = sum((x + dx, y + dy) in which for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if nb <= 1: im.putpixel((x, y), T); del which[(x, y)]
    outline(im, lambda p: METAL)
    def paint(pts, c, face):
        for p in pts:
            if which.get(p) == face and im.getpixel(p) != METAL[0]: im.putpixel(p, c)
    paint([(4, 6), (5, 6), (6, 5), (7, 5), (8, 4), (9, 4), (10, 4)], BONE[3], 'top')     # bone vein on the top face
    paint([(5, 7), (6, 6), (8, 5), (11, 4)], BONE[5], 'top')
    paint([(8, 10), (9, 10), (10, 9), (11, 8), (12, 7)], SCULK[2], 'front')               # sculk seam on the front
    paint([(10, 9), (11, 8)], SCULK[4], 'front')
    paint([(3, 8), (4, 9)], BONE[2], 'end')
    return im

def manuscript():
    return charmap([
        "................",
        "...cb000000bc...",
        "..bfe233332efb..",
        "...1effeeedd1...",
        "...0ffeeedddc...",
        "...0fexyzxedc...",
        "...0fedzyeddc...",
        "...0feeyxdddc...",
        "...0eedzwdddc...",
        "...0eeexyddcc...",
        "...0eedwxdccb...",
        "...0edddddcbb...",
        "...1dddcccbb1...",
        "..bfe233322efb..",
        "...cb000000bc...",
        "................"])

def weave():
    return charmap([
        "................",
        "................",
        "...ffeeddc......",
        "..ftssrrqqqc....",
        "..etsxrqqqqqqb..",
        "..ersrrqqxqqqqb.",
        "..dsrrqqqqqpqqa.",
        "..cqqqxqqqqqqpa.",
        "..cpqqqqqpqqqp..",
        "..bpppqqqqqqxpa.",
        "...appqqqqqqppa.",
        "...aeeddcppqqpa.",
        ".....aaddcbppqa.",
        "........abbcppa.",
        "...........aab..",
        "................"])

def orb():
    im = Image.new('RGBA', (16, 16), T); rnd = random.Random(7)
    for y in range(16):
        for x in range(16):
            dx, dy = (x - 7.5) / 5.6, (y - 7.5) / 5.6; r2 = dx * dx + dy * dy
            if r2 <= 1:
                dz = math.sqrt(1 - r2); s = max(0, dx * LIGHT[0] + dy * LIGHT[1] + dz * LIGHT[2])
                i = 0 if r2 > 0.82 else min(5, int(s * 5.2 + rnd.random() * 0.6))
                im.putpixel((x, y), METAL[i])
    for (x, y, c) in ((9, 3, 2), (8, 4, 2), (8, 5, 3), (7, 6, 4), (8, 7, 4), (9, 8, 3), (8, 9, 3), (7, 10, 2), (7, 11, 1), (6, 12, 1)):
        im.putpixel((x, y), SCULK[c])
    for (cx, cy, dx, dy) in ((2, 2, 1, 1), (13, 2, -1, 1), (2, 13, 1, -1), (13, 13, -1, -1)):
        put(im, [(cx, cy)], BONE[2]); put(im, [(cx + dx, cy)], BONE[4]); put(im, [(cx, cy + dy)], BONE[3]); put(im, [(cx + dx, cy + dy)], BONE[1])
    return im

def syphon():
    return charmap([
        "................",
        "..........kllk..",
        ".........kmnnmk.",
        "........kmwyzwlk",
        "........lnyzzyml",
        "........lmwzywlk",
        ".........kllmlk.",
        "........13kkk...",
        ".......1430.....",
        "......1430......",
        ".....1430.......",
        "....1x30........",
        "...1430.........",
        "..1w30..........",
        ".1430...........",
        "..00............"])

def hollow_vessel_spell():
    """Half a bone skull on the left, the other half already sculk; a glowing seam splits them."""
    return charmap([
        "0000000000000000",
        "0111111111111110",
        "0111aabbyw111110",
        "011adeeeyxw1w110",
        "01adffeexwyw1110",
        "01aef00dywxww1w0",
        "01aef0wdxzwxw110",
        "01adeeddyxwyw110",
        "011adcdcxwxwy1w0",
        "0111acd0ywyw1110",
        "0111abdcxwxww110",
        "01111aebyxw1w110",
        "01111afdyw1w1110",
        "011111abxw111110",
        "0111111111111110",
        "0000000000000000"])

ICONS = {
    'deepbound_mask': mask, 'deepbound_robe': robe, 'deepbound_leggings': leggings, 'deepbound_boots': boots,
    'deep_codex': codex, 'echo_of_the_deep': amulet, 'condensed_echo': condensed_echo,
    'deepbone_ingot': ingot, 'awakened_manuscript': manuscript, 'deepbound_weave': weave,
    'corrupted_upgrade_orb': orb, 'sculk_syphon': syphon,
}

if __name__ == '__main__':
    OUT = sys.argv[1]
    images = {}
    for name, fn in ICONS.items():
        path = f'{OUT}/textures/item/{name}.png'
        os.makedirs(os.path.dirname(path), exist_ok=True)
        images[name] = fn(); images[name].save(path)
    spell = f'{OUT}/textures/gui/spell_icons/hollow_vessel.png'
    os.makedirs(os.path.dirname(spell), exist_ok=True)
    images['spell'] = hollow_vessel_spell(); images['spell'].save(spell)
    if len(sys.argv) > 2:
        sheet = Image.new('RGBA', (7 * 90, 2 * 90), (139, 139, 139, 255))
        for k, im in enumerate(images.values()):
            j = im.resize((80, 80), Image.NEAREST); sheet.paste(j, ((k % 7) * 90 + 5, (k // 7) * 90 + 5), j)
        sheet.save(sys.argv[2])
    print('wrote', len(ICONS), 'item icons + spell icon')
