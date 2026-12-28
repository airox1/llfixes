# Engraver screen placeholder textures, cut and drawn from the approved design (main channel ui/engraver/engraver-ui.py,
# engraver-base-native.png) and the steel inventory tray he picked (Dec 28). The final export replaces these files with the
# same names and sizes. Usage: python3 make_textures.py <engraver-base-native.png> <out folder>
import sys, os, json
from PIL import Image
base_path, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
K = (12, 12, 16)
IR = [(20, 20, 26), (32, 32, 40), (46, 46, 56), (62, 62, 74), (82, 82, 96), (106, 106, 122), (136, 136, 152), (172, 172, 188), (206, 206, 218)]
BR = [(70, 46, 14), (120, 82, 26), (176, 128, 48), (220, 172, 78), (246, 214, 130)]
sizes = {}
def save(name, img):
    img.save(os.path.join(out, name + '.png')); sizes[name] = [img.width, img.height]
def canvas(w, h): return Image.new('RGBA', (w, h), (0, 0, 0, 0))
def P(img, x, y, c, a=255):
    if 0 <= x < img.width and 0 <= y < img.height: img.putpixel((x, y), tuple(c[:3]) + (a,))
def shadow(img, x, y):
    o = img.getpixel((x, y)) if 0 <= x < img.width and 0 <= y < img.height else None
    if o is not None and o[3] == 0: img.putpixel((x, y), (0, 0, 0, 115))

base = Image.open(base_path).convert('RGBA'); save('anvil', base)

# buttons: forged steel plates (18x18) and the brass Rename (58x18); textures are w+2 x h+2 with the drop shadow; pressed sits 1 px down
def plate(w, h, st, brass=False):
    img = canvas(w + 2, h + 2); y0 = 1 if st == 'pressed' else 0
    pal = BR if brass else [IR[2], IR[3], IR[4], IR[6], IR[7]]
    if st == 'disabled': pal = [IR[1], IR[2], IR[3], IR[4], IR[4]]
    if st == 'poor': pal = [(70, 20, 16), (120, 36, 28), (160, 52, 40), (196, 84, 64), (226, 128, 108)]
    for y in range(y0, y0 + h):
        for x in range(0, w):
            i, j = x, y - y0
            if (i in (0, w - 1)) and (j in (0, h - 1)): continue
            if i == 0 or j == 0 or i == w - 1 or j == h - 1: c = K
            elif i == 1 or j == 1: c = pal[4] if st != 'pressed' else pal[1]
            elif i == w - 2 or j == h - 2: c = pal[1] if st != 'pressed' else pal[3]
            else: c = pal[2] if j > h // 2 else pal[3]
            if st == 'hover' and c != K: c = tuple(min(255, int(v * 1.15)) for v in c)
            P(img, x, y, c)
    if st == 'hover':
        for x in range(1, w - 1): P(img, x, y0 + 1, (255, 222, 150) if brass else (232, 214, 178))
        for y in range(y0 + 1, y0 + h - 1): P(img, 1, y, (255, 222, 150) if brass else (232, 214, 178))
    if st != 'pressed':
        for y in range(1, h + 1):
            for x in range(1, w + 1):
                if x >= w or y >= h: shadow(img, x, y)
    return img
for st in ('normal', 'hover', 'pressed', 'disabled'): save('btn_' + st, plate(18, 18, st))
for st in ('normal', 'hover', 'pressed', 'disabled', 'poor'): save('rename_' + st, plate(58, 18, st, brass=True))

