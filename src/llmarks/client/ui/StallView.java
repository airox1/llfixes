package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.Anim;
import llmarks.client.hud.HudCanvas;

// Market stall screens (Trade handoff v3 part 6, mockups trade-06a to 06h; data: screens-link/stall-v1-format.md).
// The Trade frame with the stall's own parts: the Open tag under the sign, the owner's trade rows and ledger, the
// Add a trade step plaques and the Marks | Item price switch. Views: buyer, owner, setup, add (steps 1 to 3).
// Like the Trade screen it only draws the model and sends actions; amounts are checked and quoted by the server.
public final class StallView extends TradeView {
    static final int HEAD = Anim.rgb(226, 210, 178);
    static final int LABEL = Anim.rgb(236, 214, 172), LABEL_SH = Anim.rgb(70, 44, 22);
    static final int FADED = Anim.rgb(206, 178, 136), FADED_SH = Anim.rgb(96, 64, 36);
    static final int DIM = Anim.rgb(150, 112, 74), DARK = Anim.rgb(96, 70, 46);
    static final int RED = Anim.rgb(255, 120, 100), GOLD = Anim.rgb(255, 214, 110), DISABLED = Anim.rgb(120, 110, 100);

    public StallView(Layout layout, Host host, ItemInfo info) {
        super(layout, host, info);
    }

    String sview() { return str(model, "view", "buyer"); }

    JsonObject panel() { return model.has("panel") && model.get("panel").isJsonObject() ? model.getAsJsonObject("panel") : null; }

    JsonArray trades() { return arr(model, "trades"); }

    int sel() { return (int) num(model, "selected", -1); }

    int stepNo() { return (int) num(model, "step", 1); }

    boolean add() { return "add".equals(sview()); }

    boolean rows() { return "owner".equals(sview()) || "setup".equals(sview()); }

    static JsonObject obj(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null;
    }

    // ---- amount (the server keeps it: quote, or setstock on a new stall) ----
    Integer qtyLocal;
    boolean qtySend;
    String panelKey;

    int qty() {
        JsonObject p = panel();
        if (qtyLocal != null) return qtyLocal;
        return p == null ? 0 : (int) num(p, "qty", 0);
    }

    int qtyMax() {
        JsonObject p = panel();
        return p == null ? 0 : (int) num(p, "max", 0);
    }

    void setQty(int n) {
        JsonObject p = panel();
        if (p == null || qtyMax() < 1) return;
        n = Math.max(1, Math.min(qtyMax(), n));
        if (n != qty()) { qtyLocal = n; qtySend = true; }
    }

    @Override
    public void setModel(JsonObject m) {
        super.setModel(m);
        JsonObject p = panel();
        String key = sview() + "/" + stepNo() + "/" + str(model, "priceKind", "") + "/" + (p == null ? "-" : str(p, "i", "") + str(p, "title", "") + str(obj(p, "give"), "stack", ""));
        if (!key.equals(panelKey)) { panelKey = key; qtyLocal = null; qtySend = false; }
        else if (qtyLocal != null && !qtySend && p != null && (int) num(p, "qty", -1) == qtyLocal) qtyLocal = null;
        if (add() && stepNo() == 2 && "item".equals(str(model, "priceKind", "")) && !searchFocused) search = str(model, "search", search);
        gridDirty = true;
    }

    void sendQty() {
        if (!qtySend || now - lastQuoteAt < 150 || qtyLocal == null) return;
        qtySend = false;
        lastQuoteAt = now;
        JsonObject f = new JsonObject();
        if ("setup".equals(sview())) {
            f.addProperty("entryId", sel());
            f.addProperty("qty", qtyLocal);
            host.act("setstock", f);
        } else {
            f.addProperty("qty", qtyLocal);
            host.act("quote", f);
        }
    }

    // ---- grid: the buyer's trades, or Add a trade's inventory / price items ----
    final java.util.List<JsonObject> gcells = new java.util.ArrayList<>();
    boolean gridDirty = true;
    long searchTypedAt = -1;

    boolean gridView() { return "buyer".equals(sview()) || add(); }

    boolean serverSearch() { return add() && stepNo() == 2 && "item".equals(str(model, "priceKind", "")); }

