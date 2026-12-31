package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.Anim;
import llmarks.client.hud.HudCanvas;

// The Engraver (rename service, his spec Dec 28): a top-down anvil with the item slot, a typeable name box, the result
// preview, Buy name tag / Clear name / Undo, the price plate and the brass Rename button; the balance on a riveted plate on
// the anvil's waist; a one-line message on the anvil's front edge; his steel inventory tray underneath. The item stays in
// the player's inventory: a click picks it by slot and the server renames it in place. Draws what the server sends
// (prices, balance, button states, tooltips) and never works out a price. Plain Java: EngraverScreen wraps it in the game.
// Format: screens-link/engraver-v1-format.txt.
public final class EngraverView {
    public interface Host {
        void act(String action, JsonObject fields);
    }

    final Layout L;
    final Host host;
    JsonObject model;
    float ox, oy;
    int mouseX = -1000, mouseY = -1000, sw, sh;
    long now;
    String pressed;
    public boolean shift, ctrl;

    // the item held on the cursor, like a vanilla inventory: a tray slot, or ANVIL (the item on the anvil, taken off)
    static final int ANVIL = -2, NONE = -99;
    int carried = NONE;
    int pressX, pressY;
    boolean dragged;

    // name box
    String name = "";
    boolean nameFocused = true;
    int lastItemSlot = Integer.MIN_VALUE;
    String lastServerName = null;

    public EngraverView(Layout layout, Host host) {
        this.L = layout;
        this.host = host;
    }

    public void setModel(JsonObject m) {
        JsonObject prev = model;
        model = m;
        pendingSlot = NO_PENDING;
        moveFrom = moveTo = NONE;
        // a new item on the anvil: the box starts with its current custom name (or empty), ready to type
        JsonObject it = item();
        int slot = it == null ? -1 : (int) num(it, "slot", -1);
        String custom = it == null ? "" : str(it, "customName", "");
        if (slot != lastItemSlot || (prev == null) || !custom.equals(lastServerName)) {
            if (slot != lastItemSlot || prev == null) name = custom;
            lastItemSlot = slot;
            lastServerName = custom;
        }
        long bal = (long) num(m, "balance", 0);
        if (prev == null) { balFrom = bal; balTo = bal; balAt = -100000; }
        else if (bal != balTo) { balFrom = shownBalance(now); balTo = bal; balAt = now; }
        balAnim.set(bal, now);
        JsonObject u = obj(m, "undo");
        if (m.has("undo") && m.get("undo").isJsonObject()) undoEnd = now + (long) num(u, "msLeft", 10000);
        else undoEnd = -1;
    }

    JsonObject notice;
    long noticeAt = -1;
    JsonObject lastNoticeRef;
    long stampAt = -100000, shakeAt = -100000;

    public void setNotice(JsonObject n, String sound) {
        if (n != null && n != lastNoticeRef) {
            lastNoticeRef = n;
            notice = n;
            noticeAt = now;
            String t = str(n, "text", "");
            if ("ok".equals(str(n, "kind", "")) && t.startsWith("Renamed")) stampAt = now;   // the result dips 1 px, sparks fly
            if ("err".equals(str(n, "kind", "")) && t.contains("Marks")) shakeAt = now;
        }
    }

    JsonObject item() {
        return model != null && model.has("item") && model.get("item").isJsonObject() ? model.getAsJsonObject("item") : null;
    }

    // His test.13 note: a moved item should move cleanly, like a chest, with no afterimage or selection. So a move shows at
    // once: until the server answers, the anvil holds the slot just put on (-1 = taken off), and the item's own tray
    // slot stays empty while it sits on the anvil (no dimmed copy, no frame).
    static final int NO_PENDING = -100;
    int pendingSlot = NO_PENDING;
    long pendingAt;

    int anvilSlot() {
        if (pendingSlot != NO_PENDING && now - pendingAt < 2000) return pendingSlot;
        JsonObject it = item();
        return it == null ? -1 : (int) num(it, "slot", -1);
    }

    // What the anvil slot shows: the stack on it (stack, id, count), or null.
    JsonObject anvilStack() {
        if (pendingSlot != NO_PENDING && now - pendingAt < 2000) return pendingSlot < 0 ? null : slotData(pendingSlot);
        return item();
    }

