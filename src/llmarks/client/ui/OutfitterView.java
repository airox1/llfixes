package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.Anim;
import llmarks.client.hud.HudCanvas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// The Outfitter (his approved wardrobe design, Dec 25; built Dec 29): an open wardrobe. Left side: five banner tabs
// (titles, name colours, join messages, trails, statues), five price tags on a rail, a chat-style preview box, the
// Buy / Equip / Unequip bar with undo, and the balance in the left drawer. Right side: a mirror with your own 3D player,
// turned by a centred slider; the picked title and name colour show above your head and the trail at your feet.
// Messages show on a strip across the right drawer. Statues ship as the "Under construction" page (his call).
// Draws what the server sends (prices, states, balance) and never works out a price.
// Plain Java: OutfitterScreen wraps it in the game. Format: screens-link/outfitter-v1-format.txt.
public final class OutfitterView {
    public interface Host {
        void act(String action, JsonObject fields);

        // Draw the player model in the mirror (clip box, centre x, feet y, scale, turn in degrees). The preview draws a stand-in.
        void mirror(HudCanvas c, int x0, int y0, int x1, int y1, float cx, float feetY, float scale, float yawDeg, boolean walking);
    }

    static final String[] KIND_WORD = {"title", "name colour", "join message", "trail", "statue"};

    final Layout L;
    final Host host;
    JsonObject model;
    float ox, oy;
    int mouseX = -1000, mouseY = -1000, sw, sh;
    long now;

    String tab = "titles";
    String prevTab = null;
    long tabAt = -100000;
    final Map<String, String> picked = new HashMap<>();
    float scroll = 0, scrollTo = 0;
    float yaw = 0;            // -1..1 on the slider
    boolean draggingSlider, draggingScroll;
    String pressed;
    JsonObject confirm;       // the item waiting on "Buy this ...?"

    public OutfitterView(Layout layout, Host host) {
        this.L = layout;
        this.host = host;
    }

    // ---- model ----

    public void setModel(JsonObject m) {
        JsonObject prev = model;
        model = m;
        if (prev == null) {
            String t = str(m, "tab", "titles");
            tab = t;
        }
        long b = (long) num(m, "bal", 0);
        if (prev == null) { balFrom = b; balTo = b; balAt = -100000; }
        else if (b != balTo) { balFrom = shownBalance(now); balTo = b; balAt = now; }
        balAnim.set(b, now);
        if (m.has("undo") && m.get("undo").isJsonObject()) undoEnd = now + (long) num(obj(m, "undo"), "ms", 10000);
        else undoEnd = -1;
        wantOn = null;
        if (m.has("notice") && m.get("notice").isJsonObject()) setNotice(m.getAsJsonObject("notice"));
    }

    JsonObject notice;
    long noticeAt = -100000;
    JsonObject lastNoticeRef;

    public void setNotice(JsonObject n) {
        if (n != null && now - switchClickAt < 3000 && "ok".equals(str(n, "kind", ""))) { lastNoticeRef = n; return; }
        if (n != null && n != lastNoticeRef) {
            lastNoticeRef = n;
            notice = n;
            noticeAt = now;
        }
    }

    long balFrom, balTo, balAt = -100000;
    final llmarks.client.hud.ScreenBalance balAnim = new llmarks.client.hud.ScreenBalance();   // the HUD's +/- change animation (his test.13 note)

    long shownBalance(long t) {
        float p = Anim.clamp01((t - balAt) / 400f);
        float e = 1 - (1 - p) * (1 - p);
        return Math.round(balFrom + (balTo - balFrom) * (double) e);
    }

    long undoEnd = -1;

    boolean undoOpen() {
        return undoEnd > now;
    }

