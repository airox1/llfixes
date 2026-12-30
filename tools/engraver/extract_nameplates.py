# SUPERSEDED Dec 30: the nameplates are now the final export (main channel ui/titles/export/*_nameplate.png). Do not run.
# Cut the approved earned nameplates out of the design renders (8x, magenta margin) as RGBA textures, recovering the
# see-through cloth/leather alpha from the daylight panel (sky is one colour per row): bounty-nameplate-v7, slayer-nameplate-v4.
import numpy as np, sys
from PIL import Image
def load(f): return np.array(Image.open(f).convert('RGB')).astype(float)[4::8, 4::8]
def sky(n, y): return n[y, 33]
def solve(n, box, transl):
    x0, y0, x1, y1 = box
    out = np.zeros((y1 - y0, x1 - x0, 4))
    for y in range(y0, y1):
        B = sky(n, y)
        for x in range(x0, x1):
            O = n[y, x]
            if np.abs(O - B).max() < 2: continue
            best = None
            for base, fixed_a in transl:
                if fixed_a is None:   # unknown alpha, known colour
                    den = np.array(base) - B
                    ok = np.abs(den) > 8
                    if not ok.any(): continue
                    a = ((O - B)[ok] / den[ok])
                    if a.std() < 0.03 and 0.05 < a.mean() < 0.97:
                        best = (np.array(base), a.mean()); break
                else:                 # known alpha, unknown colour
                    F = (O - (1 - fixed_a) * B) / fixed_a
                    if (F > -3).all() and (F < 258).all() and (base is None or np.abs(F - np.array(base)).max() < 6):
                        best = (np.clip(F, 0, 255), fixed_a); break
            if best is None: out[y - y0, x - x0] = list(O) + [255]
            else: out[y - y0, x - x0] = list(best[0]) + [best[1] * 255]
    return np.clip(np.round(out), 0, 255).astype('uint8')
bh = load(sys.argv[1]); sl = load(sys.argv[2])
# Bounty Hunter: leather tints with graded alpha, and the 0.62 drop shadow (black at 0.38)
LT_TOP, LT, LT_BOT = (104, 66, 36), (78, 46, 24), (56, 32, 16)
b = solve(bh, (44, 49, 146, 73), [(LT_TOP, None), (LT, None), (LT_BOT, None), ((0, 0, 0), None)])
for yy in range(71 - 49, 73 - 49):          # below the strap only the blood drip hangs (keep the name tag's plate out)
    for xx in range(b.shape[1]):
        r, g, bb, a = b[yy, xx]
        if not (r > 80 and g < 40 and bb < 40): b[yy, xx] = 0
# Slayer: opaque parts are exact colours; outline at 0.87, cloth at 0.62
OPAQ = {(236, 220, 192), (206, 186, 156), (60, 10, 14), (16, 4, 6), (168, 70, 62), (84, 28, 28), (190, 96, 86), (150, 132, 106), (90, 76, 58)}
def solve_sl(n, box):
    x0, y0, x1, y1 = box
    out = np.zeros((y1 - y0, x1 - x0, 4))
    for y in range(y0, y1):
        B = sky(n, y)
        for x in range(x0, x1):
            O = n[y, x]
            if np.abs(O - B).max() < 2: continue
            if tuple(int(v) for v in O) in OPAQ: out[y - y0, x - x0] = list(O) + [255]; continue
            F = (O - 0.13 * B) / 0.87
            if np.abs(F - np.array((30, 4, 8))).max() < 6: out[y - y0, x - x0] = [30, 4, 8, round(0.87 * 255)]; continue
            F = (O - 0.38 * B) / 0.62
            out[y - y0, x - x0] = list(np.clip(F, 0, 255)) + [round(0.62 * 255)]
    return np.clip(np.round(out), 0, 255).astype('uint8')
s = solve_sl(sl, (44, 49, 146, 80))
def crop(a):
    ys, xs = np.where(a[:, :, 3] > 0)
    return a[ys.min():ys.max() + 1, xs.min():xs.max() + 1], (xs.min(), ys.min())
b2, bo = crop(b); s2, so = crop(s)
print('bounty', b2.shape, bo, 'slayer', s2.shape, so)
Image.fromarray(b2, 'RGBA').save(sys.argv[3]); Image.fromarray(s2, 'RGBA').save(sys.argv[4])