    void rebuildGrid() {
        gridDirty = false;
        gcells.clear();
        String q = search.trim().toLowerCase(java.util.Locale.ROOT);
        if ("buyer".equals(sview())) {
            for (JsonElement e : trades()) {
                JsonObject t = e.getAsJsonObject();
                JsonObject g = obj(t, "give");
                JsonObject cell = new JsonObject();
                cell.addProperty("i", (int) num(t, "i", 0));
                cell.addProperty("id", str(g, "id", ""));
                cell.addProperty("stack", str(g, "stack", ""));
                cell.addProperty("name", str(g, "name", ""));
                cell.addProperty("n", (int) num(g, "n", 1));
                cell.addProperty("dim", t.has("soldOut") && t.get("soldOut").getAsBoolean());
                if (q.isEmpty() || cellName(cell).toLowerCase(java.util.Locale.ROOT).contains(q)) gcells.add(cell);
            }
        } else if (add()) {
            for (JsonElement e : arr(model, "grid")) {
                JsonObject cell = e.getAsJsonObject();
                if (serverSearch() || q.isEmpty() || cellName(cell).toLowerCase(java.util.Locale.ROOT).contains(q)) gcells.add(cell);
            }
        }
        int maxScroll = Math.max(0, totalRows() - ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
    }

    String cellName(JsonObject cell) {
        String n = str(cell, "name", "");
        if (n.isEmpty() && info != null) n = info.name(str(cell, "id", ""));
        return n;
    }

    @Override
    int totalRows() {
        return (gcells.size() + COLS - 1) / COLS;
    }

    int gcellAt() {
        if (!gridView()) return -1;
        float mx = mouseX - ox, my = mouseY - oy;
        int x0 = slotX(0), y0 = slotY(0);
        if (mx < x0 || my < y0) return -1;
        int col = (int) ((mx - x0) / 18), row = (int) ((my - y0) / 18);
        if (col >= COLS || row >= ROWS) return -1;
        int i = (scroll + row) * COLS + col;
        return i < gcells.size() ? i : -1;
    }

    boolean cellSelected(JsonObject cell) {
        if ("buyer".equals(sview())) return (int) num(cell, "i", -1) == sel();
        String s = str(model, "selectedStack", null);
        return s != null && s.equals(str(cell, "stack", ""));
    }

    void drawStallGrid(HudCanvas c, long now) {
        if (gridDirty) rebuildGrid();
        int hover = gcellAt();
        boolean counts = !(add() && stepNo() == 2 && "item".equals(str(model, "priceKind", "")));
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int i = (scroll + row) * COLS + col;
                if (i >= gcells.size()) continue;
                JsonObject cl = gcells.get(i);
                float x = ox + slotX(col), y = oy + slotY(row);
                if (cellSelected(cl)) L.draw(c, "slot_selected", x - 1, y - 1, 1f);
                boolean dim = cl.has("dim") && cl.get("dim").getAsBoolean();
                int n = counts && !(dim && add()) ? (int) num(cl, "n", 1) : 1;
                c.stack(str(cl, "stack", ""), str(cl, "id", ""), dim && "buyer".equals(sview()) ? 1 : Math.min(999, n), x + 1, y + 1, 1);
                c.layer(250);
                if (dim) L.draw(c, "slot_dim", x + 1, y + 1, 1f);
                if (i == hover && !dim) L.draw(c, "slot_hover", x + 1, y + 1, 1f);
                c.endLayer();
                if (dim && "buyer".equals(sview())) { // sold out: a red 0 where the count was
                    c.layer(260);
                    c.text("0", x + 18 - c.width("0"), y + 10, 0xFFFF5040);
                    c.endLayer();
                }
            }
        }
        if (gcells.isEmpty()) {
            String t = !search.isEmpty() ? "No items match" : "buyer".equals(sview()) ? "Nothing for sale yet" : "Nothing here";
            emptyText = t;
            emptySearch = false;
            drawEmptyPlate(c);
        }
        drawScrollbar(c);
    }

    // ---- the owner's rows and ledger, or the new stall's info (06a, 06b, 06d) ----
    int rowY(int i) {
        JsonArray ys = L.obj("owner_rows").getAsJsonArray("y");
        return i < ys.size() ? ys.get(i).getAsInt() : 74 + i * 26;
    }

    int rowAt() {
        JsonObject r = L.obj("owner_rows");
        int x0 = Layout.i(r, "x0", 42), x1 = Layout.i(r, "x1", 207), h = Layout.i(r, "h", 24);
        for (int i = 0; i < 3; i++) if (over(x0, rowY(i), x1 - x0, h)) return i;
        return -1;
    }

    boolean canAdd() { return model.has("canAdd") && model.get("canAdd").getAsBoolean(); }

    void drawRows(HudCanvas c) {
        L.place(c, "owner_panel", ox, oy);
        JsonObject r = L.obj("owner_rows");
        int x0 = Layout.i(r, "x0", 42), x1 = Layout.i(r, "x1", 207);
        JsonArray tr = trades();
        int hover = rowAt();
        for (int i = 0; i < Math.min(3, tr.size()); i++) {
            JsonObject t = tr.get(i).getAsJsonObject();
            int y = rowY(i);
            if (i == sel()) L.draw(c, "owner_row_selected", ox + x0 - 1, oy + y - 1, 1f);
            JsonObject g = obj(t, "give"), p = obj(t, "price");
            L.draw(c, "owner_slot", ox + x0 + 3, oy + y + 3, 1f);
            c.stack(str(g, "stack", ""), str(g, "id", ""), (int) num(g, "n", 1), ox + x0 + 4, oy + y + 4, 1);
            L.draw(c, "owner_arrow", ox + x0 + 26, oy + y + 9, 1f);
            if (p != null && "marks".equals(str(p, "kind", ""))) {
                L.draw(c, "marks_coin_small", ox + x0 + 38, oy + y + 7.5f, 1f);
                c.text(str(p, "text", Anim.commas((long) num(p, "n", 0))), ox + x0 + 51, oy + y + 8, 0xFF000000 | GOLD, 0xFF000000 | shadowOf(GOLD));
            } else if (p != null) {
                L.draw(c, "owner_slot", ox + x0 + 37, oy + y + 3, 1f);
                c.stack(str(p, "stack", ""), str(p, "id", ""), (int) num(p, "n", 1), ox + x0 + 38, oy + y + 4, 1);
            }
            String st = str(t, "stockText", "");
            int col = (long) num(t, "stock", 1) < 1 ? RED : 0xFFFFFF;
            c.text(st, ox + x1 - 4 - c.width(st), oy + y + 8, 0xFF000000 | col, 0xFF000000 | shadowOf(col));
            if (i == hover && i != sel()) c.fill(ox + x0, oy + y, x1 - x0, 24, 0x18FFF0D0);
        }
        if (canAdd() && tr.size() < 3) { // the free row: + Add a trade
            int i = tr.size(), y = rowY(i);
            boolean hov = hover == i;
            if (hov) L.draw(c, "owner_add_row_hover", ox + x0 + 1, oy + y + 1, 1f);
            L.draw(c, hov ? "owner_add_btn_hover" : "owner_add_btn_normal", ox + x0 + 4, oy + y + 4 + ("add".equals(pressed) ? 1 : 0), 1f);
            c.text(labelOf("add", "Add a trade"), ox + x0 + 26, oy + y + 8, 0xFF000000 | LABEL, 0xFF000000 | LABEL_SH);
        }
        if ("owner".equals(sview())) drawLedger(c);
        else drawSetupInfo(c);
    }

    String labelOf(String id, String def) {
        for (JsonElement e : arr(model, "buttons")) {
            JsonObject b = e.getAsJsonObject();
            if (id.equals(str(b, "id", ""))) return str(b, "label", def);
        }
        return def;
    }

    String noteOf(String id) {
        for (JsonElement e : arr(model, "buttons")) {
            JsonObject b = e.getAsJsonObject();
            if (id.equals(str(b, "id", ""))) return str(b, "note", "");
        }
        return "";
    }

    void drawLedger(HudCanvas c) {
        JsonObject lg = obj(model, "ledger");
        if (lg == null) return;
        float lx = ox + 43;
        // Earned: the Marks the stall made (they went to the balance at once)
        c.text("Earned", lx, oy + 155, 0xFF000000 | LABEL, 0xFF000000 | LABEL_SH);
        String earned = str(lg, "earnedText", Anim.commas((long) num(lg, "earned", 0)));
        L.draw(c, "marks_coin_small", ox + 196, oy + 153.5f, 1f);
        c.text(earned, ox + 194 - c.width(earned), oy + 155, 0xFF000000 | GOLD, 0xFF000000 | shadowOf(GOLD));
        // To collect: item prices waiting
        String tc = "To collect " + Anim.commas((long) num(lg, "toCollectCount", 0));
        c.text(tc, lx, oy + 168, 0xFF000000 | LABEL, 0xFF000000 | LABEL_SH);
        JsonArray col = arr(lg, "toCollect");
        if (col.size() > 0) c.itemScaled(str(col.get(0).getAsJsonObject(), "id", ""), lx + c.width(tc) + 3, oy + 168, 0.5f);
        ledgerButton(c, "ledger_collect", "collect", labelOf("collect", "Collect"), LABEL);
        // Rent: the first stall is free, so the line is faded; Pay rent shows only while a stall is paused
        JsonObject rent = obj(lg, "rent");
        c.text(str(rent, "text", "First stall free"), lx, oy + 182, 0xFF000000 | FADED, 0xFF000000 | FADED_SH);
        JsonObject tag = obj(model, "tag");
        if (tag != null && "paused".equals(str(tag, "state", ""))) ledgerButton(c, "ledger_payrent", "payrent", labelOf("payrent", "Pay rent"), LABEL);
        ledgerButton(c, "ledger_close", "close_stall", labelOf("close_stall", "Close stall"), RED);
    }

    void ledgerButton(HudCanvas c, String key, String id, String label, int col) {
        boolean ok = "ok".equals(buttonState(id));
        String st = !ok ? "disabled" : id.equals(pressed) ? "pressed" : over(key + "_normal") ? "hover" : "normal";
        L.place(c, key + "_" + st, ox, oy);
        JsonObject b = L.obj(key + "_normal");
        int tc = ok ? col : DISABLED;
        Layout.textCentred(c, label, ox + Layout.i(b, "x", 0) + Layout.i(b, "w", 0) / 2f, oy + Layout.i(b, "y", 0) + 6.5f + ("pressed".equals(st) ? 1 : 0),
                tc, ok ? shadowOf(tc) : -1);
    }

    void drawSetupInfo(HudCanvas c) {
        JsonObject in = obj(model, "info");
        if (in == null) return;
        float lx = ox + 43, y = oy + 155;
        c.text(str(in, "readyText", ""), lx, y, 0xFF000000 | LABEL, 0xFF000000 | LABEL_SH);
        y += 14;
        for (JsonElement e : arr(in, "lines")) {
            for (String ln : wrap(c, e.getAsString(), 160)) { c.text(ln, lx, y, 0xFF000000 | FADED, 0xFF000000 | FADED_SH); y += 10; }
            y += 4;
        }
    }

    static java.util.List<String> wrap(HudCanvas c, String s, int w) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String t = line.length() == 0 ? word : line + " " + word;
            if (c.width(t) > w && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(word); }
            else line = new StringBuilder(t);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    // ---- Add a trade: the step plaques (06e to 06h) ----
    void drawSteps(HudCanvas c) {
        for (JsonElement e : arr(model, "steps")) {
            JsonObject s = e.getAsJsonObject();
            int n = (int) num(s, "n", 1);
            String st = str(s, "state", "locked");
            String look = "on".equals(st) ? "current" : "done".equals(st) ? "done" : "upcoming";
            String key = "step_plaque_" + n + "_" + look;
            if (!L.has(key)) key = "step_plaque_" + n + "_" + ("upcoming".equals(look) ? "done" : "current");
            if (!L.has(key)) continue;
            L.place(c, key, ox, oy);
            JsonObject b = L.obj(key);
            int col = "on".equals(st) ? CREAM_ACTIVE : "done".equals(st) ? LABEL : "ok".equals(st) ? DIM : DARK;
            c.text(n + " " + str(s, "label", ""), ox + Layout.i(b, "x", 0) + 5, oy + Layout.i(b, "y", 0) + 4, 0xFF000000 | col,
                    "on".equals(st) || "done".equals(st) ? 0xFF000000 | shadowOf(col) : 0);
        }
    }

    int stepAt() {
        for (JsonElement e : arr(model, "steps")) {
            JsonObject s = e.getAsJsonObject();
            int n = (int) num(s, "n", 1);
            for (String look : new String[]{"current", "done", "upcoming"}) {
                String key = "step_plaque_" + n + "_" + look;
                if (L.has(key) && over(key)) return n;
            }
        }
        return -1;
    }

    String stepState(int n) {
        for (JsonElement e : arr(model, "steps")) {
            JsonObject s = e.getAsJsonObject();
            if ((int) num(s, "n", 0) == n) return str(s, "state", "locked");
        }
        return "locked";
    }

    // ---- the right panel ----
    void plainHeader(HudCanvas c, String text) {
        // the switch track without its slider: the plain dark strip, with the header in cream
        c.fill(ox + 229, oy + 56, 86, 13, 0xFF000000 | Anim.rgb(50, 32, 19));
        Layout.textCentred(c, text, ox + 271, oy + 62, HEAD, shadowOf(HEAD));
    }

    void buyerHeader(HudCanvas c) {
        L.place(c, "switch_slide_00", ox, oy);
        JsonObject t = L.obj("switch_text");
        JsonArray buy = t.getAsJsonArray("buy");
        Layout.textCentred(c, "BUY", ox + buy.get(0).getAsFloat(), oy + buy.get(1).getAsFloat(), CREAM_ACTIVE, shadowOf(CREAM_ACTIVE));
        float nd = now - lockNudgeAt < 200 ? (float) Math.round(Math.sin((now - lockNudgeAt) / 200.0 * Math.PI * 3)) : 0;
        JsonObject lk = L.obj("switch_sell_locked");
        L.place(c, "switch_sell_locked", ox, oy, nd, 0, 1f);
        c.text("SELL", ox + Layout.i(lk, "x", 273) + 15 + nd, oy + Layout.i(lk, "y", 55) + 3, 0xFF000000 | DARK, 0);
    }

    JsonObject priceKind(String id) {
        for (JsonElement e : arr(model, "priceKinds")) {
            JsonObject k = e.getAsJsonObject();
            if (id.equals(str(k, "id", ""))) return k;
        }
        return null;
    }

    void priceHeader(HudCanvas c) {
        boolean marks = "marks".equals(str(model, "priceKind", "item"));
        L.place(c, marks ? "switch_slide_00" : L.has("switch_slide_item") ? "switch_slide_item" : "switch_slide_07", ox, oy);
        JsonObject t = L.obj("switch_text");
        JsonArray a = t.getAsJsonArray("buy"), b = t.getAsJsonArray("sell");
        JsonObject mk = priceKind("marks"), it = priceKind("item");
        boolean mLocked = mk != null && "locked".equals(str(mk, "state", "ok"));
        float nd = now - lockNudgeAt < 200 ? (float) Math.round(Math.sin((now - lockNudgeAt) / 200.0 * Math.PI * 3)) : 0;
        int mc = marks ? CREAM_ACTIVE : mLocked ? DARK : SWITCH_OFF;
        Layout.textCentred(c, str(mk, "label", "Marks").toUpperCase(java.util.Locale.ROOT), ox + a.get(0).getAsFloat() + (mLocked ? nd : 0), oy + a.get(1).getAsFloat(), mc, marks ? shadowOf(mc) : -1);
        int ic = marks ? SWITCH_OFF : CREAM_ACTIVE;
        Layout.textCentred(c, str(it, "label", "Item").toUpperCase(java.util.Locale.ROOT), ox + b.get(0).getAsFloat(), oy + b.get(1).getAsFloat(), ic, marks ? -1 : shadowOf(ic));
    }

    void eraseFavFrame(HudCanvas c) {
        // the Trade panel's favourite button frame isn't part of the stall panel: cover it with the plank beside it
        c.sprite(L.tex("background"), ox + 299, oy + 90, 228, 90, 19, 20, 340, 233, 1f, 1f, 0xFFFFFF);
    }

    // The stall has no trade history, so the history button's frame is covered with the wall beside it.
    void eraseHistoryFrame(HudCanvas c) {
        JsonObject h = L.obj("history_btn_normal");
        int x = Layout.i(h, "x", 194), y = Layout.i(h, "y", 50);
        c.sprite(L.tex("background"), ox + x - 1, oy + y - 1, x - 1 - 90, y - 1, 20, 20, 340, 233, 1f, 1f, 0xFFFFFF);
    }

    void lineIcon(HudCanvas c, String icon, float right, float y) {
        if (icon == null || icon.isEmpty()) return;
        if ("marks".equals(icon)) L.draw(c, "marks_coin_small", right - 10, y - 1.5f, 1f);
        else c.itemScaled(icon, right - 8, y, 0.5f);
    }

    void drawStallPanel(HudCanvas c, long now) {
        if (undoFresh) {
            JsonObject u = obj(model, "undo");
            undoEnd = now + (long) num(u, "msLeft", 10000);
            undoFresh = false;
        }
        if (noticeFresh) { noticeAt = now; noticeFresh = false; }
        heldRepeat(now);
        sendQty();
        JsonObject p = panel();
        String v = sview();
        // header strip
        if ("buyer".equals(v)) buyerHeader(c);
        else if (add() && stepNo() == 2) priceHeader(c);
        else plainHeader(c, p == null ? (add() ? "What to sell" : "") : str(p, "title", ""));
        eraseFavFrame(c);
        JsonObject give = p == null ? null : obj(p, "give");
        if (give == null && add() && stepNo() == 2) give = obj(model, "give");
        boolean have = give != null && !str(give, "id", "").isEmpty();
        JsonObject text = L.obj("text");
        if (have) {
            JsonObject nm = text.getAsJsonObject("item_name");
            String name = str(give, "name", "");
            if (name.isEmpty() && info != null) name = info.name(str(give, "id", ""));
            int x0 = Layout.i(nm, "x0", 229), x1 = Layout.i(nm, "x1", 313);
            float cy = Layout.f(nm, "cy", 79);
            c.clip((int) (ox + x0), (int) (oy + cy - 6), (int) (ox + x1), (int) (oy + cy + 6));
            if (c.width(name) <= x1 - x0) Layout.textCentred(c, name, ox + (x0 + x1) / 2f, oy + cy, 0xFFFFFF, shadowOf(0xFFFFFF));
            else c.text(name, ox + x0, oy + cy - 4, 0xFFFFFFFF);
            c.endClip();
            JsonObject sc = L.obj("showcase_item");
            c.stack(str(give, "stack", ""), str(give, "id", ""), (int) num(give, "n", 1), ox + Layout.i(sc, "x", 255), oy + Layout.i(sc, "y", 97), 2);
        }
        // amount
        int q = qty(), max = qtyMax();
        boolean live = p != null && max > 0;
        boolean minusOk = live && q > 1, plusOk = live && q < max;
        qtyButton(c, "qty_minus", minusOk, 0);
        qtyButton(c, "qty_plus", plusOk, 0);
        L.place(c, amountFocused ? "qty_field_focused" : "qty_field_normal", ox, oy);
        if (p != null && (live || q > 0)) {
            JsonObject a = text.getAsJsonObject("amount");
            String at = amountFocused && amountTyped != null ? amountTyped : Anim.commas(q);
            if (amountFocused && (now / 500) % 2 == 0) at = at + "_";
            float cx = ox + Layout.f(a, "cx", 271), cy = oy + Layout.f(a, "cy", 149);
            String unit = str(p, "unit", "");
            if ("marks".equals(unit) || "item".equals(unit)) { // the price amount carries its coin or item
                float tw = c.width(at), w = 10 + 2 + tw, x = Math.round(cx - w / 2f);
                if ("marks".equals(unit)) L.draw(c, "marks_coin_small", x, cy - 5.5f, 1f);
                else c.itemScaled(str(obj(p, "unitItem"), "id", ""), x + 1, cy - 4, 0.5f);
                c.text(at, x + 12, cy - 4, 0xFFFFFFFF, 0xFF000000 | shadowOf(0xFFFFFF));
            } else Layout.textCentred(c, at, cx, cy, 0xFFFFFF, shadowOf(0xFFFFFF));
        }
        // the two lines
        if (p != null) {
            JsonArray lines = arr(p, "lines");
            JsonObject l1 = text.getAsJsonObject("each_label"), l2 = text.getAsJsonObject("stock_label");
            int right = text.has("stock_value_right") ? text.get("stock_value_right").getAsInt() : 314;
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                JsonObject ln = lines.get(i).getAsJsonObject();
                JsonObject at = i == 0 ? l1 : l2;
                float ly = oy + Layout.i(at, "y", 165);
                c.text(str(ln, "label", ""), ox + Layout.i(at, "x", 228), ly, 0xFF000000 | LABEL, 0xFF000000 | LABEL_SH);
                String icon = str(ln, "icon", ""), val = str(ln, "value", "");
                float vr = ox + right + 1 - (icon.isEmpty() ? 1 : 12);
                lineIcon(c, icon, ox + right + 1, ly);
                c.text(val, vr - c.width(val), ly, 0xFFFFFFFF, 0xFF000000 | shadowOf(0xFFFFFF));
            }
        }
        drawNotice(c, now);
        drawStallTrade(c, now, p);
        drawLeftButton(c, now, p);
    }

    // The green button: Buy shows the total with its item or coin; the rest show their label.
    void drawStallTrade(HudCanvas c, long now, JsonObject p) {
        String btn = p == null ? "disabled" : str(p, "button", "disabled");
        boolean ok = !"disabled".equals(btn) && !"soldout".equals(btn);
        float dx = 0;
        if (now - shakeAt < 300) dx = (float) Math.round(Math.sin((now - shakeAt) / 300.0 * Math.PI * 4) * 2 * (1 - (now - shakeAt) / 300.0));
        String st = ok ? "trade_buy_" + ("trade".equals(pressed) ? "pressed" : over("trade_buy_normal") ? "hover" : "normal") : "soldout".equals(btn) ? "trade_soldout" : "trade_disabled";
        L.place(c, st, ox, oy, dx, 0, 1f);
        JsonObject b = L.obj("trade_buy_normal");
        float bx = ox + Layout.i(b, "x", 252) + dx, bw = Layout.i(b, "w", 64), by = oy + Layout.i(b, "y", 190);
        float cy = by + 11 + ("trade".equals(pressed) && ok ? 1 : 0);
        if ("soldout".equals(btn)) { Layout.textCentred(c, "Sold out", bx + bw / 2f, by + 11, Anim.rgb(150, 150, 150), -1); return; }
        if (p == null) return;
        int col = ok ? 0xFFFFFF : Anim.rgb(184, 168, 144);
        if ("buyer".equals(sview())) {
            JsonObject t = obj(p, "total");
            if (t == null) return;
            String n = Anim.commas((long) num(t, "n", 0));
            float tw = c.width(n), iw = "marks".equals(str(t, "kind", "")) ? 17 * 0.625f : 16, gap = 3, total = iw + gap + tw;
            float x = Math.round(bx + (bw - total) / 2f);
            if ("marks".equals(str(t, "kind", ""))) c.sprite(L.tex("marks_coin_static"), x, cy - iw / 2f, 0, 0, 17, 17, 17, 17, 0.625f, ok ? 1f : 0.5f, 0xFFFFFF);
            else c.stack(str(t, "stack", ""), str(t, "id", ""), 1, x, cy - 8, 1);
            c.text(n, x + iw + gap, cy - 4, 0xFF000000 | col, ok ? 0xFF000000 | shadowOf(col) : 0);
            return;
        }
        String id = "owner".equals(sview()) ? "restock" : "setup".equals(sview()) ? "open_stall" : "add_done".equals(btn) ? "add_done" : "next";
        String label = labelOf(id, "Next");
        Layout.textCentred(c, label, bx + bw / 2f, cy, col, ok ? shadowOf(col) : -1);
    }

    // The spot left of the green button: Undo (buyer), Remove this trade (owner, setup), Back (Add a trade).
    void drawLeftButton(HudCanvas c, long now, JsonObject p) {
        String v = sview();
        if ("buyer".equals(v)) { drawUndo(c, now); return; }
        if (add()) {
            String st = "back".equals(pressed) ? "undo_pressed" : over("undo_active") ? "undo_hover" : "undo_active";
            L.place(c, st, ox, oy);
            return;
        }
        boolean ok = p != null && p.has("remove") && p.get("remove").getAsBoolean() && sel() >= 0;
        if (!ok) { L.place(c, "undo_disabled", ox, oy); return; }
        boolean prs = "remove".equals(pressed);
        L.place(c, "remove_btn_normal", ox, oy, 0, prs ? 1 : 0, 1f);
        if (!prs && over("remove_btn_normal")) c.fill(ox + L.x("remove_btn_normal") + 1, oy + L.y("remove_btn_normal") + 1, 20, 20, 0x22FFFFFF);
    }

    // ---- close-stall confirm (parchment) ----
    float[] sdlg;
    Object sdlgKey;
    long sdlgAt;

    JsonObject stallConfirm() { return obj(model, "confirm"); }

    void drawStallConfirm(HudCanvas c, long now) {
        JsonObject cf = stallConfirm();
        if (cf == null) { sdlg = null; sdlgKey = null; return; }
        if (sdlgKey == null || !sdlgKey.equals(str(cf, "token", "x"))) { sdlgKey = str(cf, "token", "x"); sdlgAt = now; }
        long saved = viewAt;
        viewAt = sdlgAt;
        c.layer(450);
        float[] d = dialogFrame(c, "dialog_buy_confirm", now);
        sdlg = d;
        dialogTitle(c, d, str(cf, "title", "Close your stall?"));
        float y = d[1] + 25;
        for (String ln : wrap(c, str(cf, "text", ""), (int) d[2] - 20)) { Layout.textCentred(c, ln, d[0] + d[2] / 2f, y + 4, INK, -1); y += 10; }
        float by = d[1] + d[3] - 25;
        String no = str(cf, "cancel", "Keep it open"), yes = str(cf, "confirm", "Close stall");
        cw = Math.max(62, c.width(no) + 10);
        yw = Math.max(62, c.width(yes) + 10);
        float gap = Math.max(4, (d[2] - cw - yw) / 3f);
        pbuttonW(c, "cancel", no, d[0] + gap, by, cw, "dlg_cancel");
        pbuttonW(c, "danger", yes, d[0] + d[2] - gap - yw, by, yw, "dlg_ok");
        c.endLayer();
        viewAt = saved;
    }

    int cw = 62, yw = 62;

    // A parchment button of any width: the 62 px art stretched from its middle (ends kept).
    void pbuttonW(HudCanvas c, String kind, String label, float x, float y, int w, String key) {
        boolean hov = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + 17;
        String st = key.equals(pressed) ? "pressed" : hov ? "hover" : "normal";
        String tex = "pbtn_" + kind + "_" + st;
        if (w <= 62) L.draw(c, tex, x, y, 1f);
        else {
            int tw = L.texW(tex), th = L.texH(tex), e = 6;
            c.sprite(L.tex(tex), x, y, 0, 0, e, th, tw, th, 1f, 1f, 0xFFFFFF);
            for (int k = e; k < w - e; k += tw - 2 * e) c.sprite(L.tex(tex), x + k, y, e, 0, Math.min(tw - 2 * e, w - e - k), th, tw, th, 1f, 1f, 0xFFFFFF);
            c.sprite(L.tex(tex), x + w - e, y, tw - e, 0, e, th, tw, th, 1f, 1f, 0xFFFFFF);
        }
        int col = "cancel".equals(kind) ? INK : PBTN_LIGHT;
        Layout.textCentred(c, label, x + w / 2f, y + 8.5f + (key.equals(pressed) ? 1 : 0), col, "cancel".equals(kind) ? -1 : Anim.rgb(90, 24, 16));
    }

    // ---- drawing ----
    @Override
    public void render(HudCanvas c, int screenW, int screenH, int mx, int my, long now) {
        this.now = now;
        ox = (screenW - W) / 2;
        oy = (screenH - H) / 2;
        sw = screenW;
        sh = screenH;
        mouseX = mx;
        mouseY = my;
        if (serverSearch() && searchTypedAt >= 0 && now - searchTypedAt > 300) {
            searchTypedAt = -1;
            JsonObject f = new JsonObject();
            f.addProperty("search", search);
            host.act("add_search", f);
        }
        L.place(c, "background", ox, oy);
        eraseHistoryFrame(c);
        drawTitleAndBalance(c, now);
        JsonObject tag = obj(model, "tag");
        if (tag != null) {
            String st = str(tag, "state", "open");
            String key = L.has("stall_tag_" + st) ? "stall_tag_" + st : "stall_tag_open";
            L.place(c, key, ox, oy);
            JsonObject b = L.obj(key);
            int col = Anim.rgb(236, 244, 220);
            Layout.textCentred(c, str(tag, "label", "Open"), ox + Layout.i(b, "x", 147) + Layout.i(b, "w", 48) / 2f, oy + Layout.i(b, "y", 43) + 9, col, shadowOf(Anim.rgb(40, 90, 30)));
        }
        drawSearch(c);
        if (add()) drawSteps(c);
        if (gridView()) drawStallGrid(c, now);
        else if (rows()) drawRows(c);
        drawStallPanel(c, now);
        drawStallConfirm(c, now);
        drawStallTooltip(c);
    }

    void drawStallTooltip(HudCanvas c) {
        if (stallConfirm() != null) return;
        java.util.List<String> l = new java.util.ArrayList<>();
        java.util.List<Integer> col = new java.util.ArrayList<>();
        int gi = gcellAt();
        if (gi >= 0) {
            JsonObject cl = gcells.get(gi);
            l.add(cellName(cl)); col.add(TT_NAME);
            if ("buyer".equals(sview())) {
                for (JsonElement e : trades()) {
                    JsonObject t = e.getAsJsonObject();
                    if ((int) num(t, "i", -1) != (int) num(cl, "i", -2)) continue;
                    JsonObject pr = obj(t, "price");
                    String price = pr == null ? "" : "marks".equals(str(pr, "kind", "")) ? str(pr, "text", "") + " M" : num(pr, "n", 1) + " " + str(pr, "name", "");
                    l.add(num(obj(t, "give"), "n", 1) + " for " + price); col.add(TT_TEXT);
                    l.add((long) num(t, "stock", 0) < 1 ? "Sold out" : "Trades left: " + (long) num(t, "stock", 0)); col.add((long) num(t, "stock", 0) < 1 ? TT_RED : TT_TEXT);
                }
            } else if (cl.has("n") && !serverSearch()) { l.add("You have " + Anim.commas((long) num(cl, "n", 0))); col.add(TT_TEXT); }
            tooltip(c, l, col, mouseX + 12, mouseY - 12);
            return;
        }
        int ri = rows() ? rowAt() : -1;
        if (ri >= 0 && ri < trades().size()) {
            JsonObject t = trades().get(ri).getAsJsonObject();
            l.add(str(obj(t, "give"), "name", "")); col.add(TT_NAME);
            JsonObject pr = obj(t, "price");
            if (pr != null) { l.add("Price: " + ("marks".equals(str(pr, "kind", "")) ? str(pr, "text", "") + " M" : num(pr, "n", 1) + " " + str(pr, "name", ""))); col.add(TT_TEXT); }
            tooltip(c, l, col, mouseX + 12, mouseY - 12);
            return;
        }
        String tip = null;
        JsonObject p = panel();
        JsonObject lg = obj(model, "ledger");
        if ((over("trade_buy_normal")) && p != null) {
            String note = str(p, "note", "");
            if (!note.isEmpty()) { l.add(note); col.add(TT_RED); }
            String tax = str(p, "taxNote", "");
            if (!tax.isEmpty()) { l.add(tax); col.add(TT_TEXT); }
            if ("setup".equals(sview()) && noteOf("open_stall").length() > 0) { l.add(noteOf("open_stall")); col.add(TT_RED); }
        } else if (p != null && p.has("tip") && over(227, 160, 89, 26)) tip = str(p, "tip", "");
        else if (lg != null && over(42, 152, 165, 12)) tip = str(lg, "tip", "");
        else if (lg != null && over(42, 180, 100, 12)) tip = str(obj(lg, "rent"), "tip", "");
        else if (add() && stepNo() == 2 && over(223, 50, 48, 24)) {
            JsonObject mk = priceKind("marks");
            if (mk != null && "locked".equals(str(mk, "state", ""))) tip = str(mk, "note", "");
        }
        if (tip != null && !tip.isEmpty()) { l.add(tip); col.add(TT_TEXT); }
        if (!l.isEmpty()) tooltip(c, l, col, mouseX + 12, mouseY - 12);
    }

    // ---- input ----
    String heldQty;
    long heldAt, heldLast;

    void heldRepeat(long now) {
        if (heldQty == null) return;
        long held = now - heldAt;
        if (held < 400) return;
        long every = held > 2000 ? 30 : held > 1000 ? 60 : 110;
        if (now - heldLast >= every) { heldLast = now; setQty(qty() + ("qty_plus".equals(heldQty) ? step() : -step())); }
    }

    void act(String a) { host.act(a, new JsonObject()); }

    void act(String a, String k, Object v) {
        JsonObject f = new JsonObject();
        if (v instanceof Number n) f.addProperty(k, n);
        else f.addProperty(k, String.valueOf(v));
        host.act(a, f);
    }

    void stallTrade() {
        JsonObject p = panel();
        if (p == null) return;
        String btn = str(p, "button", "disabled");
        if ("disabled".equals(btn) || "soldout".equals(btn)) { shakeAt = now; return; }
        if (qtySend) { qtySend = false; lastQuoteAt = -100000; sendQtyNow(); }
        JsonObject f = new JsonObject();
        switch (sview()) {
            case "buyer" -> { f.addProperty("entryId", sel()); f.addProperty("qty", qty()); host.act("buy", f); }
            case "owner" -> { f.addProperty("entryId", sel()); f.addProperty("qty", qty()); host.act("restock", f); }
            case "setup" -> host.act("open_stall", f);
            default -> {
                if ("add_done".equals(btn)) { f.addProperty("qty", qty()); host.act("add_done", f); }
                else host.act("next", f);
            }
        }
    }

    void sendQtyNow() {
        if (qtyLocal == null) return;
        JsonObject f = new JsonObject();
        if ("setup".equals(sview())) { f.addProperty("entryId", sel()); f.addProperty("qty", qtyLocal); host.act("setstock", f); }
        else { f.addProperty("qty", qtyLocal); host.act("quote", f); }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (stallConfirm() != null) {
            if (sdlg == null) return true;
            float by = sdlg[1] + sdlg[3] - 25;
            JsonObject cf = stallConfirm();
            float gap = Math.max(4, (sdlg[2] - cw - yw) / 3f);
            if (mouseX >= sdlg[0] + gap && mouseX < sdlg[0] + gap + cw && mouseY >= by && mouseY < by + 17) { pressed = "dlg_cancel"; act("cancel_confirm"); }
            else if (mouseX >= sdlg[0] + sdlg[2] - gap - yw && mouseX < sdlg[0] + sdlg[2] - gap && mouseY >= by && mouseY < by + 17) { pressed = "dlg_ok"; act("close_stall", "token", str(cf, "token", "")); }
            return true;
        }
        if (button != 0 && button != 1) return false;
        boolean wasTyping = amountFocused;
        if (over("search_normal")) { searchFocused = true; amountFocused = false; return true; }
        searchFocused = false;
        if (over("qty_field_normal")) { amountFocused = qtyMax() > 0; amountTyped = ""; return true; }
        if (wasTyping) commitQtyTyped();
        amountFocused = false;
        if (over("qty_minus_normal") || over("qty_plus_normal")) {
            String k = over("qty_minus_normal") ? "qty_minus" : "qty_plus";
            if (button == 1) setQty("qty_plus".equals(k) ? qtyMax() : 1);
            else { setQty(qty() + ("qty_plus".equals(k) ? step() : -step())); heldQty = k; heldAt = heldLast = now; }
            pressed = k;
            return true;
        }
        if (over("trade_buy_normal")) { pressed = "trade"; stallTrade(); return true; }
        if (over("undo_active")) {
            String v = sview();
            if ("buyer".equals(v)) { if (undoEnd > now) { pressed = "undo"; act("undo"); } }
            else if (add()) { pressed = "back"; act("back"); }
            else { JsonObject p = panel(); if (p != null && sel() >= 0) { pressed = "remove"; act("remove", "entryId", sel()); } }
            return true;
        }
        if ("buyer".equals(sview()) && over(223, 50, 97, 24) && !over(223, 50, 48, 24)) { lockNudgeAt = now; return true; }
        if (add() && stepNo() == 2 && over(223, 50, 97, 24)) {
            boolean left = over(223, 50, 48, 24);
            JsonObject mk = priceKind("marks");
            if (left && mk != null && "locked".equals(str(mk, "state", ""))) { lockNudgeAt = now; return true; }
            act("add_kind", "entryId", left ? "marks" : "item");
            return true;
        }
        if (add()) {
            int s = stepAt();
            if (s > 0) { String st = stepState(s); if (!"locked".equals(st) && !"on".equals(st)) act("add_step", "entryId", s); return true; }
        }
        int gi = gcellAt();
        if (gi >= 0) {
            JsonObject cl = gcells.get(gi);
            if ("buyer".equals(sview())) act("select", "entryId", (int) num(cl, "i", 0));
            else if (add() && stepNo() == 1) act("add_pick", "entryId", str(cl, "stack", ""));
            else if (serverSearch()) act("add_want", "entryId", str(cl, "stack", ""));
            return true;
        }
        if (rows()) {
            int ri = rowAt();
            if (ri >= 0 && ri < trades().size()) { act("select", "entryId", ri); return true; }
            if (ri >= 0 && ri == trades().size() && canAdd()) { pressed = "add"; act("add"); return true; }
            if ("owner".equals(sview())) {
                if (over("ledger_collect_normal") && "ok".equals(buttonState("collect"))) { pressed = "collect"; act("collect"); return true; }
                JsonObject tag = obj(model, "tag");
                if (tag != null && "paused".equals(str(tag, "state", "")) && over("ledger_payrent_normal") && "ok".equals(buttonState("payrent"))) { pressed = "payrent"; act("payrent"); return true; }
                if (over("ledger_close_normal") && "ok".equals(buttonState("close_stall"))) { pressed = "close_stall"; act("close_stall"); return true; }
            }
        }
        return false;
    }

    void commitQtyTyped() {
        if (amountTyped != null && !amountTyped.isEmpty()) {
            try { setQty(Integer.parseInt(amountTyped.replace(",", ""))); } catch (NumberFormatException ignored) {}
        }
        amountTyped = null;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        pressed = null;
        heldQty = null;
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my) {
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (over("qty_field_normal")) { setQty(qty() + (amount > 0 ? step() : -step())); return true; }
        if (gridView() && over(slotX(0), slotY(0), COLS * 18 + 8, ROWS * 18)) {
            int maxScroll = Math.max(0, totalRows() - ROWS);
            scroll = Math.max(0, Math.min(maxScroll, scroll + (amount > 0 ? -1 : 1)));
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(char ch) {
        if (amountFocused) {
            if (Character.isDigit(ch) && (amountTyped == null ? 0 : amountTyped.length()) < 7) amountTyped = (amountTyped == null ? "" : amountTyped) + ch;
            return true;
        }
        if (searchFocused && ch >= 32 && search.length() < 40) {
            search += ch;
            onSearchChanged();
            return true;
        }
        return false;
    }

    void onSearchChanged() {
        gridDirty = true;
        scroll = 0;
        if (serverSearch()) searchTypedAt = now;
    }

    @Override
    public boolean typing() {
        return searchFocused || amountFocused;
    }

    @Override
    public boolean keyPressed(int key, boolean ctrl) {
        if (key == 256) { // Esc: closes a dialog or the typing first; in Add a trade it leaves the steps
            if (stallConfirm() != null) { act("cancel_confirm"); return true; }
            if (searchFocused || amountFocused) { searchFocused = false; amountFocused = false; amountTyped = null; return true; }
            if (add()) { act("add_cancel"); return true; }
            return false;
        }
        if (amountFocused) {
            if (key == 259 && amountTyped != null && !amountTyped.isEmpty()) amountTyped = amountTyped.substring(0, amountTyped.length() - 1);
            if (key == 257 || key == 335) { commitQtyTyped(); amountFocused = false; }
            return true;
        }
        if (searchFocused) {
            if (key == 259 && !search.isEmpty()) { search = search.substring(0, search.length() - 1); onSearchChanged(); }
            if (key == 257 || key == 335) searchFocused = false;
            return true;
        }
        return false;
    }
}