# icons
TAGI = ["....KKKKKKKK.", "...KcccccccsK", "..KccccccccsK", "SKcchccccccsK", ".SKcccccccccK", "..SKcccccccsK", "....KKKKKKKK."]
def tag_icon(slash=False, dim=False):
    img = canvas(13, 9)
    C = {'K': (52, 34, 18), 'c': (222, 200, 150), 's': (170, 142, 98), 'h': (52, 34, 18), 'S': (150, 150, 160)}
    if dim: C = {k: tuple(int(v * 0.55 + 40) for v in c) for k, c in C.items()}
    for j, row in enumerate(TAGI):
        for i, ch in enumerate(row):
            if ch in C: P(img, i, j + 1, C[ch])
    if slash:
        for k in range(9):
            P(img, 2 + k, 8 - k * 7 // 8, (210, 52, 44)); P(img, 3 + k, 8 - k * 7 // 8, (128, 26, 22))
    return img
save('icon_tag', tag_icon()); save('icon_tag_off', tag_icon(dim=True))
save('icon_clear', tag_icon(slash=True)); save('icon_clear_off', tag_icon(dim=True))
ARROW = ["..G.......", ".GG.......", "GGGGGGG...", ".GG....G..", "..G.....G.", "........G.", ".......G..", "...GGGG..."]
def undo_icon(off=False, drain=0.0):
    img = canvas(10, 9); rows = len(ARROW)
    for j, row in enumerate(ARROW):
        for i, ch in enumerate(row):
            if ch == 'G':
                c = BR[3] if j < 3 else BR[2]
                if off or j < int(round(drain * rows)): c = (110, 104, 116) if not off else (84, 80, 90)
                P(img, i, j, c)
                if not (0 <= j + 1 < rows and i < len(ARROW[j + 1]) and ARROW[j + 1][i] == 'G'): P(img, i, j + 1, (30, 22, 10) if not off else IR[1])
    return img
save('icon_undo_off', undo_icon(off=True))
for k in range(13): save('icon_undo_%02d' % k, undo_icon(drain=k / 12))
HAMMER = [".KKKKKK", ".KHHHHK", ".KhhhhK", "..KKbK.", "....bK.", "....bK.", "....bK.", "....KK."]
def hammer(col=None):
    img = canvas(7, 8); C = {'K': (30, 26, 24), 'H': (210, 210, 222), 'h': (130, 130, 144), 'b': (150, 100, 52)}
    for j, row in enumerate(HAMMER):
        for i, ch in enumerate(row):
            if ch in C: P(img, i, j, col if (col and ch in 'Hh') else C[ch])
    return img
save('icon_hammer', hammer()); save('icon_hammer_off', hammer((140, 136, 146)))

# the steel inventory tray (his pick, Dec 28): 176x90 plus a 2 px shadow, 9x3 + hotbar 4 px lower, 18 px wells
def tray():
    pw, ph = 176, 90; img = canvas(pw + 2, ph + 2)
    for y in range(ph):
        for x in range(pw):
            i, j = x, y
            if i in (0, pw - 1) and j in (0, ph - 1): continue
            if i == 0 or j == 0 or i == pw - 1 or j == ph - 1: c = K
            else:
                c = IR[5]
                if (i * 5 + j * 13) % 29 == 0: c = IR[6]
                if (i * 11 + j * 7) % 37 == 0: c = IR[4]
                if i == 1 or j == 1: c = IR[7]
                elif i == pw - 2 or j == ph - 2: c = IR[3]
            P(img, x, y, c)
    for (rx, ry) in ((3, 3), (pw - 5, 3), (3, ph - 5), (pw - 5, ph - 5)):
        P(img, rx, ry, IR[8]); P(img, rx + 1, ry, IR[6]); P(img, rx, ry + 1, IR[6]); P(img, rx + 1, ry + 1, IR[2])
    for r in range(4):
        for col in range(9):
            sx, sy = 7 + col * 18, 7 + r * 18 + (4 if r == 3 else 0)
            for y in range(sy, sy + 18):
                for x in range(sx, sx + 18):
                    i, j = x - sx, y - sy
                    c = (24, 24, 30)
                    if i == 0 or j == 0: c = IR[1]
                    elif i == 17 or j == 17: c = IR[7]
                    P(img, x, y, c)
    for y in range(2, ph + 2):
        for x in range(2, pw + 2):
            if x >= pw or y >= ph: shadow(img, x, y)
    return img
save('inv_tray', tray())
edge = canvas(18, 18)
for i in range(18):
    for (x, y) in ((i, 0), (i, 17), (0, i), (17, i)): P(edge, x, y, BR[3])
save('slot_picked', edge)
hov = canvas(16, 16)
for y in range(16):
    for x in range(16): P(hov, x, y, (255, 255, 255), 80)
save('slot_hover', hov)

json.dump(sizes, open(os.path.join(out, 'sizes.json'), 'w'), indent=0, sort_keys=True)
print(len(sizes), 'textures')

# the balance coin's shimmer while the number counts (design: a bright band sweeps top-left to bottom-right, 16 frames)
coin = Image.open(os.path.join(out, 'marks_coin_small.png')).convert('RGBA')
for f in range(16):
    c = coin.copy(); q = c.load(); pos = f * 26 / 15 - 6
    for y in range(c.height):
        for x in range(c.width):
            r, g, b, a = q[x, y]
            if a == 0: continue
            d = abs((x + y) / 2 - pos)
            if d < 1.0: q[x, y] = (min(255, r + 70), min(255, g + 66), min(255, b + 50), a)
            elif d < 2.0: q[x, y] = (min(255, r + 30), min(255, g + 28), min(255, b + 18), a)
    save('coin_shim_%02d' % f, c)
sizes['marks_coin_small'] = [coin.width, coin.height]
json.dump(sizes, open(os.path.join(out, 'sizes.json'), 'w'), indent=0, sort_keys=True)