    List<JsonObject> items() {
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement e : arr(obj(model, "lists"), tab)) if (e.isJsonObject()) out.add(e.getAsJsonObject());
        return out;
    }

    JsonObject pickedItem() {
        List<JsonObject> it = items();
        if (it.isEmpty()) return null;
        String id = picked.get(tab);
        if (id != null) for (JsonObject o : it) if (id.equals(str(o, "id", ""))) return o;
        for (JsonObject o : it) if ("worn".equals(str(o, "state", ""))) return o;
        return it.get(0);
    }

    JsonObject worn(String t) {
        for (JsonElement e : arr(obj(model, "lists"), t)) {
            JsonObject o = e.getAsJsonObject();
            if ("worn".equals(str(o, "state", ""))) return o;
        }
        return null;
    }

    int tabIndex(String t) {
        JsonArray ids = obj(L.root, "tabs").getAsJsonArray("ids");
        for (int i = 0; i < ids.size(); i++) if (ids.get(i).getAsString().equals(t)) return i;
        return 0;
    }

    // ---- render ----

    public void render(HudCanvas c, int screenW, int screenH, int mx, int my, long now) {
        this.now = now;
        sw = screenW;
        sh = screenH;
        mouseX = mx;
        mouseY = my;
        JsonObject ct = L.obj("content");
        int cx0 = Layout.i(ct, "x0", 2), cy0 = Layout.i(ct, "y0", 1), cx1 = Layout.i(ct, "x1", 383), cy1 = Layout.i(ct, "y1", 348);
        ox = Math.round((screenW - (cx1 - cx0)) / 2f) - cx0;
        oy = Math.round((screenH - (cy1 - cy0)) / 2f) - cy0;
        scroll += (scrollTo - scroll) * 0.35f;
        if (Math.abs(scrollTo - scroll) < 0.3f) scroll = scrollTo;
        L.draw(c, "bg", ox, oy, 1f);
        drawMirror(c);
        drawTabs(c);
        if ("statues".equals(tab)) {
            JsonObject w = L.obj("wip");
            L.draw(c, "wip", ox + Layout.i(w, "x", 72), oy + Layout.i(w, "y", 86), 1f);
        } else {
            drawList(c);
            if (!"trails".equals(tab)) drawChatBox(c);   // a trail is seen in the mirror, not in chat
            drawBay(c);
        }
        drawBalance(c);
        drawTitleSwitch(c);
        // the message strip pops in over the drawer pull and its Show title switch (his test.14 note: the switch's
        // label showed through "Bought Moonbeam"), so it draws on a higher layer and covers it while it's up
        c.layer(300);
        drawStrip(c);
        c.endLayer();
        if (confirm != null) drawConfirm(c);
        else drawTooltip(c);
    }

    // banners: the open one hangs 12 px lower; switching slides the old one up and the new one down over 150 ms
    void drawTabs(HudCanvas c) {
        JsonObject t = L.obj("tabs");
        JsonArray ids = t.getAsJsonArray("ids"), xs = t.getAsJsonArray("x");
        int y = Layout.i(t, "y", 29), grow = Layout.i(t, "grow", 12);
        float p = Anim.easeOutCubic(Anim.clamp01((now - tabAt) / 150f));
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i).getAsString();
            int x = xs.get(i).getAsInt();
            float g;
            if (id.equals(tab)) g = prevTab == null ? 1 : p;
            else if (id.equals(prevTab)) g = 1 - p;
            else g = 0;
            boolean hover = confirm == null && overRect(x + 1, y, 23, 36 + (id.equals(tab) ? grow : 0));
            // design Dec 30: the icon stays 8 px below the ribbon's top in every state; only the length grows downward
            int len = 36 + Math.round(g * grow);
            if (g <= 0.01f && hover) len = 38;
            drawRibbon(c, id, ox + x, oy + y, len);
        }
    }

    // a ribbon of any length from 36 to 48: its top (with the icon) from the long texture, then the 10-row tail under it
    void drawRibbon(HudCanvas c, String id, float x, float y, int len) {
        String t = L.tex("tab_" + id + "_open");
        int tail = 10, top = len - tail;
        c.sprite(t, x, y, 0, 0, 26, top, 26, 48, 1f, 1f, 0xFFFFFF);
        c.sprite(t, x, y + top, 0, 48 - tail, 26, tail, 26, 48, 1f, 1f, 0xFFFFFF);
    }

    final java.util.Set<String> cut = new java.util.HashSet<>();   // tags whose label didn't fit (their tooltip names them)

    // price tags hang on the rail; the picked one sits 2 px out with brighter stitching
    void drawList(HudCanvas c) {
        JsonObject lf = L.obj("list_frame"), ls = L.obj("list");
        L.draw(c, "list_frame", ox + Layout.i(lf, "x", 70), oy + Layout.i(lf, "y", 83), 1f);
        int x0 = Layout.i(ls, "x0", 78), y0 = Layout.i(ls, "y0", 92), x1 = Layout.i(ls, "x1", 198), y1 = Layout.i(ls, "y1", 196);
        int tx = Layout.i(ls, "tag_x", 79), ty = Layout.i(ls, "tag_y", 93), pitch = Layout.i(ls, "pitch", 21);
        List<JsonObject> it = items();
        JsonObject pk = pickedItem();
        long bal = (long) num(model, "bal", 0);
        c.clip((int) (ox + x0), (int) (oy + y0), (int) (ox + x1), (int) (oy + y1));
        List<float[]> cords = new ArrayList<>();
        cut.clear();
        for (int i = 0; i < it.size(); i++) {
            JsonObject o = it.get(i);
            float y = ty + i * pitch - scroll;
            if (y > y1 || y + 21 < y0) continue;
            boolean isPicked = o == pk;
            boolean hover = !isPicked && confirm == null && overRect(x0, Math.max(y0, y), x1 - x0 - 2, 20) && overRect(x0, y0, x1 - x0, y1 - y0);
            float x = tx + (isPicked ? Layout.i(ls, "picked_dx", 2) : hover ? 1 : 0);
            float yy = y + (isPicked ? Layout.i(ls, "picked_dy", -1) : 0);
            L.draw(c, isPicked ? "tag_picked" : "tag", ox + x, oy + yy, 1f);
            cords.add(new float[]{x, y + (isPicked ? 10 : 9)});
            String st = str(o, "state", "buy");
            boolean locked = "locked".equals(st);
            int col = labelColour(o);
            if (locked) col = Anim.lerpRgb(col, 0x6E5E4E, 0.45f);
            String label = label(o);
            int right = Layout.i(ls, "right", 110);
            String side;
            int sideW;
            long price = (long) num(o, "price", 0);
            if ("worn".equals(st)) { side = null; sideW = 13; }
            else if ("owned".equals(st)) { side = "Owned"; sideW = c.width(side) + 3; }
            else if (locked) { side = "Earned"; sideW = c.width(side) + 3; }
            else { side = Anim.commas(price); sideW = c.width(side) + 14; }
            int room = right - Layout.i(ls, "text_x", 12) - sideW - 2;
            String full = label;
            label = fit(c, label, room);
            if (!label.equals(full)) cut.add(str(o, "id", ""));
            // the picked tag's art already sits 1 px lower inside its texture, so its text stays on the tag's own line
            // (moving it up with the tag made it touch the top stitching: his test.13 note)
            float ty0 = y + Layout.i(ls, "text_y", 5);
            c.text(label, ox + x + Layout.i(ls, "text_x", 12) + (isPicked ? 1 : 0), oy + ty0, 0xFF000000 | col);
            float ry = oy + ty0;
            if ("worn".equals(st)) L.draw(c, "check", ox + x + Layout.i(ls, "check_x", 102), oy + y + Layout.i(ls, "check_y", 4), 1f);
            else if ("owned".equals(st) || locked) c.text(side, ox + x + right - c.width(side), ry, 0xFFA89A86);
            else {
                int pr = Layout.i(ls, "price_right", 99);
                c.text(side, ox + x + pr - c.width(side), ry, price > bal ? 0xFFF05050 : 0xFFF6CE5C);
                L.draw(c, "coin", ox + x + Layout.i(ls, "coin_x", 101), oy + y + Layout.i(ls, "coin_y", 4), 1f);
            }
        }
        c.endClip();
        // each tag's cord runs on to the tag rod (moved 3 px left to continue the rail's bracket: design Dec 30)
        int rodRight = Layout.i(ls, "rod_right", 75);
        c.clip((int) (ox + rodRight), (int) (oy + y0), (int) (ox + x1), (int) (oy + y1));
        for (float[] cd : cords) c.fill(ox + rodRight, oy + cd[1], Math.round(cd[0] - rodRight), 1, 0xFFCEBA96);
        c.endClip();
        // scroll knob: only when the list is longer than five tags
        JsonObject sc = L.obj("scroll");
        float max = maxScroll();
        int ky0 = Layout.i(sc, "y0", 95), ky1 = Layout.i(sc, "y1", 189);
        float kp = max <= 0 ? 0 : scroll / max;
        L.draw(c, "scroll_knob", ox + Layout.i(sc, "x", 198), oy + ky0 + Math.round(kp * (ky1 - ky0 - 6)), 1f);
    }

    float maxScroll() {
        JsonObject ls = L.obj("list");
        int n = items().size(), pitch = Layout.i(ls, "pitch", 21);
        int view = Layout.i(ls, "y1", 196) - Layout.i(ls, "tag_y", 93);
        return Math.max(0, n * pitch - view + 2);
    }

    String label(JsonObject o) {
        switch (tab) {
            case "titles": return "[" + str(o, "name", "") + "]";
            case "joins": {   // the line without your name, so the tag shows what's different
                String t = str(o, "text", "");
                if (t.startsWith("{name} ")) t = "..." + t.substring(7);
                return t.replace("{name}", "...");
            }
            default: return str(o, "name", "");
        }
    }

    int labelColour(JsonObject o) {
        if ("colors".equals(tab)) return rgbOf(o, 0xFFFFFF);
        if ("joins".equals(tab)) return 0xFFFF55;
        return 0xF0E6D2;
    }

    String me() {
        return str(model, "me", "You");
    }

    // ---- preview box: how it reads in chat ----

    void drawChatBox(HudCanvas c) {
        JsonObject b = L.obj("chatbox");
        int bx = Layout.i(b, "x", 76), by = Layout.i(b, "y", 208);
        L.draw(c, "chatbox", ox + bx, oy + by, 1f);
        JsonObject pk = pickedItem();
        if (pk == null) return;
        float x = ox + bx + Layout.i(b, "text_x", 4), y = oy + by + Layout.i(b, "text_y", 5);
        int w = Layout.i(b, "w", 118);
        JsonObject wornTitle = worn("titles"), wornColour = worn("colors");
        int nameCol = wornColour != null ? rgbOf(wornColour, 0xFFFFFF) : 0xFFFFFF;
        List<String[]> segs = new ArrayList<>();   // text, colour
        switch (tab) {
            case "titles": {
                addTitle(segs, pk);
                segs.add(new String[]{me(), hex(nameCol)});
                segs.add(new String[]{": Hello!", hex(0xFFFFFF)});
                break;
            }
            case "colors": {
                if (wornTitle != null) addTitle(segs, wornTitle);
                segs.add(new String[]{me(), hex(rgbOf(pk, 0xFFFFFF))});
                segs.add(new String[]{": Hello!", hex(0xFFFFFF)});
                break;
            }
            case "joins":
                segs.add(new String[]{str(pk, "text", "").replace("{name}", me()), hex(0xFFFF55)});
                break;
            default:
                segs.add(new String[]{str(pk, "name", "") + ": ", hex(0xF0E6D2)});
                segs.add(new String[]{str(pk, "tip", ""), hex(0xAAAAAA)});
        }
        // lay the segments out word by word, wrapping at the box width (3 lines)
        int lines = Layout.i(b, "lines", 3), line = 0;
        float cx = 0;
        List<Object[]> words = new ArrayList<>();
        for (String[] s : segs) {
            String[] ws = s[0].split("(?<= )");
            for (String wd : ws) words.add(new Object[]{wd, Integer.parseInt(s[1], 16)});
        }
        int totalLines = 1;
        float tcx = 0;
        for (Object[] wd : words) {
            int ww = c.width(((String) wd[0]).trim());
            if (tcx > 0 && tcx + ww > w) { totalLines++; tcx = 0; }
            tcx += c.width((String) wd[0]);
        }
        float top = y + Math.max(0, (lines - Math.min(lines, totalLines)) * 10 / 2f);
        for (Object[] wd : words) {
            String s = (String) wd[0];
            int ww = c.width(s.trim());
            if (cx > 0 && cx + ww > w) { line++; cx = 0; if (line >= lines) break; s = s.trim().isEmpty() ? "" : s; }
            c.text(s, Math.round(x + cx), Math.round(top + line * 10), 0xFF000000 | (Integer) wd[1]);
            cx += c.width(s);
        }
    }

    // a title as it shows in chat: Marks titles in grey brackets, earned ones with their glyph and their own bracket colour
    static void addTitle(List<String[]> segs, JsonObject t) {
        String id = str(t, "id", "");
        int title = rgbOf(t, 0xFFFFFF), br = 0xAAAAAA;
        String glyph = null;
        if ("bounty_hunter".equals(id)) { glyph = "\ue7a0"; br = 0xA46E42; title = 0xECDEBE; }
        else if ("slayer".equals(id)) { glyph = "\ue7a1"; br = 0x962422; title = 0xE24038; }
        if (glyph != null) segs.add(new String[]{glyph + " ", hex(0xFFFFFF)});
        segs.add(new String[]{"[", hex(br)});
        segs.add(new String[]{str(t, "name", ""), hex(title)});
        segs.add(new String[]{"] ", hex(br)});
    }

    // ---- the button bar ----

    String mainState(JsonObject pk) {
        if (pk == null) return "none";
        String st = str(pk, "state", "buy");
        if ("worn".equals(st)) return "colors".equals(tab) && "white".equals(str(pk, "id", "")) ? "wearing" : "unequip";
        if ("owned".equals(st)) return "equip";
        if ("locked".equals(st)) return "locked";
        return (long) num(pk, "price", 0) > (long) num(model, "bal", 0) ? "poor" : "buy";
    }

    void drawBay(HudCanvas c) {
        JsonObject m = L.obj("btn_main"), u = L.obj("btn_undo");
        int bx = Layout.i(m, "x", 76), by = Layout.i(m, "y", 254);
        JsonObject pk = pickedItem();
        String st = mainState(pk);
        boolean hover = confirm == null && over(m), down = hover && "main".equals(pressed);
        String tex;
        switch (st) {
            case "buy": tex = down ? "btn_buy_pressed" : hover ? "btn_buy_hover" : "btn_buy"; break;
            case "equip": tex = hover ? "btn_equip_hover" : "btn_equip"; break;
            case "unequip": tex = hover ? "btn_unequip_hover" : "btn_unequip"; break;
            default: tex = "btn_buy_off";
        }
        int dy = down ? 1 : 0;
        L.draw(c, tex, ox + bx, oy + by + dy, 1f);
        float ty = oy + by + Layout.i(m, "label_y", 8) + dy;
        int w = Layout.i(m, "w", 102);
        switch (st) {
            case "buy":
            case "poor": {
                long price = (long) num(pk, "price", 0);
                c.text("Buy", ox + bx + Layout.i(m, "label_x", 12), ty, "poor".equals(st) ? 0xFFA8A49C : 0xFFF2EEE0);
                String p = Anim.commas(price);
                c.text(p, ox + bx + Layout.i(m, "price_right", 75) - c.width(p), ty, "poor".equals(st) ? 0xFFF05050 : 0xFFF6CE5C);
                L.draw(c, "coin", ox + bx + Layout.i(m, "coin_x", 79), oy + by + Layout.i(m, "coin_y", 6) + dy, 1f);
                break;
            }
            case "equip": Layout.textCentred(c, "Equip", ox + bx + w / 2f, ty + 4, 0xF2EEE0, 0x2A1C12); break;
            case "unequip": Layout.textCentred(c, "Unequip", ox + bx + w / 2f, ty + 4, 0xF2EEE0, 0x3A1410); break;
            case "wearing": Layout.textCentred(c, "Wearing", ox + bx + w / 2f, ty + 4, 0xA8A49C, 0x303030); break;
            case "locked": Layout.textCentred(c, "Earned only", ox + bx + w / 2f, ty + 4, 0xA8A49C, 0x303030); break;
            default:
        }
        boolean uo = undoOpen();
        boolean uh = uo && confirm == null && over(u);
        L.draw(c, !uo ? "undo_off" : uh ? "undo_hover" : "undo", ox + Layout.i(u, "x", 180), oy + Layout.i(u, "y", 254) + (uh && "undo".equals(pressed) ? 1 : 0), 1f);
    }

    // ---- mirror ----

    void drawMirror(HudCanvas c) {
        JsonObject mr = L.obj("mirror");
        int x0 = Layout.i(mr, "x0", 232), y0 = Layout.i(mr, "y0", 50), x1 = Layout.i(mr, "x1", 345), y1 = Layout.i(mr, "y1", 257);
        float cx = ox + Layout.i(mr, "cx", 289), feet = oy + Layout.i(mr, "feet", 250);
        if (!"statues".equals(tab)) {
            host.mirror(c, (int) ox + x0, (int) oy + y0, (int) ox + x1, (int) oy + y1, cx, feet, Layout.f(mr, "scale", 64), yaw * 180f, "trails".equals(tab));
            drawTrail(c, cx, feet, x0, y0, x1, y1);
            drawPlate(c, cx, oy + Layout.i(mr, "plate_y", 118));
        }
        // the slider knob (track is in the background)
        JsonObject s = L.obj("slider");
        int sx0 = Layout.i(s, "x0", 247), sx1 = Layout.i(s, "x1", 326), kw = Layout.i(s, "knob_w", 7);
        float kx = sx0 + (yaw + 1) / 2f * (sx1 - sx0 - kw);
        L.draw(c, "slider_knob", ox + Math.round(kx), oy + Layout.i(s, "y", 268), 1f);
    }

    // ---- "Show title" switch on the right drawer (his design, Dec 30) ----
    // Shows or hides your own title above your name tag for everyone (/marks title on|off): it stays worn, chat and TAB
    // keep it. On every tab. Server side: model.titleHidden + title_show / title_hide.
    // Animation (design): knob pressed 3 frames, then slides 6 frames ease-out cubic to 1 px past the end, back over 2;
    // 40 ms frames. The lining follows the knob. A click mid-slide retargets from where the knob is.

    static final int SW_OFF = 4, SW_ON = 16, FRAME = 40;
    float knobFrom = -1, knobTo = -1;
    long knobAt = -100000;
    Boolean wantOn;          // what the last click asked for, until the server's model answers
    long switchClickAt = -100000;

    boolean titleHidden() {
        return model != null && model.has("titleHidden") && model.get("titleHidden").getAsBoolean();
    }

    boolean switchOn() {
        return wantOn != null ? wantOn : !titleHidden();
    }

    // the knob's x on the plate now (whole pixels), and whether it is in its pressed frames
    float knobX() {
        float target = switchOn() ? SW_ON : SW_OFF;
        if (knobTo < 0) { knobFrom = knobTo = target; }
        if (knobTo != target) { knobFrom = knobNow(); knobTo = target; knobAt = now; }
        return knobNow();
    }

    float knobNow() {
        long f = (now - knobAt) / FRAME;            // whole 40 ms frames
        if (f < 3) return knobFrom;                 // pressed
        float dir = Math.signum(knobTo - knobFrom), over = knobTo + dir;
        if (f < 9) {                                // slide, ease-out cubic, to 1 px past the end
            float p = (f - 2) / 6f, e = 1 - (1 - p) * (1 - p) * (1 - p);
            return Math.round(knobFrom + (over - knobFrom) * e);
        }
        if (f < 11) {                               // ease back
            float p = (f - 8) / 2f, e = 1 - (1 - p) * (1 - p);
            return Math.round(over + (knobTo - over) * e);
        }
        return knobTo;
    }

    boolean knobPressed() {
        return (now - knobAt) / FRAME < 3 && now - switchClickAt < 3 * FRAME;
    }

    boolean overSwitch() {
        JsonObject w = L.obj("title_switch");
        int cx = Layout.i(w, "cx", 291), cy = Layout.i(w, "cy", 301);
        return overRect(cx + 13, cy - 5, 28, 12) || overRect(cx - 41, cy - 5, 52, 11);
    }

    void drawTitleSwitch(HudCanvas c) {
        if (model == null) return;
        JsonObject w = L.obj("title_switch");
        int cx = Layout.i(w, "cx", 291), cy = Layout.i(w, "cy", 301);
        L.draw(c, "right_drawer_pull_cover", ox + cx - 9, oy + cy - 4, 1f);
        c.text(str(w, "label", "Show title"), ox + cx - 41, oy + cy - 4, 0xFFFFFFFF);
        boolean h = confirm == null && overSwitch();
        float px = ox + cx + 13, py = oy + cy - 5;
        L.draw(c, h ? "title_switch_plate_hover" : "title_switch_plate", px, py, 1f);
        float kx = knobX();
        int show = Math.max(0, Math.min(15, Math.round(kx) + 3 - 6));   // the lining shows up to knob x + 3
        if (show > 0) c.sprite(L.tex("title_switch_lining_on"), px + 6, py + 4, 0, 0, show, 3, 15, 3, 1f, 1f, 0xFFFFFF);
        String k = knobPressed() ? "title_switch_knob_pressed" : h ? "title_switch_knob_hover" : "title_switch_knob";
        L.draw(c, k, px + Math.round(kx), py + 2, 1f);
    }

    void clickSwitch() {
        boolean on = !switchOn();
        wantOn = on;
        switchClickAt = now;
        knobFrom = knobNow();
        knobTo = on ? SW_ON : SW_OFF;
        knobAt = now;
        host.act(on ? "title_show" : "title_hide", new JsonObject());
    }

    // the name tag above your head as others will see it: title line (Marks titles) and your name in its colour
    void drawPlate(HudCanvas c, float cx, float y) {
        JsonObject title = "titles".equals(tab) ? pickedItem() : worn("titles");
        if (title != null && !switchOn() && "worn".equals(str(title, "state", ""))) title = null;   // hidden above your name
        JsonObject colour = "colors".equals(tab) ? pickedItem() : worn("colors");
        String name = me();
        int nc = colour == null ? 0xFFFFFF : rgbOf(colour, 0xFFFFFF);
        int nw = c.width(name);
        if (title != null && "marks".equals(str(title, "kind", "marks"))) {
            String t = str(title, "name", "");
            int tw = c.width(t);
            int w = Math.max(nw, tw) + 2;
            c.fill(Math.round(cx - w / 2f), y - 11, w, 20, 0x40000000);
            c.text(t, Math.round(cx - tw / 2f), y - 10, 0xFF000000 | rgbOf(title, 0xFFFFFF), 0x00000000);
        } else {
            c.fill(Math.round(cx - nw / 2f) - 1, y - 1, nw + 2, 10, 0x40000000);
            if (title != null && "earned".equals(str(title, "kind", ""))) {
                // the earned nameplate art, as it shows above your name tag in the world
                String id = str(title, "id", "");
                // w, h, left from the name's centre, top from the name's top: the same as TitleTags.PLATES (the approved renders)
                int[] wh = "slayer".equals(id) ? new int[]{67, 21, -34, -24} : "bounty_hunter".equals(id) ? new int[]{96, 21, -48, -23} : null;
                if (wh != null) c.sprite("titles/" + id, Math.round(cx) + wh[2], y + wh[3], 0, 0, wh[0], wh[1], wh[0], wh[1], 1f, 1f, 0xFFFFFF);
                else {
                    String t = str(title, "name", "");
                    c.text(t, Math.round(cx - c.width(t) / 2f), y - 11, 0xFF000000 | rgbOf(title, 0xECDEBE), 0x00000000);
                }
            }
        }
        c.text(name, Math.round(cx - nw / 2f), y, 0xFF000000 | nc, 0x00000000);
    }

    // the trail at your feet in the mirror, with the game's own particle sprites (you walk on the spot on the Trails tab)
    record Trail(String[] tex, int[] rgb, boolean falls, float rise) {}

    static Trail trailOf(String id, String particle) {
        String[] sga = new String[26];
        for (int i = 0; i < 26; i++) sga[i] = "sga_" + (char) ('a' + i);
        if (id.startsWith("t_")) id = id.substring(2);   // the server's ids are t_sprout, t_glyphs... (his test.13: missing-texture squares)
        switch (id) {
            case "sprout": return new Trail(new String[]{"glint"}, new int[]{0xFFFFFF}, false, 18);
            case "embers": return new Trail(new String[]{"flame", "flame", "generic_2"}, new int[]{0xFFFFFF, 0xFFFFFF, 0x9A9A9A}, false, 24);
            case "bubbles": return new Trail(new String[]{"bubble"}, new int[]{0xFFFFFF}, false, 26);
            case "snowfall": return new Trail(new String[]{"generic_1", "generic_2"}, new int[]{0xFFFFFF}, true, 28);
            case "glyphs": return new Trail(sga, new int[]{0xE6E6FF, 0xD8CCFF, 0xFFFFFF}, false, 22);
            case "ash": return new Trail(new String[]{"generic_0", "generic_1"}, new int[]{0x5A5A5A, 0x787878, 0x404040}, true, 26);
            case "weeping": return new Trail(new String[]{"drip_hang"}, new int[]{0x8208F5}, true, 14);
            case "wildflowers": return new Trail(new String[]{"glint"}, new int[]{0xFFFFFF}, false, 0);
            case "notes": return new Trail(new String[]{"note"}, new int[]{0x5AE05A, 0xF05AB4, 0x5AB4F0, 0xF0D25A, 0xFF7A3C}, false, 26);
            default: {
                String n = particle.contains(":") ? particle.substring(particle.indexOf(':') + 1) : particle;
                // a particle's name isn't always its sprite's: map the vanilla ones the Outfitter sells, else a plain puff
                n = switch (n) {
                    case "happy_villager" -> "glint";
                    case "small_flame" -> "flame";
                    case "bubble_pop" -> "bubble_pop_0";
                    case "snowflake", "white_ash", "smoke", "" -> "generic_1";
                    case "enchant" -> "sga_e";
                    case "falling_obsidian_tear", "dripping_obsidian_tear" -> "drip_hang";
                    case "heart", "note", "flame", "glint", "bubble", "angry", "lava", "nautilus", "soul_fire_flame", "critical_hit", "enchanted_hit", "damage", "glow" -> n;
                    default -> "generic_0";
                };
                return new Trail(new String[]{n}, new int[]{0xFFFFFF}, false, 20);
            }
        }
    }

    // Snowfall: crisp white six-armed flakes in three sizes that turn as they fall (2 px per texel in the mirror).
    static final String[][] FLAKES = {
            {"..#..", ".#.#.", "#.#.#", ".#.#.", "..#.."},
            {"#.#", ".#.", "#.#"},
            {".#.", "###", ".#."}};

    void snowflake(HudCanvas c, int x, int y, int size, float a, long t) {
        String[] f = FLAKES[(int) ((size + t / 260) % FLAKES.length)];
        int h = f.length;
        for (int j = 0; j < h; j++)   // a cool blue-grey edge first, so white flakes read on the pale mirror glass
            for (int i = 0; i < f[j].length(); i++)
                if (f[j].charAt(i) == '#') c.fill(x + (i - h / 2) * 2 + 1, y + (j - h / 2) * 2 + 1, 2, 2, Anim.argb(a * 0.8f, 0x6F87A2));
        for (int j = 0; j < h; j++)
            for (int i = 0; i < f[j].length(); i++)
                if (f[j].charAt(i) == '#') {
                    boolean centre = i == f[j].length() / 2 && j == h / 2;
                    c.fill(x + (i - h / 2) * 2, y + (j - h / 2) * 2, 2, 2, Anim.argb(a, centre ? 0xFFFFFF : 0xDCEBFF));
                }
    }

    // Ash: dark grey flakes with a lit edge that tumble as they drift down, a few still glowing at one corner.
    void ashFlake(HudCanvas c, int x, int y, int kind, float a, long t) {
        boolean flip = (t / 180) % 2 == 0;
        int w = flip ? 3 : 2, h = flip ? 2 : 3;
        c.fill(x, y, w * 2, h * 2, Anim.argb(a, 0x3A3A3A));
        c.fill(x, y, w * 2, 2, Anim.argb(a, 0x6E6E6E));
        if (kind == 0) c.fill(x + (w - 1) * 2, y + (h - 1) * 2, 2, 2, Anim.argb(a * (0.6f + 0.4f * (float) Math.sin(t / 90.0)), 0xFF7A2C));
    }

    void drawTrail(HudCanvas c, float cx, float feet, int x0, int y0, int x1, int y1) {
        JsonObject t = "trails".equals(tab) ? pickedItem() : worn("trails");
        if (t == null) return;
        Trail tr = trailOf(str(t, "id", ""), str(t, "particle", ""));
        c.clip((int) ox + x0, (int) oy + y0, (int) ox + x1, (int) oy + y1);
        // His test.13 note: a trail should trail behind you, not play in place. You walk on the spot in the mirror, so each
        // particle starts at your feet and drifts away behind you as it ages: sideways when you're turned (the slider), and
        // a little up the mirror, smaller and fainter, when you face out of it (behind you is then away from the glass).
        // His test.14 note: they were too small to see next to you, so sprites are drawn at 2x (a particle is about a
        // fifth of a block beside a two-block player); Snowfall and Ash get their own flakes instead of plain puffs.
        double yr = Math.toRadians(yaw * 180f);
        float side = (float) Math.sin(yr), depth = (float) Math.cos(yr);
        String kind = str(t, "id", "");
        if (kind.startsWith("t_")) kind = kind.substring(2);
        int n = "snowfall".equals(kind) || "ash".equals(kind) || "bubbles".equals(kind) ? 14 : "glyphs".equals(kind) ? 6 : 10;
        for (int i = 0; i < n; i++) {
            long seed = i * 7919L + 17;
            float life = 1300 + (seed % 500);
            float age = ((now + seed * 13) % (long) life) / life;
            if ("bubbles".equals(kind) || "glyphs".equals(kind) || "wildflowers".equals(kind))
                age = ((now % 1600L) / 1600f + i / (float) n) % 1f;   // evenly spread, one spawning as another goes
            float back = age * 34;   // how far behind you it has drifted (GUI px)
            float jitter = ((seed * 31 % 11) - 5) + (float) Math.sin((now + seed) / 340.0) * 1.5f;
            float px = cx + side * back + jitter * (0.5f + Math.abs(depth) * 0.5f);
            float lift = tr.falls() ? (0.5f - age) * 10 : age * tr.rise() * 0.5f;   // a trail stays low; falling ones settle
            float py = feet - 2 - lift - Math.max(0, depth) * back * 0.18f + (seed % 3);
            int col = tr.rgb()[i % tr.rgb().length];
            float a = age < 0.12f ? age / 0.12f : 1 - (age - 0.12f) / 0.88f;
            a *= 1 - Math.max(0, depth) * age * 0.4f;
            a = Math.max(0, a);
            // his approved flakes (Dec 31): one of the eight sprites per particle, as in game
            if ("snowfall".equals(kind)) {   // his test.16 note: from the feet out behind you, a small puff up then settling
                float sy = feet - 4 - (float) Math.sin(Math.min(1f, age * 1.6f) * Math.PI) * 9;
                c.particle("llfixes:snow_flake_" + (seed * 5 % 8), Math.round(px) - 8, Math.round(sy) - 8, 0xFFFFFF, a, 2f);
                continue;
            }
            if ("ash".equals(kind)) { c.particle("llfixes:ash_flake_" + (seed * 3 % 8), Math.round(px) - 8, Math.round(py - age * 14) - 8, 0xFFFFFF, a, 2f); continue; }
            // part 2 (his spec, Jan 2), same sprites as in game
            if ("bubbles".equals(kind)) {   // rise from the feet with a wobble, then pop_0-2 at the end; no fade
                int[] pick = {0, 0, 1, 1, 2, 3};
                float wob = (float) Math.sin(age * 9 + seed) * 2.5f;
                float by = feet - 6 - (1 - (1 - age) * (1 - age)) * 44;   // rises about 0.8 block, slowing
                String sp = age < 0.8f ? "llfixes:bubble_" + pick[(int) (seed % 6)] : "llfixes:pop_" + Math.min(2, (int) ((age - 0.8f) / 0.2f * 3));
                c.particle(sp, Math.round(px + wob) - 8, Math.round(by) - 8, 0xFFFFFF, 1f, 2f);
                continue;
            }
            if ("glyphs".equals(kind)) {   // waist height, rising slowly, glitching now and then, fading over the second half
                int letter = (int) (seed * 7 % 26);
                boolean gl = ((now / 50 + seed * 3) % 8) == 0;
                float ga = age < 0.5f ? 1f : Math.max(0f, 1f - (age - 0.5f) / 0.5f);
                float gy = feet - 6 - (seed % 3) * 2 - (1 - (float) Math.pow(0.94, age * 30)) * 30;   // from the feet, rising slowly
                float gx = cx + side * (8 + age * 70 + (1 - (float) Math.pow(0.94, age * 30)) * 14) + ((seed * 31 % 11) - 5) * 1.5f;
                c.particle("llfixes:glyph_" + (char) ('a' + letter) + "_" + (gl ? 1 : 0), Math.round(gx) - 8, Math.round(gy) - 8, 0xFFFFFF, ga, 2f);
                continue;
            }
            if ("wildflowers".equals(kind)) {   // left on the ground as you walk: about 1 in 3 standing, the rest flat
                float fa = age < 0.72f ? 1f : Math.max(0f, 1f - (age - 0.72f) / 0.28f);
                float fb = 4 + age * 56, fx = cx + side * fb + ((seed * 31 % 11) - 5) * 1.5f;   // the ground slides back as you walk
                float fy = feet - Math.max(0, depth) * fb * 0.18f;
                if (seed % 3 == 0) c.particle("llfixes:wildflower_stand_" + (seed % 4), Math.round(fx) - 16, Math.round(fy) - 32, 0xFFFFFF, fa, 4f);
                else c.particle("llfixes:wildflower_" + (seed % 6) + "_" + (age < 0.08f ? 0 : 1), Math.round(fx) - 8, Math.round(fy) - 11, 0xFFFFFF, fa, 2f);
                continue;
            }
            String tex = tr.tex()[(int) ((seed / 7) % tr.tex().length)];
            c.particle(tex, Math.round(px) - 8, Math.round(py) - 8, col, a, 2f);
        }
        c.endClip();
    }

    // ---- balance in the left drawer ----

    void drawBalance(HudCanvas c) {
        JsonObject b = L.obj("balance");
        int bx = Layout.i(b, "x", 95), by = Layout.i(b, "y", 291);
        L.draw(c, "balance", ox + bx, oy + by, 1f);
        float tx = ox + bx + Layout.i(b, "text_x", 23), ty = oy + by + Layout.i(b, "text_y", 6);
        if (balAnim.width(c) > 54) { c.text(fit(c, Anim.commas(balTo), 54), tx, ty, 0xFFF2EEE0); return; }
        balAnim.draw(c, null, tx + balAnim.width(c), ty, 0xF2EEE0, -1, now);
    }

    // ---- message strip across the right drawer: pops in, stays 4 s ----

    void drawStrip(HudCanvas c) {
        if (notice == null) return;
        long age = now - noticeAt;
        long hold = 4000 + (long) Math.max(0, (c.width(str(notice, "text", "")) - 104) * 25);
        if (age > hold) return;
        JsonObject s = L.obj("strip");
        int sx = Layout.i(s, "x", 218), sy = Layout.i(s, "y", 289);
        float pop = age < 120 ? Anim.easeOutCubic(age / 120f) : age > hold - 200 ? 1 - (age - (hold - 200)) / 200f : 1;
        if (pop <= 0.02f) return;
        int hshow = Math.max(1, Math.round(28 * pop));
        c.clip((int) (ox + sx), (int) (oy + sy + (28 - hshow) / 2), (int) (ox + sx + 148), (int) (oy + sy + (28 + hshow) / 2));
        L.draw(c, "strip", ox + sx, oy + sy, 1f);
        String kind = str(notice, "kind", "info");
        int col;
        String icon;
        switch (kind) {
            case "ok": col = 0x2E7A2E; icon = "icon_ok"; break;
            case "warn": col = 0xA0661A; icon = "icon_warn"; break;
            case "err": col = 0xB02A22; icon = "icon_err"; break;
            default: col = 0x6E6A64; icon = "icon_info";
        }
        L.draw(c, icon, ox + sx + Layout.i(s, "icon_x", 15), oy + sy + Layout.i(s, "icon_y", 8), 1f);
        String t = str(notice, "text", "");
        int room = Layout.i(s, "text_w", 104), tw = c.width(t);
        float slide = 0;
        if (tw > room) slide = Math.min(tw - room, Math.max(0, (age - 900) * 0.04f));   // too long: it slides at 40 px/s
        c.endClip();
        int tx = (int) (ox + sx + Layout.i(s, "text_x", 28));
        c.clip(tx, (int) (oy + sy + (28 - hshow) / 2), tx + room, (int) (oy + sy + (28 + hshow) / 2));
        c.text(t, Math.round(tx - slide), oy + sy + Layout.i(s, "text_y", 9), 0xFF000000 | col, 0xFF000000 | Anim.lerpRgb(col, 0xF4EEDC, 0.75f));
        c.endClip();
    }

    // ---- "Buy this title?" on parchment ----

    void drawConfirm(HudCanvas c) {
        c.layer(400);
        c.fill(ox + 2, oy + 1, 381, 347, 0x40000000);
        JsonObject d = L.obj("dialog");
        int dx = Layout.i(d, "x", 119), dy = Layout.i(d, "y", 124);
        float x = ox + dx, y = oy + dy;
        L.draw(c, "dialog", x, y, 1f);
        int w = L.texW("dialog");
        String head = ("BUY THIS " + KIND_WORD[tabIndex(tab)] + "?").toUpperCase();
        Layout.textCentred(c, head, x + w / 2f, y + Layout.i(d, "title_y", 8) + 4, 0x3A2A1A, -1);
        int hw = c.width(head) + 12;
        c.fill(Math.round(x + w / 2f - hw / 2f), y + Layout.i(d, "rule_y", 17), hw, 1, 0xFF7A5A36);
        String nm = label(confirm).toUpperCase().replace("[", "").replace("]", "");
        nm = fit(c, nm, w - 16);
        Layout.textCentred(c, nm, x + w / 2f, y + Layout.i(d, "name_y", 27) + 4, 0x3A2A1A, -1);
        String p = "FOR " + Anim.commas((long) num(confirm, "price", 0));
        int pw = c.width(p) + 2 + 11;
        float px = Math.round(x + w / 2f - pw / 2f);
        c.text(p, px, y + Layout.i(d, "price_y", 38), 0xFFA0661A, 0x00000000);
        L.draw(c, "coin", px + c.width(p) + 2, y + Layout.i(d, "price_y", 38) - 2, 1f);
        int by = Layout.i(d, "btn_y", 56), cx = Layout.i(d, "cancel_x", 10), bx = Layout.i(d, "buy_x", 81);
        boolean hc = overRect(dx + cx, dy + by, 64, 19), hb = overRect(dx + bx, dy + by, 63, 19);
        L.draw(c, "dlg_cancel", x + cx, y + by + (hc && "cancel".equals(pressed) ? 1 : 0), hc ? 1f : 0.96f);
        L.draw(c, "dlg_buy", x + bx, y + by + (hb && "buy".equals(pressed) ? 1 : 0), 1f);
        Layout.textCentred(c, "CANCEL", x + cx + 32, y + by + 9 + (hc && "cancel".equals(pressed) ? 1 : 0), hc ? 0x000000 : 0x3A2A1A, -1);
        Layout.textCentred(c, "BUY", x + bx + 31, y + by + 9 + (hb && "buy".equals(pressed) ? 1 : 0), 0xF4F0E0, 0x1E4A1E);
        if (hc) c.fill(x + cx + 2, y + by + 2, 60, 1, 0x30FFFFFF);
        if (hb) c.fill(x + bx + 2, y + by + 2, 59, 1, 0x40FFFFFF);
        c.endLayer();
    }

    // ---- tooltips (dark wood with a brass edge, as in the design; no prices) ----

    void drawTooltip(HudCanvas c) {
        List<String> lines = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        JsonObject t = L.obj("tabs");
        JsonArray ids = t.getAsJsonArray("ids"), xs = t.getAsJsonArray("x"), names = t.getAsJsonArray("names");
        int ty = Layout.i(t, "y", 29);
        for (int i = 0; i < ids.size(); i++) {
            int x = xs.get(i).getAsInt();
            if (overRect(x + 1, ty, 23, 36 + (ids.get(i).getAsString().equals(tab) ? 12 : 0))) { lines.add(names.get(i).getAsString()); cols.add(0xFFFFFF); }
        }
        if (lines.isEmpty() && !"statues".equals(tab)) {
            JsonObject o = tagAt();
            String tip0 = o == null ? "" : str(o, "tip", "");
            boolean onlyName = o != null && tip0.isEmpty() && !"joins".equals(tab) && !cut.contains(str(o, "id", ""))
                    && !("locked".equals(str(o, "state", "")) && !str(o, "how", "").isEmpty());
            // a tooltip that only repeats the tag's own label sat on the tag like its own dark background (his test.13
            // note): show one only when it adds something (a description, how to earn it, a name that didn't fit)
            if (o != null && !onlyName) {
                lines.add("joins".equals(tab) ? str(o, "text", "").replace("{name}", me()) : label(o));
                cols.add("titles".equals(tab) ? rgbOf(o, 0xFFFFFF) : labelColour(o));
                String tip = str(o, "tip", "");
                if ("locked".equals(str(o, "state", "")) && !str(o, "how", "").isEmpty()) tip = "Earned: " + str(o, "how", "");
                for (String l : wrap(c, tip, 150)) { lines.add(l); cols.add(0xAAAAAA); }
            }
        }
        if (lines.isEmpty()) return;
        int w = 0;
        for (String l : lines) w = Math.max(w, c.width(l));
        w += 8;
        int h = 10 * lines.size() - 3 + 8;
        float x = mouseX + 12, y = mouseY - 12;
        if (x + w > sw - 2) x = mouseX - 12 - w;
        if (y + h > sh - 2) y = sh - 2 - h;
        if (y < 2) y = 2;
        x = Math.round(x);
        y = Math.round(y);
        c.layer(900);
        c.fill(x + 1, y, w - 2, h, 0xFF120C08);
        c.fill(x, y + 1, w, h - 2, 0xFF120C08);
        c.fill(x + 1, y + 1, w - 2, h - 2, 0xFFC9A04A);
        c.fill(x + 2, y + 2, w - 4, h - 4, 0xFF241A14);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 4, y + 4 + i * 10, 0xFF000000 | cols.get(i));
        c.endLayer();
    }

    JsonObject tagAt() {
        JsonObject ls = L.obj("list");
        int x0 = Layout.i(ls, "x0", 78), y0 = Layout.i(ls, "y0", 92), x1 = Layout.i(ls, "x1", 198), y1 = Layout.i(ls, "y1", 196);
        if (!overRect(x0, y0, x1 - x0 - 2, y1 - y0)) return null;
        float my = mouseY - oy + scroll - Layout.i(ls, "tag_y", 93);
        int i = (int) Math.floor(my / Layout.i(ls, "pitch", 21));
        if (my - i * Layout.i(ls, "pitch", 21) > 19) return null;
        List<JsonObject> it = items();
        return i >= 0 && i < it.size() ? it.get(i) : null;
    }

    // ---- input ----

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (model == null || button != 0) return false;
        if (confirm != null) {
            JsonObject d = L.obj("dialog");
            int dx = Layout.i(d, "x", 119), dy = Layout.i(d, "y", 124), by = Layout.i(d, "btn_y", 56);
            if (overRect(dx + Layout.i(d, "cancel_x", 10), dy + by, 64, 19)) pressed = "cancel";
            else if (overRect(dx + Layout.i(d, "buy_x", 81), dy + by, 63, 19)) pressed = "buy";
            return true;
        }
        JsonObject t = L.obj("tabs");
        JsonArray ids = t.getAsJsonArray("ids"), xs = t.getAsJsonArray("x");
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i).getAsString();
            if (overRect(xs.get(i).getAsInt() + 1, Layout.i(t, "y", 29), 23, 36 + (id.equals(tab) ? 12 : 0))) {
                if (!id.equals(tab)) { prevTab = tab; tab = id; tabAt = now; scroll = scrollTo = 0; }
                return true;
            }
        }
        if (overSwitch()) { clickSwitch(); return true; }
        JsonObject s = L.obj("slider");
        if (overRect(Layout.i(s, "x0", 247) - 3, Layout.i(s, "y", 268) - 2, Layout.i(s, "x1", 326) - Layout.i(s, "x0", 247) + 6, 15)) {
            draggingSlider = true;
            dragSlider();
            return true;
        }
        if ("statues".equals(tab)) return false;
        JsonObject sc = L.obj("scroll");
        if (maxScroll() > 0 && overRect(Layout.i(sc, "x", 198) - 1, Layout.i(sc, "y0", 95) - 2, 10, Layout.i(sc, "y1", 189) - Layout.i(sc, "y0", 95) + 4)) {
            draggingScroll = true;
            dragScroll();
            return true;
        }
        JsonObject o = tagAt();
        if (o != null) { picked.put(tab, str(o, "id", "")); return true; }
        if (over(L.obj("btn_main"))) { pressed = "main"; return true; }
        if (undoOpen() && over(L.obj("btn_undo"))) { pressed = "undo"; return true; }
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        draggingSlider = draggingScroll = false;
        String p = pressed;
        pressed = null;
        if (p == null) return false;
        if (confirm != null) {
            JsonObject d = L.obj("dialog");
            int dx = Layout.i(d, "x", 119), dy = Layout.i(d, "y", 124), by = Layout.i(d, "btn_y", 56);
            if ("cancel".equals(p) && overRect(dx + Layout.i(d, "cancel_x", 10), dy + by, 64, 19)) confirm = null;
            else if ("buy".equals(p) && overRect(dx + Layout.i(d, "buy_x", 81), dy + by, 63, 19)) {
                JsonObject f = new JsonObject();
                f.addProperty("tab", tab);
                f.addProperty("id", str(confirm, "id", ""));
                confirm = null;
                host.act("buy", f);
            }
            return true;
        }
        if ("main".equals(p) && over(L.obj("btn_main"))) {
            JsonObject pk = pickedItem();
            String st = mainState(pk);
            JsonObject f = new JsonObject();
            f.addProperty("tab", tab);
            switch (st) {
                case "buy": confirm = pk; break;
                case "poor": setNotice(note("err", "Not enough Marks.")); break;
                case "equip": f.addProperty("id", str(pk, "id", "")); host.act("equip", f); break;
                case "unequip": host.act("unequip", f); break;
                case "locked": setNotice(note("info", "Earned: " + str(pk, "how", "not for sale"))); break;
                default:
            }
            return true;
        }
        if ("undo".equals(p) && over(L.obj("btn_undo")) && undoOpen()) host.act("undo", new JsonObject());
        return true;
    }

    public boolean mouseDragged(double mx, double my) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (draggingSlider) { dragSlider(); return true; }
        if (draggingScroll) { dragScroll(); return true; }
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double dy) {
        if (confirm != null || "statues".equals(tab)) return false;
        JsonObject s = L.obj("slider");
        if (overRect(232, 50, 113, 230)) {   // over the mirror: turn yourself
            yaw = Math.max(-1, Math.min(1, yaw - (float) dy * 0.08f));
            return true;
        }
        scrollTo = Math.max(0, Math.min(maxScroll(), scrollTo - (float) dy * 21));
        return true;
    }

    public boolean keyPressed(int key) {
        if (confirm != null && key == 256) { confirm = null; return true; }   // Esc closes the confirm first
        if (confirm != null && (key == 257 || key == 335)) {                 // Enter buys
            JsonObject f = new JsonObject();
            f.addProperty("tab", tab);
            f.addProperty("id", str(confirm, "id", ""));
            confirm = null;
            host.act("buy", f);
            return true;
        }
        return false;
    }

    void dragSlider() {
        JsonObject s = L.obj("slider");
        int sx0 = Layout.i(s, "x0", 247), sx1 = Layout.i(s, "x1", 326), kw = Layout.i(s, "knob_w", 7);
        float p = (mouseX - ox - sx0 - kw / 2f) / (float) (sx1 - sx0 - kw);
        yaw = Math.max(-1, Math.min(1, p * 2 - 1));
        if (Math.abs(yaw) < 0.06f) yaw = 0;   // snaps to the middle (facing you)
    }

    void dragScroll() {
        JsonObject sc = L.obj("scroll");
        int y0 = Layout.i(sc, "y0", 95), y1 = Layout.i(sc, "y1", 189);
        float p = (mouseY - oy - y0 - 3) / (float) (y1 - y0 - 6);
        scrollTo = scroll = Math.max(0, Math.min(1, p)) * maxScroll();
    }

    // preview hooks
    public void previewTab(String t, String pick, float yawValue, boolean openConfirm) {
        tab = t;
        prevTab = null;
        if (pick != null) picked.put(t, pick);
        yaw = yawValue;
        if (openConfirm) confirm = pickedItem();
    }

    // ---- helpers ----

    boolean over(JsonObject o) {
        return overRect(Layout.i(o, "x", 0), Layout.i(o, "y", 0), Layout.i(o, "w", 0), Layout.i(o, "h", 0));
    }

    boolean overRect(float x, float y, int w, int h) {
        float mx = mouseX - ox, my = mouseY - oy;
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    static String fit(HudCanvas c, String s, int w) {
        if (c.width(s) <= w) return s;
        while (s.length() > 1 && c.width(s + "...") > w) s = s.substring(0, s.length() - 1);
        return s.trim() + "...";
    }

    static List<String> wrap(HudCanvas c, String s, int w) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        StringBuilder line = new StringBuilder();
        for (String wd : s.split(" ")) {
            String t = line.length() == 0 ? wd : line + " " + wd;
            if (c.width(t) > w && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(wd); }
            else { line = new StringBuilder(t); }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    static String hex(int rgb) {
        return Integer.toHexString(rgb & 0xFFFFFF);
    }

    static int rgbOf(JsonObject o, int def) {
        return Layout.rgb(o, "rgb", def);
    }

    static JsonObject note(String kind, String text) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", kind);
        o.addProperty("text", text);
        return o;
    }

    static JsonObject obj(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : new JsonObject();
    }

    static JsonArray arr(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }

    static String str(JsonObject o, String k, String def) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def;
    }

    static double num(JsonObject o, String k, double def) {
        try {
            return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : def;
        } catch (Exception e) {
            return def;
        }
    }
}