    JsonObject button(String id) {
        for (JsonElement e : arr(model, "buttons")) {
            JsonObject b = e.getAsJsonObject();
            if (id.equals(str(b, "id", ""))) return b;
        }
        return new JsonObject();
    }

    String state(String id) {
        return str(button(id), "state", "disabled");
    }

    // ---- balance: counts to the new value over 400 ms; the coin shimmers while it moves ----
    long balFrom, balTo, balAt = -100000;
    final llmarks.client.hud.ScreenBalance balAnim = new llmarks.client.hud.ScreenBalance();   // the HUD's +/- change animation (his test.13 note)

    long shownBalance(long t) {
        float p = Anim.clamp01((t - balAt) / 400f);
        float e = 1 - (1 - p) * (1 - p);
        return Math.round(balFrom + (balTo - balFrom) * (double) e);
    }

    long undoEnd = -1;

    // ---- render ----

    public void render(HudCanvas c, int screenW, int screenH, int mx, int my, long now) {
        this.now = now;
        sw = screenW;
        sh = screenH;
        mouseX = mx;
        mouseY = my;
        JsonObject ct = L.obj("content");
        // design Dec 30: the 336 x 220 screen sits with the anvil BODY on the centre line (left = width/2 - 224,
        // top = (height - 220)/2); the horn overhangs to the left. ox/oy are the anvil texture's corner (art at 3,15).
        int cx0 = Layout.i(ct, "x0", 3), cy0 = Layout.i(ct, "y0", 15), cy1 = Layout.i(ct, "y1", 235), bodyCx = Layout.i(ct, "body_cx", 227);
        ox = screenW / 2 - bodyCx;
        oy = (screenH - (cy1 - cy0)) / 2 - cy0;
        // on a narrow screen, slide right so the horn isn't cut off
        ox = Math.max(ox, Math.min(-1, (screenW - 336) / 2 - cx0));
        L.draw(c, "anvil", ox, oy, 1f);
        drawRow1(c);
        drawRow2(c);
        drawMessage(c);
        drawBalance(c);
        drawTray(c);
        drawSparks(c);
        drawCarried(c);
        if (carried == NONE) drawTooltip(c);
    }

    // the held item follows the mouse, centred on it, above everything
    void drawCarried(HudCanvas c) {
        if (carried == NONE) return;
        JsonObject s = carried == ANVIL ? anvilStack() : slotData(carried);
        if (s == null) { carried = NONE; return; }
        c.layer(500);
        c.stack(str(s, "stack", ""), str(s, "id", "minecraft:air"), (int) num(s, "count", 1), mouseX - 8, mouseY - 8, 1);
        c.endLayer();
    }

    JsonObject slotData(int slot) {
        for (JsonElement e : arr(obj(model, "inventory"), "slots")) {
            JsonObject s = e.getAsJsonObject();
            if ((int) num(s, "slot", -1) == slot && str(s, "id", null) != null) return s;
        }
        return null;
    }

