# Outfitter stand-in textures, cut from the approved wardrobe design renders (main chat, live-and-let/ui/outfitter, Dec 25)
# until the final export. Same idea as the export: a background plus every piece that changes, each with its own file.
# Usage: python3 make_textures.py <ref folder> <out folder>
#   ref folder: ui-build/outfitter-ref (03e-tabs-native, 04-list5-native, 09-balance-native, 07-statues-wip-native,
#               05b-bay-states, 10-confirm, 11-message-on-page, 11-message-types)
import sys, os, json
import numpy as np
from PIL import Image

REF, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
def load(n): return np.array(Image.open(os.path.join(REF, n)).convert('RGBA')).astype(np.int32)
def save(a, n):
    Image.fromarray(np.clip(a, 0, 255).astype('uint8'), 'RGBA').save(os.path.join(OUT, n + '.png'))
    sizes[n] = [a.shape[1], a.shape[0]]
def ds8(n):  # an 8x render with a 32 px (native) margin -> native
    return load(n)[256::8, 256::8][:352, :394]
sizes = {}

base = load('03e-tabs-native.png')        # wardrobe, Titles tab open, nothing else
lst = load('04-list5-native.png')         # + list frame and 5 price tags
bal = load('09-balance-native.png')       # + chat box, Buy bay, balance in the drawer
wip = load('07-statues-wip-native.png')   # Statues tab: the "Under construction" page
msg = ds8('11-message-on-page.png')       # message strip in the right drawer
dlg = ds8('10-confirm.png')               # buy confirm

def diffmask(a, b, t=24):
    return np.abs(a[:, :, :3] - b[:, :, :3]).sum(axis=2) > t

# ---- background: the base with the banner strip turned back into plain wood ----
BX = [72, 99, 126, 153, 180]               # banner left edges (22 wide, 27 apart)
bg = base.copy()
wood = base[66:77].copy()                  # wood rows just under the short banner tails
for i, x0 in enumerate(BX):
    src = x0 + 27 if i == 0 else x0       # under the open (long) red banner: take the purple column's wood
    for y in range(29, 77):
        bg[y, x0 - 1:x0 + 25] = wood[(y - 29) % 11, src - 1:src + 25]
save(bg, 'bg')

# ---- banners: short (closed) and long (open) for each tab ----
def colfill(m):   # opaque from the top of each column down to its last banner pixel (keeps the tail notch open)
    out = np.zeros_like(m)
    for x in range(m.shape[1]):
        ys = np.where(m[:, x])[0]
        if len(ys): out[:ys.max() + 1, x] = True
    return out
def rowfill(m):   # opaque across each row between its first and last tag pixel
    out = np.zeros_like(m)
    for y in range(m.shape[0]):
        xs = np.where(m[y])[0]
        if len(xs): out[y, xs.min():xs.max() + 1] = True
    return out
def profile(x0):   # per column: last row (from y 29) of the banner and its shadow, contiguous from the top, up to y 64
    a = base[29:65, x0 - 1:x0 + 25]
    m = diffmask(a, bg[29:65, x0 - 1:x0 + 25], 40)
    prof = []
    for x in range(m.shape[1]):
        r = 21
        for y in range(22, m.shape[0]):   # body rows are solid banner; walk down through the tail
            if m[y, x]: r = y
            else: break
        prof.append(r if m[10:22, x].any() or m[22, x] else -1)
    return prof
PROF = profile(126)   # the green banner: the cleanest outline against the wood
def cut(img, x0, extra):
    h = 36 + extra
    a = img[29:29 + h, x0 - 1:x0 + 25].copy()
    top = diffmask(img[29:40, x0 - 1:x0 + 25], bg[29:40, x0 - 1:x0 + 25], 40).any(axis=0)
    alpha = np.zeros((h, 26), np.int32)
    for x in range(26):
        if top[x] and PROF[x] >= 0: alpha[:PROF[x] + 1 + extra, x] = 255
    a[:, :, 3] = alpha
    return a
def lengthen(a):   # 12 more rows of banner body BELOW the icon (design Dec 30: the icon stays 8 px from the top in every
    body = a[23:26]  # state; only the length grows), keeping the 3-row dot rhythm. The screen draws any length from this
    out = np.concatenate([a[:26], body, body, body, body, a[26:]], axis=0)   # (rows above 36-10) plus the 10-row tail
    return out
def shorten(a):
    return np.concatenate([a[:4], a[16:]], axis=0)
names = ['titles', 'colors', 'joins', 'trails', 'statues']
long_red = cut(base, BX[0], 12)
long_grey = cut(wip, BX[4], 12)
for i, n in enumerate(names):
    if i == 0:
        lo = long_red; sh = shorten(long_red)
    else:
        sh = cut(base, BX[i], 0)
    sh = sh[:36]; lo = lengthen(sh)[:48]
    save(sh, 'tab_' + n)
    save(lo, 'tab_' + n + '_open')

# ---- list frame (gold rail, shelf, scroll track) and its knob ----
fr = lst.copy()
m = diffmask(lst, base)
fr[:, :, 3] = np.where(m, 255, 0)
fr[92:196, 78:198, 3] = 0                  # the tags
knob = lst[95:101, 198:206].copy()
fr[95:101, 198:206] = fr[105:111, 198:206]  # track under the knob
frame = fr[83:206, 70:210]
save(frame, 'list_frame')
save(knob, 'scroll_knob')

