# Title stand-ins (his spec Dec 29) until the final export: the two earned nameplates and the two 7x7 chat/TAB glyphs.
# Same file names and sizes as the export. Usage: python3 make_titles.py <assets/llfixes folder>
import sys, os, math, random
from PIL import Image
A = sys.argv[1]; random.seed(7)
def save(img, rel): p = os.path.join(A, rel); os.makedirs(os.path.dirname(p), exist_ok=True); img.save(p)
# Bounty Hunter: worn leather strap, iron buckle left, pointed tail right, see-through middle, blood smear + drips (96x19)
W, H = 96, 19; im = Image.new('RGBA', (W, H), (0, 0, 0, 0)); px = im.load()
L = [(64, 38, 20), (96, 60, 32), (128, 84, 46), (156, 108, 62)]
for x in range(10, W):
    top, bot = 4, 14
    if x > W - 10: d = x - (W - 10); top += d // 2; bot -= d // 2
    for y in range(top, bot + 1):
        edge = y in (top, bot)
        c = L[0] if edge else L[2] if y < 9 else L[1]
        if not edge and 6 <= y <= 12 and 16 < x < W - 12: a = 110   # see-through middle
        else: a = 255
        if random.random() < 0.08 and not edge: c = L[3]
        px[x, y] = c + (a,)
    if x % 9 == 0 and 14 < x < W - 12:   # stitches
        for y in (5, 13): px[x, y] = (210, 190, 150, 255)
for y in range(2, 17):                   # iron buckle
    for x in range(1, 12):
        ring = x in (1, 2, 10, 11) or y in (2, 3, 15, 16)
        if ring: px[x, y] = ((150, 150, 160) if (x < 3 or y < 4) else (90, 90, 100)) + (255,)
for y in range(5, 14): px[6, y] = (180, 180, 190, 255)
for (x, y) in [(40 + i, 7 + (i % 3) // 2) for i in range(14)]: px[x, y] = (140, 18, 18, 235)   # blood smear
for dx in (44, 49, 52):
    for y in range(13, 13 + random.randint(3, 5)): px[dx, y] = (120, 12, 12, 230)
save(im, 'textures/gui/marks/titles/bounty_hunter.png')
# Slayer: torn crimson banner from an iron bar, skull + "Slayer" stitched in bone thread, cloth ~78% (67x25)
W, H = 67, 25; im = Image.new('RGBA', (W, H), (0, 0, 0, 0)); px = im.load()
for x in range(W):
    px[x, 0] = (60, 60, 68, 255); px[x, 1] = (120, 120, 132, 255); px[x, 2] = (40, 40, 46, 255)
for x in range(3, W - 3):
    bottom = 20 + int(3 * abs(math.sin(x * 0.7))) + (1 if x % 5 == 0 else 0)
    for y in range(3, min(H, bottom)):
        c = (150, 24, 24) if y < 12 else (128, 18, 18)
        if x in (3, W - 4): c = (90, 10, 10)
        px[x, y] = c + (199,)
for i, (x, y) in enumerate([(8, 8), (9, 7), (10, 7), (11, 8), (8, 9), (11, 9), (9, 10), (10, 10)]): px[x, y] = (236, 222, 190, 255)
txt = {'S': ['111', '100', '111', '001', '111'], 'l': ['1', '1', '1', '1', '1'], 'a': ['000', '110', '011', '101', '111'], 'y': ['101', '101', '111', '001', '111'],
       'e': ['111', '101', '111', '100', '111'], 'r': ['000', '111', '100', '100', '100']}
x0 = 17
for ch in 'Slayer':
    g = txt[ch]
    for j, row in enumerate(g):
        for i, b in enumerate(row):
            if b == '1': px[x0 + i, 7 + j] = (236, 222, 190, 255)
    x0 += len(g[0]) + 1
save(im, 'textures/gui/marks/titles/slayer.png')
# glyphs: Bounty Hunter = solid bone disc, dark cross-hairs cut in, red centre, dark outline, lit top-left (his change Dec 29);
# Slayer = skull (bone, dark red stitching). 7x7 each.
g = Image.new('RGBA', (14, 7), (0, 0, 0, 0)); q = g.load()
D = ['..ooo..', '.oLcBo.', 'oLLcBBo', 'occRcco', 'oBBcBSo', '.oBcSo.', '..ooo..']
CO = {'o': (40, 30, 24), 'L': (250, 242, 222), 'B': (236, 222, 190), 'S': (190, 170, 132), 'c': (52, 40, 32), 'R': (226, 40, 40)}
for j, row in enumerate(D):
    for i, ch in enumerate(row):
        if ch in CO: q[i, j] = CO[ch] + (255,)
S = ['.BBBBB.', 'BBBBBBB', 'BdBBBdB', 'BdBBBdB', '.BBrBB.', '.BrBrB.', '..BBB..']
for j, row in enumerate(S):
    for i, ch in enumerate(row):
        if ch == 'B': q[7 + i, j] = (236, 222, 190, 255)
        elif ch == 'd': q[7 + i, j] = (40, 24, 20, 255)
        elif ch == 'r': q[7 + i, j] = (150, 36, 34, 255)
save(g, 'textures/font/title_glyphs.png')
print('ok')