    void drawRow1(HudCanvas c) {
        JsonObject in = L.obj("slot_in"), out = L.obj("slot_out"), f = L.obj("field");
        JsonObject it = carried == ANVIL ? null : anvilStack();
        if (it != null) {
            c.stack(str(it, "stack", ""), str(it, "id", "minecraft:air"), (int) num(it, "count", 1), ox + Layout.i(in, "x", 132) + 1, oy + Layout.i(in, "y", 20) + 1, 1);
            if (over(in)) hoverSlot(c, ox + Layout.i(in, "x", 132) + 1, oy + Layout.i(in, "y", 20) + 1);
        } else if (carried != NONE && carried != ANVIL && over(in)) hoverSlot(c, ox + Layout.i(in, "x", 132) + 1, oy + Layout.i(in, "y", 20) + 1);
        // name box: what's typed, the caret, and the end of a long name kept in view
        int fx = Layout.i(f, "x", 158), fy = Layout.i(f, "y", 21), fw = Layout.i(f, "w", 119), fh = Layout.i(f, "h", 15);
        int tx = fx + Layout.i(f, "text_x", 4), room = fw - 8;
        c.clip((int) (ox + fx + 1), (int) (oy + fy), (int) (ox + fx + fw - 1), (int) (oy + fy + fh));
        String shown = name;
        int sx = 0, tw = c.width(shown);
        if (tw + 2 > room) sx = tw + 2 - room;
        if (it == null) {
            c.text("Place an item below", ox + tx, oy + fy + Layout.i(f, "text_y", 5), 0xFF000000 | Anim.rgb(120, 120, 134), 0);
        } else if (shown.isEmpty() && !nameFocused) {
            c.text(str(it, "name", ""), ox + tx, oy + fy + Layout.i(f, "text_y", 5), 0xFF000000 | Anim.rgb(150, 150, 164), 0);
        } else {
            c.text(shown, ox + tx - sx, oy + fy + Layout.i(f, "text_y", 5), 0xFFFFFFFF);
            if (nameFocused && (now / 500) % 2 == 0) {
                int cx = tx - sx + (shown.isEmpty() ? 0 : tw + 1);
                c.fill(ox + cx, oy + fy + 5, 1, 8, 0xFF000000 | Layout.rgb(f, "caret", 0xE0E0E0));
            }
        }
        c.endClip();
        // result: the renamed item, faded until Rename (items can't fade, so a steel veil sits over it)
        if (it != null) {
            int rx = Layout.i(out, "x", 302) + 1, ry = Layout.i(out, "y", 20) + 1;
            float dip = now - stampAt < 120 ? 1 : 0;
            c.stack(str(it, "stack", ""), str(it, "id", "minecraft:air"), (int) num(it, "count", 1), ox + rx, oy + ry + dip, 1);
            if (over(out)) hoverSlot(c, ox + rx, oy + ry);
            boolean done = now - stampAt < 1500 || (name.trim().equals(str(it, "customName", "")) && !name.trim().isEmpty());
            if (!done) {
                c.layer(260);
                c.fill(ox + rx, oy + ry, 16, 16, 0x8C3E3E4A);
                c.endLayer();
            }
        }
    }

    void drawRow2(HudCanvas c) {
        btn(c, "btn_tag", "tag", "icon_tag", "icon_tag_off");
        btn(c, "btn_clear", "clear", "icon_clear", "icon_clear_off");
        // undo: the gold drains out of the arrow over the 10 s
        String us = undoLive() ? state("undo") : "disabled";
        String icon = "icon_undo_off";
        if (undoLive() && !"disabled".equals(us)) {
            long left = undoEnd - now;
            icon = String.format("icon_undo_%02d", Math.max(0, Math.min(12, (int) ((10000 - left) / (10000 / 12.0)))));
        }
        btnState(c, "btn_undo", "undo", us, icon);
        // price plate
        JsonObject pr = L.obj("price");
        boolean poor = "poor".equals(state("rename"));
        long price = (long) num(model, "price", 0);
        if (model != null && model.has("price")) {
            String pt = Anim.commas(price);
            int pw = 11 + 3 + c.width(pt), px = Layout.i(pr, "x", 206) + (Layout.i(pr, "w", 50) - pw) / 2;
            L.draw(c, "marks_coin_small", ox + px, oy + Layout.i(pr, "coin_y", 46), 1f);
            int col = poor ? Layout.rgb(pr, "poor", 0xFF6054) : Layout.rgb(pr, "col", 0xFFD66E);
            int sh2 = poor ? Layout.rgb(pr, "poor_shadow", 0x46100C) : Layout.rgb(pr, "shadow", 0x402E0A);
            c.text(pt, ox + px + 14, oy + Layout.i(pr, "text_y", 48), 0xFF000000 | col, 0xFF000000 | sh2);
        }
        // Rename: brass, red when you can't afford it, shakes on a refused click
        JsonObject rb = L.obj("btn_rename");
        String rs = item() == null || name.trim().isEmpty() ? "disabled" : state("rename");
        String tex = "disabled".equals(rs) ? "rename_disabled" : "poor".equals(rs) ? "rename_poor"
                : "rename".equals(pressed) ? "rename_pressed" : over(rb) ? "rename_hover" : "rename_normal";
        float shake = now - shakeAt < 240 ? (float) Math.round(Math.sin((now - shakeAt) / 240.0 * Math.PI * 4) * 2) : 0;
        int bx = Layout.i(rb, "x", 262), by = Layout.i(rb, "y", 42), bw = Layout.i(rb, "w", 58);
        L.draw(c, tex, ox + bx + shake, oy + by, 1f);
        int dy = "rename_pressed".equals(tex) ? 1 : 0;
        String lab = str(rb, "label", "Rename");
        int lw = 7 + 3 + c.width(lab), lx = bx + (bw - lw) / 2;
        boolean off = "disabled".equals(rs);
        L.draw(c, off ? "icon_hammer_off" : "icon_hammer", ox + lx + shake, oy + by + Layout.i(rb, "icon_y", 5) + dy, 1f);
        c.text(lab, ox + lx + 10 + shake, oy + by + Layout.i(rb, "text_y", 6) + dy,
                0xFF000000 | (off ? Anim.rgb(160, 156, 166) : 0xFFFFFF), 0xFF000000 | (off ? Anim.rgb(40, 40, 44) : Anim.rgb(70, 44, 10)));
    }