# ---- price tags: normal (from Merchant) and picked (from Pirate), text taken out ----
def tag_from(img, y0, x0, clean0, right0, w=120, h=21):
    row = img[y0:y0 + h]
    left = row[:, x0:x0 + 12]
    mid = row[:, clean0:clean0 + 12]
    right = row[:, right0:right0 + 9]
    out = np.concatenate([left] + [mid] * 9 + [right], axis=1)[:, :w]
    out = np.concatenate([out[:, :w - 9], right], axis=1)
    m = rowfill(diffmask(row[:, x0:x0 + w], base[y0:y0 + h, x0:x0 + w]))
    out[:, :, 3] = np.where(m, 255, 0)
    return out
save(tag_from(lst, 114, 79, 146, 191), 'tag')
save(tag_from(lst, 155, 81, 132, 193), 'tag_picked')
chk = lst[97:108, 181:192].copy()
save(chk, 'check')
# small coin from the Knight tag
sub = lst[136:152, 176:194]
g = (sub[:, :, 0] > 180) & (sub[:, :, 1] > 120) & (sub[:, :, 2] < 90)
ys, xs = np.where(g)
cy0, cx0 = ys.min() - 1, xs.min() - 1
coin = lst[136 + cy0:136 + cy0 + 11, 176 + cx0:176 + cx0 + 11].copy()
cm = diffmask(coin, lst[136 + cy0:136 + cy0 + 11, 176 + cx0 - 14:176 + cx0 - 3], 60)
for yy in range(11):
    for xx in range(11):
        if (xx - 5) ** 2 + (yy - 5) ** 2 > 33: coin[yy, xx, 3] = 0   # round: no tag colour in the corners
save(coin, 'coin')

# ---- chat preview box ----
box = bal[208:246, 76:202].copy()
inner = box[3:-3, 3:-3]
fill = np.median(inner.reshape(-1, 4), axis=0).astype(np.int32)
box[3:-3, 3:-3] = fill
save(box, 'chatbox')

# ---- buttons (from the bay states render, panel at native 72,250) ----
bay = load('05b-bay-states.png')
spans = [(48, 400), (448, 688), (736, 976), (1024, 1264), (1312, 1552), (1600, 1840), (1888, 2128), (2176, 2416), (2464, 2704)]
pan = [bay[a:b:8, 48:1120:8] for a, b in spans]
def btn(p, clean0, w=102, h=23):
    a = p[4:4 + h, 4:4 + w]
    left = a[:, :9]; right = a[:, w - 9:]
    mid = a[:, clean0 - 4:clean0 - 4 + 12]
    out = np.concatenate([left] + [mid] * 8 + [right], axis=1)
    return out[:, :w] if out.shape[1] >= w else out
for k, (i, c0) in {'buy': (1, 40), 'buy_hover': (2, 40), 'buy_pressed': (3, 41), 'buy_off': (4, 40),
                   'equip': (5, 16), 'equip_hover': (6, 16), 'unequip': (7, 16), 'unequip_hover': (8, 16)}.items():
    b = btn(pan[i], c0)
    b = np.concatenate([b[:, :96], pan[i][4:27, 100:106]], axis=1)
    save(b, 'btn_' + k)
save(pan[1][4:27, 108:131], 'undo_off')
save(pan[5][4:27, 108:131], 'undo')
save(pan[6][4:27, 108:131], 'undo_hover')

# ---- slider knob, and the track without it in the background ----
sk = base[268:279, 285:292].copy()
save(sk, 'slider_knob')
bg2 = np.array(Image.open(os.path.join(OUT, 'bg.png'))).astype(np.int32)
bg2[268:279, 285:292] = bg2[268:279, 270:277]
save(bg2, 'bg')

# ---- balance drawer: coin and number field ----
bd = bal[291:311, 95:177].copy()
fld = bd[3:17, 18:80]
f2 = np.median(fld[3:-3, 3:-3].reshape(-1, 4), axis=0).astype(np.int32)
bd[6:14, 21:76] = f2
save(bd, 'balance')

# ---- message strip in the right drawer ----
st = msg[289:317, 218:366].copy()
col = st[:, 128:129]
st[:, 12:126] = np.repeat(col, 114, axis=1)
save(st, 'strip')
icon_ok = msg[297:306, 232:242].copy()
save(icon_ok, 'icon_ok')
mt = load('11-message-types.png')
rows = [(208, 336), (576, 704), (944, 1072), (1312, 1440)]   # the cream bar of each panel (8x)
for k, (a, b) in zip(['info', 'warn', 'ok2', 'err'], rows):
    p = mt[a:b:8, 232:1260:8]
    # icon sits ~6 px in from the bar's left
    if k != 'ok2':
        save(p[3:12, 6:15].copy(), 'icon_' + k)

# ---- confirm dialog: parchment panel and its two buttons, text out ----
dg = dlg[124:205, 119:272].copy()
patch = dlg[145:176, 125:170]
ph, pw = patch.shape[:2]
for y in range(6, 75):
    for x in range(6, 147):
        dg[y, x] = patch[(y - 6) % ph, (x - 6) % pw]
save(dg, 'dialog')
def flatbtn(img, x0, y0, x1, y1, cleanx):
    a = img[y0:y1, x0:x1].copy()
    a[:, 4:-4] = np.repeat(a[:, cleanx - x0:cleanx - x0 + 1], a.shape[1] - 8, axis=1)
    return a
save(flatbtn(dlg, 129, 180, 193, 199, 133), 'dlg_cancel')
save(flatbtn(dlg, 200, 180, 263, 199, 204), 'dlg_buy')

# ---- Statues: the Under construction page ----
w = wip[86:266, 72:208].copy()
wm = rowfill(diffmask(w, base[86:266, 72:208]))
w[:, :, 3] = np.where(wm, 255, 0)
save(w, 'wip')

json.dump(sizes, open(os.path.join(OUT, 'sizes.json'), 'w'), indent=1)
print('ok', len(sizes))
