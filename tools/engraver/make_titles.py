# SUPERSEDED Dec 30: the glyphs are now the final export (main channel ui/titles/export/title_glyph_*.png). Do not run.
# Title stand-ins (his spec Dec 29) until the final export: the two earned nameplates and the two 7x7 chat/TAB glyphs.
# Same file names and sizes as the export. Usage: python3 make_titles.py <assets/llfixes folder>
import sys, os, math, random
from PIL import Image
A = sys.argv[1]; random.seed(7)
def save(img, rel): p = os.path.join(A, rel); os.makedirs(os.path.dirname(p), exist_ok=True); img.save(p)
# The two earned nameplates are the approved art now (extract_nameplates.py); this makes only the chat/TAB glyphs.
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