    boolean undoLive() {
        return undoEnd > now;
    }

    void btn(HudCanvas c, String key, String id, String icon, String iconOff) {
        String st = state(id);
        btnState(c, key, id, st, "disabled".equals(st) ? iconOff : icon);
    }

    void btnState(HudCanvas c, String key, String id, String st, String icon) {
        JsonObject b = L.obj(key);
        boolean off = "disabled".equals(st);
        String tex = off ? "btn_disabled" : id.equals(pressed) ? "btn_pressed" : over(b) ? "btn_hover" : "btn_normal";
        int x = Layout.i(b, "x", 0), y = Layout.i(b, "y", 0);
        L.draw(c, tex, ox + x, oy + y, 1f);
        JsonArray ic = b.has("icon") ? b.getAsJsonArray("icon") : null;
        int ix = ic == null ? 2 : ic.get(0).getAsInt(), iy = ic == null ? 4 : ic.get(1).getAsInt();
        L.draw(c, icon, ox + x + ix, oy + y + iy + ("btn_pressed".equals(tex) ? 1 : 0), 1f);
    }

    // One line on the front edge of the anvil top: green ok, red error, gold warning, grey info. Shows 2.5 s.
    void drawMessage(HudCanvas c) {
        if (notice == null || now - noticeAt > 2500) return;
        JsonObject m = L.obj("message");
        String kind = str(notice, "kind", "info");
        int col = Layout.rgb(m, kind, Layout.rgb(m, "info", 0xC8C8C8));
        int shc = ((col >> 16 & 0xFF) / 4) << 16 | ((col >> 8 & 0xFF) / 4) << 8 | (col & 0xFF) / 4;
        String t = TradeView.fit(c, str(notice, "text", ""), 180);
        c.text(t, ox + Layout.i(m, "cx", 226) - c.width(t) / 2f, oy + Layout.i(m, "y", 66), 0xFF000000 | col, 0xFF000000 | shc);
    }

