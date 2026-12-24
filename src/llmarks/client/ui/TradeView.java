package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.Anim;
import llmarks.client.hud.HudCanvas;

// The Marks Exchange (Trade handoff v3). Draws the model the server sends and turns clicks into actions; it never
// works out a price or a balance itself. Plain Java: the game wraps it in TradeScreen, the preview tool draws it off-screen.
// Step 1: the static screen (background, tabs, switch, title, balance, buttons, search bar, scrollbar, empty panel).
public final class TradeView {
    public static final int W = 340, H = 233;

    // Colours from layout.json / mod-notes
    static final int CREAM_ACTIVE = Anim.rgb(250, 236, 200);
    static final int SWITCH_OFF = Anim.rgb(150, 112, 74);
    static final int PLACEHOLDER = Anim.rgb(150, 112, 74);

    public interface Host {
        // Sends one action to the server (ids, amounts, tabs only).
        void act(String action, JsonObject fields);
    }

    final Layout L;
    final Host host;
    final ItemInfo info;
    JsonObject model = new JsonObject();
    // Catalogs kept for the login ("sell" / "buy"): {hash, tabs, rows[[id, price, tab, daily]]}
    final java.util.Map<String, JsonObject> catalogs = new java.util.HashMap<>();

    // Client-side view state (tabs, search, scroll and sort are not sent to the server)
    String openTab = "side:all";   // "side:<id>" or "top:<id>"
    String search = "";
    boolean searchFocused;

    // Screen origin in GUI pixels (the screen is centred)
    float ox, oy;
    int mouseX = -1000, mouseY = -1000;

    public TradeView(Layout layout, Host host, ItemInfo info) {
        this.L = layout;
        this.host = host;
        this.info = info;
    }

    public void setCatalog(String list, JsonObject catalog) {
        if (list != null && catalog != null) catalogs.put(list, catalog);
        dirty = true;
    }

    public void setModel(JsonObject m) {
        String oldMode = mode();
        model = m == null ? new JsonObject() : m;
        if (!oldMode.equals(mode())) fallBackTab();
        if (model.has("item") && model.get("item").isJsonObject()) selected = str(model.getAsJsonObject("item"), "id", selected);
        dirty = true;
    }

    // Weekly / Builder / Your inventory fall back to All when the mode switches and the tab isn't there.
    void fallBackTab() {
        if (!openTab.startsWith("side:")) return;
        String id = openTab.substring(5);
        for (JsonElement e : sideTabs()) if (id.equals(str(e.getAsJsonObject(), "id", ""))) return;
        openTab = "side:all";
        scroll = 0;
    }

    public void setOpenTab(String t) {
        openTab = t;
    }

    String mode() {
        return str(model, "mode", "buy");
    }

    boolean sell() {
        return "sell".equals(mode());
    }

    public void render(HudCanvas c, int screenW, int screenH, int mx, int my, long now) {
        ox = (screenW - W) / 2;
        oy = (screenH - H) / 2;
        mouseX = mx;
        mouseY = my;
        L.place(c, "background", ox, oy);
        drawTopTabs(c);
        drawSideTabs(c);
        drawSwitch(c);
        drawTitleAndBalance(c);
        drawSearch(c);
        drawGrid(c, now);
        drawScrollbar(c);
        drawButtons(c);
        drawTooltip(c);
    }

    // ---- hit testing ----

    boolean over(String key) {
        JsonObject o = L.obj(key);
        return over(Layout.i(o, "x", 0), Layout.i(o, "y", 0), Layout.i(o, "w", 0), Layout.i(o, "h", 0));
    }