    // The riveted steel plate on the anvil's waist; it widens for big balances (x16 economy: 187,200 or 12,345,678).
    void drawBalance(HudCanvas c) {
        if (model == null) return;
        JsonObject b = L.obj("balance");
        String v = Anim.commas(balTo);
        int ww = Math.max(Layout.i(b, "window_min_w", 52), 3 + 11 + 4 + c.width(v) + 5), wh = Layout.i(b, "window_h", 17);
        int w = ww + 14, h = wh + 4, x0 = Layout.i(b, "cx", 226) - w / 2, y0 = Layout.i(b, "y", 79);
        float X = ox + x0, Y = oy + y0;
        c.fill(X + 1, Y + h, w, 1, 0x73000000);                // drop shadow
        c.fill(X + w, Y + 1, 1, h - 1, 0x73000000);
        c.fill(X + 1, Y, w - 2, 1, 0xFF0C0C10);                // outline
        c.fill(X + 1, Y + h - 1, w - 2, 1, 0xFF0C0C10);
        c.fill(X, Y + 1, 1, h - 2, 0xFF0C0C10);
        c.fill(X + w - 1, Y + 1, 1, h - 2, 0xFF0C0C10);
        c.fill(X + 1, Y + 1, w - 2, h - 2, 0xFF6A6A7A);        // face
        c.fill(X + 1, Y + 1, w - 2, 1, 0xFFACACBC);            // lit top-left
        c.fill(X + 1, Y + 1, 1, h - 2, 0xFFACACBC);
        c.fill(X + 1, Y + h - 2, w - 2, 1, 0xFF3E3E4A);        // shade bottom-right
        c.fill(X + w - 2, Y + 1, 1, h - 2, 0xFF3E3E4A);
        for (int rx : new int[]{x0 + 3, x0 + w - 5}) {        // rivets
            int ry = y0 + h / 2 - 1;
            c.fill(ox + rx, oy + ry, 1, 1, 0xFFCECEDA);
            c.fill(ox + rx + 1, oy + ry, 1, 1, 0xFF888898);
            c.fill(ox + rx, oy + ry + 1, 1, 1, 0xFF888898);
            c.fill(ox + rx + 1, oy + ry + 1, 1, 1, 0xFF2E2E38);
        }
        float wx = X + 7, wy = Y + 2;
        c.fill(wx, wy, ww, wh, 0xFF18181E);                    // dark window, sunken
        c.fill(wx, wy, ww, 1, 0xFF202028);
        c.fill(wx, wy, 1, wh, 0xFF202028);
        c.fill(wx, wy + wh - 1, ww, 1, 0xFFACACBC);
        c.fill(wx + ww - 1, wy, 1, wh, 0xFFACACBC);
        boolean counting = now - balAt < 400;
        int f = (int) ((now - balAt) / 25);
        L.draw(c, counting && f >= 0 && f < 16 ? String.format("coin_shim_%02d", f) : "marks_coin_small", wx + 3, wy + 3, 1f);
        balAnim.draw(c, null, wx + ww - 5, wy + 5, Layout.rgb(b, "col", 0xFFD66E), Layout.rgb(b, "shadow", 0x402E0A), now);
    }

    // His steel tray (Dec 28): main inventory, then the hotbar 4 px lower. The item on the anvil stays here, dimmed with a
    // brass edge; items that can't be renamed are dimmed with the reason in their tooltip.
    void drawTray(HudCanvas c) {
        JsonObject t = L.obj("inv_tray");
        int tx = Layout.i(t, "x", 139), ty = Layout.i(t, "y", 128);
        L.draw(c, "inv_tray", ox + tx, oy + ty, 1f);
        int[] lc = {64, 64, 64};
        if (t.has("label_col")) for (int i = 0; i < 3; i++) lc[i] = t.getAsJsonArray("label_col").get(i).getAsInt();
        c.text(str(t, "label", "Inventory"), ox + tx + Layout.i(t, "label_x", 8), oy + ty + Layout.i(t, "label_y", 5), 0xFF000000 | lc[0] << 16 | lc[1] << 8 | lc[2], 0x00000000);
        int picked = anvilSlot();
        for (JsonElement e : arr(obj(model, "inventory"), "slots")) {
            int slot = (int) num(e.getAsJsonObject(), "slot", -1);
            float[] p = slotPos(slot);
            if (p == null) continue;
            JsonObject s = shownSlot(slot);
            if (s == null) s = new JsonObject();
            String id = str(s, "id", null);
            boolean ok = "ok".equals(str(s, "state", "ok"));
            if (slot == carried || slot == picked) id = null;   // in your hand or on the anvil: its slot is empty
            if (id != null) c.stack(str(s, "stack", ""), id, (int) num(s, "count", 1), p[0] + 1, p[1] + 1, 1);
            c.layer(250);
            if (id != null && !ok) c.fill(p[0] + 1, p[1] + 1, 16, 16, 0x9C18181E);
            if ((id != null || carried != NONE) && overRect(p[0] - ox, p[1] - oy, 18, 18)) L.draw(c, "slot_hover", p[0] + 1, p[1] + 1, 1f);
            c.endLayer();
        }
    }

    // Screen position of an inventory slot's 18 px well (0-8 hotbar on the bottom row, 9-35 main rows 1-3).
    float[] slotPos(int slot) {
        JsonObject t = L.obj("inv_tray");
        int tx = Layout.i(t, "x", 139), ty = Layout.i(t, "y", 128), sx = Layout.i(t, "slot_x", 7), sy = Layout.i(t, "slot_y", 15);
        int pitch = Layout.i(t, "pitch", 18), gap = Layout.i(t, "hotbar_gap", 4);
        int row, col;
        if (slot >= 0 && slot < 9) { row = 3; col = slot; }
        else if (slot >= 9 && slot < 36) { row = (slot - 9) / 9; col = (slot - 9) % 9; }
        else return null;
        return new float[]{ox + tx + sx + col * pitch, oy + ty + sy + row * pitch + (row == 3 ? gap : 0)};
    }