    boolean over(int x, int y, int w, int h) {
        float mx = mouseX - ox, my = mouseY - oy;
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    // ---- tabs ----

    JsonArray topTabs() {
        return arr(model, "tabs");
    }

    JsonArray sideTabs() {
        return arr(model, "sideTabs");
    }

    void drawTopTabs(HudCanvas c) {
        JsonArray tabs = topTabs();
        JsonArray slots = L.arr("tab_icon_slots");
        int open = -1;
        for (int i = 0; i < Math.min(6, tabs.size()); i++) {
            String id = str(tabs.get(i).getAsJsonObject(), "id", "");
            if (openTab.equals("top:" + id)) {
                open = i;
                continue;
            }
            L.place(c, "tab_" + i + "_closed", ox, oy);
            icon(c, tabs.get(i).getAsJsonObject(), slots, i, 0);
        }
        if (open >= 0) {
            L.place(c, "tab_" + open + "_open", ox, oy);
            icon(c, tabs.get(open).getAsJsonObject(), slots, open, 0);
        }
    }

    void icon(HudCanvas c, JsonObject tab, JsonArray slots, int i, int dy) {
        if (i >= slots.size()) return;
        JsonObject s = slots.get(i).getAsJsonObject();
        if (s.has("closed")) s = s.getAsJsonObject("closed");
        c.item(str(tab, "icon", "minecraft:chest"), 1, ox + Layout.i(s, "x", 0), oy + Layout.i(s, "y", 0) + dy);
    }

    void drawSideTabs(HudCanvas c) {
        JsonArray tabs = sideTabs();
        JsonArray slots = L.arr("side_tab_icon_slots");
        int open = -1;
        for (int i = 0; i < Math.min(4, tabs.size()); i++) {
            String id = str(tabs.get(i).getAsJsonObject(), "id", "");
            if (openTab.equals("side:" + id)) {
                open = i;
                continue;
            }
            L.place(c, "side_tab_" + i + "_closed", ox, oy);
            icon(c, tabs.get(i).getAsJsonObject(), slots, i, 0);
        }
        if (open >= 0) {
            L.place(c, "side_tab_" + open + "_open", ox, oy);
            icon(c, tabs.get(open).getAsJsonObject(), slots, open, 0);
        }
    }

    // ---- switch, title, balance ----

    void drawSwitch(HudCanvas c) {
        L.place(c, sell() ? "switch_slide_07" : "switch_slide_00", ox, oy);
        JsonObject t = L.obj("switch_text");
        JsonArray buy = t.getAsJsonArray("buy"), sellPt = t.getAsJsonArray("sell");
        String buyLabel = "BUY", sellLabel = "SELL";
        for (JsonElement e : arr(model, "modes")) {
            JsonObject m = e.getAsJsonObject();
            if ("buy".equals(str(m, "id", ""))) buyLabel = str(m, "label", buyLabel);
            if ("sell".equals(str(m, "id", ""))) sellLabel = str(m, "label", sellLabel);
        }
        boolean s = sell();
        Layout.textCentred(c, buyLabel, ox + buy.get(0).getAsFloat(), oy + buy.get(1).getAsFloat(),
                s ? SWITCH_OFF : CREAM_ACTIVE, s ? -1 : shadowOf(CREAM_ACTIVE));
        Layout.textCentred(c, sellLabel, ox + sellPt.get(0).getAsFloat(), oy + sellPt.get(1).getAsFloat(),
                s ? CREAM_ACTIVE : SWITCH_OFF, s ? shadowOf(CREAM_ACTIVE) : -1);
    }

    static int shadowOf(int rgb) {
        return ((rgb & 0xFCFCFC) >> 2);
    }

    void drawTitleAndBalance(HudCanvas c) {
        JsonObject text = L.obj("text");
        JsonObject t = text.getAsJsonObject("title");
        Layout.textCentred(c, str(model, "title", "Marks Exchange"), ox + Layout.f(t, "cx", 179), oy + Layout.f(t, "cy", 35),
                Layout.rgb(t, "col", 0xFADE96), Layout.rgb(t, "shadow", 0x28160A));
        JsonObject b = text.getAsJsonObject("balance");
        String bal = Anim.commas(num(model, "balance", 0));
        int bw = c.width(bal);
        c.text(bal, ox + Layout.i(b, "right", 317) - bw, oy + Layout.f(b, "cy", 34) - 4,
                0xFF000000 | Layout.rgb(b, "col", 0xFFD66E), 0xFF000000 | Layout.rgb(b, "shadow", 0x462E0A));
        JsonObject coin = L.obj("balance_coin");
        L.draw(c, "marks_coin_static", ox + Layout.i(coin, "x", 245), oy + Layout.i(coin, "y", 27), 1f);
    }

    // ---- search, scrollbar, buttons ----

    void drawSearch(HudCanvas c) {
        L.place(c, searchFocused ? "search_focused" : "search_normal", ox, oy);
        JsonObject m = L.obj("search_magnifier");
        float mx = ox + Layout.i(m, "x", 18), my = oy + Layout.i(m, "y", 31);
        if (c.guiScale() % 2 == 0) c.sprite(L.tex("magnifier16"), mx, my, 0, 0, 16, 16, 16, 16, 0.5f, 1f, 0xFFFFFF);
        else L.draw(c, "magnifier8", mx, my, 1f);
        JsonObject st = L.obj("search_text");
        int sx = Layout.i(st, "x", 29), sxe = Layout.i(st, "x_end", 69);
        if (search.isEmpty() && !searchFocused) {
            c.text("Search...", ox + sx, oy + Layout.i(st, "y", 31), 0xFF000000 | PLACEHOLDER, 0);
        } else {
            // the end of the text stays in view (it scrolls left as you type), with a blinking cursor
            String shown = search;
            while (c.width(shown + "_") > sxe - sx && !shown.isEmpty()) shown = shown.substring(1);
            boolean cursor = searchFocused && (System.currentTimeMillis() / 500) % 2 == 0;
            c.text(shown + (cursor ? "_" : ""), ox + sx, oy + Layout.i(st, "y", 31), 0xFFFFFFFF);
        }
        // sort icon in its box (A to Z by default)
        JsonObject sb = L.obj("sort_box");
        int x0 = Layout.i(sb, "x0", 73), y0 = Layout.i(sb, "y0", 30), x1 = Layout.i(sb, "x1", 84), y1 = Layout.i(sb, "y1", 40);
        L.halfOrSmall(c, "icon_sort_" + sort + "_2x", "icon_sort_" + sort + "_small", ox + x0, oy + y0, x1 - x0, y1 - y0);
    }

    void drawScrollbar(HudCanvas c) {
        JsonObject t = L.obj("thumb_active");
        int x = Layout.i(t, "x", 205), y0 = Layout.i(t, "track_y0", 75), y1 = Layout.i(t, "track_y1", 214);
        int track = y1 - y0;
        int total = totalRows(), visible = ROWS;
        if (total <= visible) {
            thumb(c, "greyed", ox + x, oy + y0, track);
            return;
        }
        int h = Math.max(12, Math.round(track * visible / (float) total));
        int maxScroll = total - visible;
        int y = y0 + Math.round((track - h) * (scroll / (float) maxScroll));
        thumb(c, "active", ox + x, oy + y, h);
    }

    // 3-slice thumb: top 1 px, body stretched, bottom 2 px, grip centred.
    void thumb(HudCanvas c, String set, float x, float y, int h) {
        String top = "thumb_" + set + "_top", body = "thumb_" + set + "_body", bottom = "thumb_" + set + "_bottom", grip = "thumb_" + set + "_grip";
        int th = L.texH(top), bh = L.texH(bottom);
        L.draw(c, top, x, y, 1f);
        for (int yy = th; yy < h - bh; yy++) L.draw(c, body, x, y + yy, 1f);
        L.draw(c, bottom, x, y + h - bh, 1f);
        int gh = L.texH(grip);
        L.draw(c, grip, x, y + (h - gh) / 2, 1f);
    }

    void drawButtons(HudCanvas c) {
        // History (scroll icon)
        button(c, "history_btn", true);
        L.halfOrSmall(c, "icon_scroll_2x", "icon_scroll_small", ox + L.x("history_btn_normal"), oy + L.y("history_btn_normal") + pressDy("history_btn"), 16, 16);
        // Sell all (sell mode only)
        if (sell()) {
            boolean ok = "ok".equals(buttonState("sellall"));
            button(c, "sellall_btn", ok);
            L.halfOrSmall(c, ok ? "icon_pouch_2x" : "icon_pouch_disabled_2x", "icon_pouch_small",
                    ox + L.x("sellall_btn_normal"), oy + L.y("sellall_btn_normal") + pressDy("sellall_btn"), 16, 16);
        }
        // Undo
        boolean undo = model.has("undo") && model.get("undo").isJsonObject();
        L.place(c, undo ? (over("undo_active") ? "undo_hover" : "undo_active") : "undo_disabled", ox, oy);
        // Trade button: greyed until an item is picked
        L.place(c, "trade_disabled", ox, oy);
    }

    String pressed; // button key held down

    int pressDy(String key) {
        return key.equals(pressed) ? 1 : 0;
    }

    void button(HudCanvas c, String key, boolean enabled) {
        String state = !enabled ? "disabled" : key.equals(pressed) ? "pressed" : over(key + "_normal") ? "hover" : "normal";
        if (!L.has(key + "_" + state)) state = "normal";
        L.place(c, key + "_" + state, ox, oy);
    }

    String buttonState(String id) {
        for (JsonElement e : arr(model, "buttons")) {
            JsonObject b = e.getAsJsonObject();
            if (id.equals(str(b, "id", ""))) return str(b, "state", "ok");
        }
        return "disabled";
    }

    // ---- grid ----

    static final int COLS = 9, ROWS = 8;
    int scroll;               // first visible row
    String selected;          // selected item id
    String sort = "az";       // az | cheap | pricey
    boolean dirty = true;
    java.util.List<Cell> cells = new java.util.ArrayList<>();
    String emptyText;         // shown on the empty plate
    boolean emptySearch;      // "No items match" + Clear search
    // cached item names / mods / tooltips for search and sort
    final java.util.Map<String, String> names = new java.util.HashMap<>();
    final java.util.Map<String, String> mods = new java.util.HashMap<>();
    final java.util.Map<String, String> tips = new java.util.HashMap<>();

    static final class Cell {
        String id;
        double price;
        int tab;
        int daily;
        long own;      // sell: how many you have; -1 = not counted
        boolean dim;   // not owned (sell) or sold out
        String state;  // sell: fav_locked, capped, ... from the model
        String note;
    }

    String name(String id) {
        return names.computeIfAbsent(id, i -> info == null ? i : info.name(i));
    }

    String listName() {
        JsonObject cat = model.has("catalog") && model.get("catalog").isJsonObject() ? model.getAsJsonObject("catalog") : null;
        return str(cat, "list", sell() ? "sell" : "buy");
    }

    JsonObject catalog() {
        return catalogs.get(listName());
    }

    // Rebuilds the visible list when the tab, search, sort, mode, catalog or favourites change. Client side only.
    void rebuild() {
        dirty = false;
        cells.clear();
        emptyText = null;
        emptySearch = false;
        JsonObject cat = catalog();
        if (cat == null) {
            emptyText = "Loading...";
            return;
        }
        JsonObject own = model.has("own") && model.get("own").isJsonObject() ? model.getAsJsonObject("own") : new JsonObject();
        JsonObject states = model.has("states") && model.get("states").isJsonObject() ? model.getAsJsonObject("states") : new JsonObject();
        java.util.Set<String> favs = new java.util.HashSet<>();
        for (JsonElement e : arr(model, "favs")) favs.add(e.getAsString());
        int tabIndex = -1;
        if (openTab.startsWith("top:")) {
            String id = openTab.substring(4);
            JsonArray tabs = arr(cat, "tabs");
            for (int i = 0; i < tabs.size(); i++) if (id.equals(str(tabs.get(i).getAsJsonObject(), "id", ""))) tabIndex = i;
        }
        boolean favTab = openTab.equals("side:favs");
        String q = search.trim().toLowerCase(java.util.Locale.ROOT);
        for (JsonElement e : arr(cat, "rows")) {
            JsonArray r = e.getAsJsonArray();
            Cell cl = new Cell();
            cl.id = r.get(0).getAsString();
            cl.price = r.size() > 1 ? r.get(1).getAsDouble() : 0;
            cl.tab = r.size() > 2 ? r.get(2).getAsInt() : -1;
            cl.daily = r.size() > 3 ? r.get(3).getAsInt() : 0;
            if (info != null && !info.exists(cl.id)) continue;
            if (tabIndex >= 0 && cl.tab != tabIndex) continue;
            if (favTab && !favs.contains(cl.id)) continue;
            if (!q.isEmpty() && !matches(cl.id, q)) continue;
            if (sell()) {
                cl.own = own.has(cl.id) ? own.get(cl.id).getAsLong() : 0;
                cl.dim = cl.own <= 0;
            } else {
                cl.own = -1;
            }
            if (sell() && states.has(cl.id) && states.get(cl.id).isJsonObject()) {
                cl.state = str(states.getAsJsonObject(cl.id), "state", null);
                cl.note = str(states.getAsJsonObject(cl.id), "note", null);
            }
            cells.add(cl);
        }
        java.util.Comparator<Cell> byName = java.util.Comparator.comparing(cl -> name(cl.id).toLowerCase(java.util.Locale.ROOT));
        switch (sort) {
            case "cheap" -> cells.sort(java.util.Comparator.<Cell>comparingDouble(cl -> cl.price).thenComparing(byName));
            case "pricey" -> cells.sort(java.util.Comparator.<Cell>comparingDouble(cl -> -cl.price).thenComparing(byName));
            default -> cells.sort(byName);
        }
        // Sell mode: what you own first, so it isn't lost among thousands of dimmed items
        if (sell()) cells.sort(java.util.Comparator.comparing(cl -> cl.dim));
        if (cells.isEmpty()) {
            if (!q.isEmpty()) {
                emptySearch = true;
                emptyText = "No items match '" + search.trim() + "'.";
            } else if (favTab) {
                emptyText = "Star items with right-click or F to see them here";
            } else {
                emptyText = "Nothing here yet";
            }
        }
        scroll = Math.max(0, Math.min(scroll, totalRows() - ROWS));
    }

    // JEI-style search: plain = name, @ = mod, # = tooltip, $ = tag. Several words must all match.
    boolean matches(String id, String q) {
        for (String w : q.split("\\s+")) {
            if (w.isEmpty()) continue;
            boolean ok;
            if (w.startsWith("@")) ok = mods.computeIfAbsent(id, i -> info == null ? i : info.mod(i).toLowerCase(java.util.Locale.ROOT)).contains(w.substring(1))
                    || id.substring(0, Math.max(0, id.indexOf(':'))).contains(w.substring(1));
            else if (w.startsWith("#")) ok = tips.computeIfAbsent(id, i -> info == null ? "" : String.join("\n", info.tooltip(i)).toLowerCase(java.util.Locale.ROOT)).contains(w.substring(1));
            else if (w.startsWith("$")) ok = info != null && info.tagMatches(id, w.substring(1));
            else ok = name(id).toLowerCase(java.util.Locale.ROOT).contains(w);
            if (!ok) return false;
        }
        return true;
    }

    int totalRows() {
        return (cells.size() + COLS - 1) / COLS;
    }

    int slotX(int col) {
        return Layout.i(L.obj("slots"), "x0", 41) + col * 18;
    }

    int slotY(int row) {
        return Layout.i(L.obj("slots"), "y0", 73) + row * 18;
    }

    // Cell index under the mouse, or -1.
    int cellAt() {
        float mx = mouseX - ox, my = mouseY - oy;
        int x0 = slotX(0), y0 = slotY(0);
        if (mx < x0 || my < y0) return -1;
        int col = (int) ((mx - x0) / 18), row = (int) ((my - y0) / 18);
        if (col >= COLS || row >= ROWS) return -1;
        int i = (scroll + row) * COLS + col;
        return i < cells.size() ? i : -1;
    }

    void drawGrid(HudCanvas c, long now) {
        if (dirty) rebuild();
        int hover = cellAt();
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int i = (scroll + row) * COLS + col;
                if (i >= cells.size()) continue;
                Cell cl = cells.get(i);
                float x = ox + slotX(col), y = oy + slotY(row);
                boolean sel = cl.id.equals(selected);
                if (sel) L.draw(c, "slot_selected", x - 1, y - 1, 1f);
                // Counts up to 999 fit in a slot; above that the slot shows 1k+ (the only short number, it marks a slot that is full) and the tooltip has the full number.
                c.item(cl.id, cl.own > 999 ? 1 : (int) Math.max(1, cl.own), x + 1, y + 1);
                if (cl.own > 999) {
                    c.layer(200);
                    c.text("1k+", x + 18 - c.width("1k+"), y + 10, 0xFFFFFFFF);
                    c.endLayer();
                }
                if (cl.dim) L.draw(c, "slot_dim", x + 1, y + 1, 1f);
                if ("fav_locked".equals(cl.state) || "locked".equals(cl.state)) L.draw(c, "slot_mark_lock", x + 2, y + 2, 1f);
                else if ("capped".equals(cl.state)) L.draw(c, "slot_mark_limit", x + 2, y + 2, 1f);
                if (i == hover && !cl.dim) L.draw(c, "slot_hover", x + 1, y + 1, 1f);
            }
        }
        if (emptyText != null) drawEmptyPlate(c);
    }

    void drawEmptyPlate(HudCanvas c) {
        JsonObject p = L.obj("empty_plate");
        int w = Math.max(110, c.width(emptyText) + 20), h = Layout.i(p, "h", 53);
        int cx = Layout.i(p, "x", 67) + Layout.i(p, "w", 113) / 2;
        int x = cx - w / 2, y = Layout.i(p, "y", 115);
        if (!emptySearch) h = 28;
        L.nine(c, "empty_plate", ox + x, oy + y, w, h, 5);
        Layout.textCentred(c, emptyText, ox + cx, oy + y + (emptySearch ? 13 : h / 2f), Anim.rgb(236, 214, 172), Anim.rgb(70, 44, 22));
        if (emptySearch) {
            boolean hov = over("clear_btn_normal");
            String st = "clear".equals(pressed) ? "clear_btn_pressed" : hov ? "clear_btn_hover" : "clear_btn_normal";
            L.place(c, st, ox, oy);
            JsonObject b = L.obj("clear_btn_normal");
            Layout.textCentred(c, "Clear search", ox + Layout.i(b, "x", 81) + Layout.i(b, "w", 83) / 2f,
                    oy + Layout.i(b, "y", 139) + 8 + ("clear".equals(pressed) ? 1 : 0), Anim.rgb(236, 214, 172), Anim.rgb(70, 44, 22));
        }
    }

    // "1.5 M each" or "1 M per 20 items" (the real charge is always worked out on the server)
    static String priceText(double p) {
        if (p <= 0) return "";
        if (p >= 1) {
            String v = p == Math.rint(p) ? Anim.commas((long) p) : String.format(java.util.Locale.ROOT, "%.2f", p).replaceAll("0+$", "").replaceAll("\\.$", "");
            return v + " M each";
        }
        return "1 M per " + Anim.commas(Math.round(1 / p)) + " items";
    }

    // ---- tooltips (wood skin) ----

    static final int TT_NAME = Anim.rgb(255, 255, 255);
    static final int TT_LINE = Anim.rgb(70, 46, 24);
    static final int TT_SHADOW = Anim.rgb(20, 12, 6);
    static final int TT_TEXT = Anim.rgb(236, 214, 172);
    static final int TT_RED = Anim.rgb(255, 120, 100);

    void drawTooltip(HudCanvas c) {
        java.util.List<String> lines = null;
        java.util.List<Integer> colors = new java.util.ArrayList<>();
        int hover = cellAt();
        if (hover >= 0) {
            Cell cl = cells.get(hover);
            lines = new java.util.ArrayList<>();
            lines.add(name(cl.id)); colors.add(TT_NAME);
            if (cl.price > 0) { lines.add(priceText(cl.price)); colors.add(TT_TEXT); }
            if (sell()) { lines.add("You have: " + Anim.commas(Math.max(0, cl.own))); colors.add(TT_TEXT); }
            else { lines.add("Stock: no limit"); colors.add(TT_TEXT); }
            if (cl.daily > 0) {
                long used = 0;
                JsonObject lim = model.has("limits") && model.get("limits").isJsonObject() ? model.getAsJsonObject("limits") : null;
                if (lim != null && lim.has(cl.id)) used = lim.get(cl.id).getAsLong();
                lines.add("Today: " + Anim.commas(used) + " / " + Anim.commas(cl.daily)); colors.add(TT_TEXT);
            }
            if (cl.note != null) { lines.add(cl.note); colors.add(TT_RED); }
        } else {
            String t = controlTooltip();
            if (t != null) { lines = java.util.List.of(t); colors.add(TT_NAME); }
        }
        if (lines == null) return;
        tooltip(c, lines, colors, mouseX + 12, mouseY - 12);
    }

    // A short name for the control under the mouse (his rule: every tab, button and control has one).
    String controlTooltip() {
        JsonArray tabs = topTabs();
        for (int i = 0; i < Math.min(6, tabs.size()); i++)
            if (over("tab_" + i + "_closed")) return str(tabs.get(i).getAsJsonObject(), "label", "");
        JsonArray side = sideTabs();
        for (int i = 0; i < Math.min(4, side.size()); i++)
            if (over("side_tab_" + i + "_closed")) return str(side.get(i).getAsJsonObject(), "label", "");
        if (over("history_btn_normal")) return "Recent trade history";
        if (sell() && over("sellall_btn_normal")) return "Sell all";
        if (over("undo_active")) return "Undo";
        JsonObject sb = L.obj("sort_box");
        if (over(Layout.i(sb, "x0", 73), Layout.i(sb, "y0", 30), Layout.i(sb, "x1", 84) - Layout.i(sb, "x0", 73), Layout.i(sb, "y1", 40) - Layout.i(sb, "y0", 30)))
            return "Sort: " + switch (sort) { case "cheap" -> "cheapest first"; case "pricey" -> "priciest first"; default -> "A-Z"; };
        if (over("search_normal")) return "Search: name, @mod, #tooltip, $tag";
        if (over("switch_slide_00")) return sell() ? "Switch to Buy" : "Switch to Sell";
        return null;
    }

    void tooltip(HudCanvas c, java.util.List<String> lines, java.util.List<Integer> colors, float x, float y) {
        int w = 0;
        for (String l : lines) w = Math.max(w, c.width(l));
        w += 8;
        int h = 6 + lines.size() * 10 + (lines.size() > 1 ? 2 : 0);
        // keep it on the screen
        float sw = ox * 2 + W, sh = oy * 2 + H;
        if (x + w > sw - 2) x = x - w - 24;
        if (y + h > sh - 2) y = sh - 2 - h;
        if (y < 2) y = 2;
        x = Math.round(x);
        y = Math.round(y);
        c.layer(400);
        // 1 px drop shadow right/bottom, then the nine-slice skin
        c.fill(x + 1, y + 1, w, h, 0xFF000000 | TT_SHADOW);
        L.nine(c, "tooltip", x, y, w, h, 3);
        float ty = y + 4;
        for (int i = 0; i < lines.size(); i++) {
            c.text(lines.get(i), x + 4, ty, 0xFF000000 | colors.get(i), 0xFF000000 | shadowOf(colors.get(i)));
            ty += 10;
            if (i == 0 && lines.size() > 1) {
                c.fill(x + 3, ty - 1, w - 6, 1, 0xFF000000 | TT_LINE);
                ty += 2;
            }
        }
        c.endLayer();
    }

    // ---- input ----

    boolean dragThumb;

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        JsonArray tabs = topTabs();
        for (int i = 0; i < Math.min(6, tabs.size()); i++) {
            if (over("tab_" + i + "_closed")) {
                setTab("top:" + str(tabs.get(i).getAsJsonObject(), "id", ""));
                return true;
            }
        }
        JsonArray side = sideTabs();
        for (int i = 0; i < Math.min(4, side.size()); i++) {
            if (over("side_tab_" + i + "_closed")) {
                setTab("side:" + str(side.get(i).getAsJsonObject(), "id", ""));
                return true;
            }
        }
        JsonObject sb = L.obj("sort_box");
        if (over(Layout.i(sb, "x0", 73), Layout.i(sb, "y0", 30), Layout.i(sb, "x1", 84) - Layout.i(sb, "x0", 73), Layout.i(sb, "y1", 40) - Layout.i(sb, "y0", 30))) {
            sort = switch (sort) { case "az" -> "cheap"; case "cheap" -> "pricey"; default -> "az"; };
            dirty = true;
            return true;
        }
        searchFocused = over("search_normal");
        if (emptySearch && over("clear_btn_normal")) {
            pressed = "clear";
            return true;
        }
        if (thumbHit()) {
            dragThumb = true;
            dragTo(my);
            return true;
        }
        int cell = cellAt();
        if (cell >= 0) {
            Cell cl = cells.get(cell);
            selected = cl.id;
            JsonObject f = new JsonObject();
            f.addProperty("entryId", cl.id);
            host.act("select", f);
            return true;
        }
        return searchFocused;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        dragThumb = false;
        if ("clear".equals(pressed) && over("clear_btn_normal")) {
            search = "";
            dirty = true;
        }
        pressed = null;
        return false;
    }

    public boolean mouseDragged(double mx, double my) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (dragThumb) {
            dragTo(my);
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        int max = Math.max(0, totalRows() - ROWS);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(amount)));
        return true;
    }

    boolean thumbHit() {
        JsonObject t = L.obj("thumb_active");
        int x = Layout.i(t, "x", 205), y0 = Layout.i(t, "track_y0", 75), y1 = Layout.i(t, "track_y1", 214);
        return totalRows() > ROWS && over(x - 1, y0, 7, y1 - y0);
    }

    void dragTo(double my) {
        JsonObject t = L.obj("thumb_active");
        int y0 = Layout.i(t, "track_y0", 75), y1 = Layout.i(t, "track_y1", 214);
        float p = Anim.clamp01((float) ((my - oy - y0) / (y1 - y0)));
        scroll = Math.round(p * Math.max(0, totalRows() - ROWS));
    }

    void setTab(String t) {
        if (!t.equals(openTab)) {
            openTab = t;
            scroll = 0;
            dirty = true;
        }
    }

    // Typing into the search box (Ctrl+F focuses it; Esc is the screen's close).
    public boolean charTyped(char ch) {
        if (!searchFocused || ch < 32) return false;
        if (search.length() < 50) search += ch;
        scroll = 0;
        dirty = true;
        return true;
    }

    // For the preview tool: set search text, sort and scroll as if typed/clicked.
    public void previewState(String search, String sort, int scroll) {
        this.search = search;
        this.sort = sort;
        rebuild();
        this.scroll = Math.min(scroll, Math.max(0, totalRows() - ROWS));
    }

    public boolean typing() {
        return searchFocused;
    }

    public boolean keyPressed(int key, boolean ctrl) {
        if (searchFocused && key == 256 && !search.isEmpty()) { // Esc clears the search first
            search = "";
            dirty = true;
            return true;
        }
        if (ctrl && key == 70) { // F
            searchFocused = true;
            return true;
        }
        if (searchFocused && key == 259) { // backspace
            if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
            dirty = true;
            return true;
        }
        return false;
    }

    // ---- json helpers ----

    static String str(JsonObject o, String k, String def) {
        try {
            return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def;
        } catch (Throwable t) {
            return def;
        }
    }

    static long num(JsonObject o, String k, long def) {
        try {
            return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : def;
        } catch (Throwable t) {
            return def;
        }
    }

    static JsonArray arr(JsonObject o, String k) {
        JsonElement e = o == null ? null : o.get(k);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }
}