    void hoverSlot(HudCanvas c, float x, float y) {
        c.layer(250);
        L.draw(c, "slot_hover", x, y, 1f);
        c.endLayer();
    }

    // Sparks from the result slot when a rename lands (the design's 7 frames, 40 ms each, no scaling).
    void drawSparks(HudCanvas c) {
        long t = now - stampAt;
        if (t < 0 || t >= 280) return;
        int f = (int) (t / 40);
        JsonObject out = L.obj("slot_out");
        float cx = ox + Layout.i(out, "x", 302) + 9, cy = oy + Layout.i(out, "y", 20) + 9;
        int col = f < 2 ? 0xFFFFF0AA : f < 4 ? 0xFFFFBA48 : 0xFFD26024;
        c.layer(270);
        for (int k = 0; k < 14; k++) {
            double ang = k * (2 * Math.PI / 14) + (k % 3) * 0.3, r = f * (3 + (k % 4)) * 0.8;
            int x = (int) Math.round(Math.cos(ang) * (r + 9)), y = (int) Math.round(Math.sin(ang) * (r + 9) * 0.7 + f * f * 0.15);
            c.fill(cx + x, cy + y, 1, 1, col);
        }
        c.endLayer();
    }

    // ---- tooltips (steel skin, MC layout) ----

    void drawTooltip(HudCanvas c) {
        // items: the game's own full tooltip (name, enchantments, lore, mods' lines), straight from your inventory
        int hs = hoveredItemSlot();
        if (hs >= 0) {
            JsonObject s = slotData(hs);
            boolean ok = s == null || "ok".equals(str(s, "state", "ok"));
            if (ok && c.invTooltip(hs, mouseX, mouseY)) return;
        }
        java.util.List<String> lines = new java.util.ArrayList<>();
        java.util.List<Integer> cols = new java.util.ArrayList<>();
        tooltipFor(lines, cols);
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
        c.fill(x + 1, y, w - 2, h, 0xFF0C0C10);
        c.fill(x, y + 1, w, h - 2, 0xFF0C0C10);
        c.fill(x + 1, y + 1, w - 2, h - 2, 0xFF14141C);
        c.fill(x + 1, y + 1, w - 2, 1, 0xFF888898);
        c.fill(x + 1, y + 1, 1, h - 2, 0xFF888898);
        c.fill(x + 1, y + h - 2, w - 2, 1, 0xFF3E3E4A);
        c.fill(x + w - 2, y + 1, 1, h - 2, 0xFF3E3E4A);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 4, y + 4 + i * 10, 0xFF000000 | cols.get(i));
        c.endLayer();
    }

    void tooltipFor(java.util.List<String> lines, java.util.List<Integer> cols) {
        if (model == null) return;
        String[][] btns = {{"btn_tag", "tag"}, {"btn_clear", "clear"}, {"btn_undo", "undo"}, {"btn_rename", "rename"}};
        for (String[] b : btns) {
            if (!over(L.obj(b[0]))) continue;
            JsonArray tt = arr(button(b[1]), "tooltip");
            if ("rename".equals(b[1]) && item() != null && name.trim().isEmpty()) { lines.add("Type a name first"); cols.add(0xAAAAAA); return; }
            for (JsonElement e : tt) { lines.add(e.getAsString()); cols.add(lines.size() == 1 ? 0xFFFFFF : 0xAAAAAA); }
            return;
        }
        for (JsonElement e : arr(obj(model, "inventory"), "slots")) {
            JsonObject s = e.getAsJsonObject();
            float[] p = slotPos((int) num(s, "slot", -1));
            if (p == null || str(s, "id", null) == null || !overRect(p[0] - ox, p[1] - oy, 18, 18)) continue;
            lines.add(str(s, "name", str(s, "id", "")));
            cols.add(0xFFFFFF);
            if (!"ok".equals(str(s, "state", "ok"))) { lines.add(str(s, "why", "Can't be renamed")); cols.add(0xFF5555); }
            return;
        }
        JsonObject it = item();
        if (it != null && (over(L.obj("slot_in")) || over(L.obj("slot_out")))) { lines.add(str(it, "name", "")); cols.add(0xFFFFFF); }
    }

    // the inventory slot of the item under the mouse: a tray slot, or the anvil's slots (the item on the anvil)
    int hoveredItemSlot() {
        if (model == null) return -1;
        JsonObject it = item();
        if (it != null && (over(L.obj("slot_in")) || over(L.obj("slot_out")))) return (int) num(it, "slot", -1);
        for (JsonElement e : arr(obj(model, "inventory"), "slots")) {
            JsonObject s = e.getAsJsonObject();
            float[] p = slotPos((int) num(s, "slot", -1));
            if (p != null && str(s, "id", null) != null && overRect(p[0] - ox, p[1] - oy, 18, 18)) return (int) num(s, "slot", -1);
        }
        return -1;
    }

    // ---- input ----

    boolean over(JsonObject o) {
        return overRect(Layout.i(o, "x", 0), Layout.i(o, "y", 0), Layout.i(o, "w", 0), Layout.i(o, "h", 0));
    }

    boolean overRect(float x, float y, int w, int h) {
        float mx = mouseX - ox, my = mouseY - oy;
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    public boolean closeCarried() {   // Esc with an item on the cursor puts it back first
        if (carried == NONE) return false;
        carried = NONE;
        return true;
    }

    public boolean typing() {
        return nameFocused && item() != null;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (model == null) return false;
        JsonObject it = anvilStack();
        // Like a vanilla anvil: click an item to pick it up, click the anvil slot to put it there (or drag it there and let
        // go); shift-click moves it straight across. The same takes the item off the anvil (from either anvil slot).
        // The item never really leaves your inventory: the server renames it where it is.
        pressX = (int) mx;
        pressY = (int) my;
        dragged = false;
        int traySlot = traySlotAt();
        boolean overAnvil = over(L.obj("slot_in")) || over(L.obj("slot_out"));
        if (carried != NONE) {
            if (carried == ANVIL) {
                if (traySlot != NONE || overTray() || !overAnvil) takeOff();
                carried = NONE;
                return true;
            }
            if (over(L.obj("slot_in"))) putOn(carried);
            else if (traySlot != NONE && traySlot != carried) moveTo(carried, traySlot);   // like a chest: put it there
            carried = NONE;   // anywhere else: it goes back to its slot
            return true;
        }
        if (traySlot != NONE && traySlot == anvilSlot()) return true;   // its item is on the anvil: an empty slot
        if (traySlot != NONE) {
            JsonObject s = shownSlot(traySlot);
            if (s == null) return true;
            if (shift) putOn(traySlot);
            else carried = traySlot;
            return true;
        }
        if (it != null && overAnvil) {
            if (shift) takeOff();
            else carried = ANVIL;
            return true;
        }
        if (over(L.obj("field"))) { nameFocused = it != null; return true; }
        if (pressIf("btn_tag", "tag") || pressIf("btn_clear", "clear")) return true;
        if (over(L.obj("btn_undo")) && undoLive() && !"disabled".equals(state("undo"))) { pressed = "undo"; return true; }
        if (over(L.obj("btn_rename"))) {
            if (it == null || name.trim().isEmpty()) return true;
            if ("poor".equals(state("rename"))) { shakeAt = now; return true; }
            if ("disabled".equals(state("rename"))) return true;
            pressed = "rename";
            return true;
        }
        return false;
    }

    void putOn(int slot) {
        JsonObject sd = shownSlot(slot);   // items that can't be renamed still move around the tray, but not onto the anvil
        if (sd != null && !"ok".equals(str(sd, "state", "ok"))) { notice = obj(sd, "notice").size() > 0 ? obj(sd, "notice") : note("err", str(sd, "why", "Can't be renamed")); noticeAt = now; return; }
        JsonObject f = new JsonObject();
        f.addProperty("slot", slot);
        host.act("pick", f);
        pendingSlot = slot;
        pendingAt = now;
        nameFocused = true;
    }

    // His test.14 note: the tray should work like a normal inventory, hotbar row included. Dropping a held item on
    // another slot moves it there (stacks onto the same item, or swaps); it shows at once and the server confirms.
    int moveFrom = NONE, moveTo = NONE;
    long moveAt;

    void moveTo(int from, int to) {
        JsonObject f = new JsonObject();
        f.addProperty("from", from);
        f.addProperty("to", to);
        host.act("move", f);
        moveFrom = from;
        moveTo = to;
        moveAt = now;
        int a = anvilSlot();
        if (a == from) { pendingSlot = to; pendingAt = now; }
        else if (a == to) { pendingSlot = from; pendingAt = now; }
    }

    // A slot's contents as shown: during a move that the server hasn't answered yet, the two slots show swapped.
    JsonObject shownSlot(int slot) {
        if (moveFrom != NONE && now - moveAt < 2000) {
            if (slot == moveFrom) return slotData(moveTo);
            if (slot == moveTo) return slotData(moveFrom);
        }
        return slotData(slot);
    }

    void takeOff() {
        JsonObject f = new JsonObject();
        f.addProperty("slot", -1);
        host.act("pick", f);
        pendingSlot = -1;
        pendingAt = now;
    }

    public float[] slotPosPublic(int slot) { return slotPos(slot); }   // for the preview tool

    int traySlotAt() {
        for (int slot = 0; slot < 36; slot++) {
            float[] p = slotPos(slot);
            if (p != null && overRect(p[0] - ox, p[1] - oy, 18, 18)) return slot;
        }
        return NONE;
    }

    boolean overTray() {
        JsonObject t = L.obj("inv_tray");
        String n = "inv_tray";
        return overRect(Layout.i(t, "x", 139), Layout.i(t, "y", 128), L.texW(n), L.texH(n));
    }

    public boolean mouseDragged(double mx, double my) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (carried != NONE && (Math.abs(mx - pressX) > 3 || Math.abs(my - pressY) > 3)) dragged = true;
        return carried != NONE;
    }

    boolean pressIf(String key, String id) {
        if (!over(L.obj(key))) return false;
        if (!"disabled".equals(state(id))) pressed = id;
        return true;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (carried != NONE && dragged) {   // dragged and let go: drop it there
            dragged = false;
            boolean overAnvil = over(L.obj("slot_in")) || over(L.obj("slot_out"));
            if (carried == ANVIL) { if (!overAnvil) takeOff(); }
            else if (over(L.obj("slot_in"))) putOn(carried);
            else { int ts = traySlotAt(); if (ts != NONE && ts != carried) moveTo(carried, ts); }
            carried = NONE;
            return true;
        }
        String p = pressed;
        pressed = null;
        if (p == null) return false;
        String key = "rename".equals(p) ? "btn_rename" : "btn_" + p;
        if (!over(L.obj(key))) return true;
        JsonObject f = new JsonObject();
        JsonObject it = item();
        switch (p) {
            case "rename" -> rename();
            case "clear" -> { if (it != null) { f.addProperty("slot", (int) num(it, "slot", -1)); host.act("clear", f); name = ""; } }
            case "tag" -> host.act("buy_tag", f);
            case "undo" -> host.act("undo", f);
        }
        return true;
    }

    void rename() {
        JsonObject it = item();
        if (it == null || name.trim().isEmpty()) return;
        JsonObject f = new JsonObject();
        f.addProperty("slot", (int) num(it, "slot", -1));
        f.addProperty("name", name.trim());
        host.act("rename", f);
    }

    public boolean charTyped(char ch) {
        if (!typing() || ch < 32 || ch == 127) return false;
        int max = (int) num(model, "maxName", 50);
        if (name.length() < max) name = name + ch;
        return true;
    }

    // Backspace (Ctrl: the last word), Enter renames; Esc closes the screen as usual.
    public boolean keyPressed(int key) {
        if (!typing()) return false;
        if (key == 259 && !name.isEmpty()) {
            if (ctrl) { String t = name.stripTrailing(); int sp = t.lastIndexOf(' '); name = sp < 0 ? "" : t.substring(0, sp + 1); }
            else name = name.substring(0, name.length() - 1);
            return true;
        }
        if (key == 257 || key == 335) {
            if ("poor".equals(state("rename"))) shakeAt = now;
            else if (!"disabled".equals(state("rename"))) rename();
            return true;
        }
        return false;
    }

    // For the preview tool.
    public void previewName(String n, boolean focused) {
        name = n;
        nameFocused = focused;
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
