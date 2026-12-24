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
    JsonObject model = new JsonObject();

    // Client-side view state (tabs, search, scroll and sort are not sent to the server)
    String openTab = "side:all";   // "side:<id>" or "top:<id>"
    String search = "";
    boolean searchFocused;

    // Screen origin in GUI pixels (the screen is centred)
    float ox, oy;
    int mouseX = -1000, mouseY = -1000;

    public TradeView(Layout layout, Host host) {
        this.L = layout;
        this.host = host;
    }

    public void setModel(JsonObject m) {
        model = m == null ? new JsonObject() : m;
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
        drawScrollbar(c);
        drawButtons(c);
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
        if (search.isEmpty() && !searchFocused) {
            c.text("Search...", ox + Layout.i(st, "x", 29), oy + Layout.i(st, "y", 31), 0xFF000000 | PLACEHOLDER, 0);
        }
        // sort icon in its box (A to Z by default)
        JsonObject sb = L.obj("sort_box");
        int x0 = Layout.i(sb, "x0", 73), y0 = Layout.i(sb, "y0", 30), x1 = Layout.i(sb, "x1", 84), y1 = Layout.i(sb, "y1", 40);
        L.halfOrSmall(c, "icon_sort_az_2x", "icon_sort_az_small", ox + x0, oy + y0, x1 - x0, y1 - y0);
    }

    void drawScrollbar(HudCanvas c) {
        JsonObject t = L.obj("thumb_greyed");
        int x = Layout.i(t, "x", 205), y0 = Layout.i(t, "track_y0", 75), y1 = Layout.i(t, "track_y1", 214);
        thumb(c, "greyed", ox + x, oy + y0, y1 - y0);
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

    // ---- input ----

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        // tabs: top
        JsonArray tabs = topTabs();
        for (int i = 0; i < Math.min(6, tabs.size()); i++) {
            if (over("tab_" + i + "_closed")) {
                openTab = "top:" + str(tabs.get(i).getAsJsonObject(), "id", "");
                return true;
            }
        }
        JsonArray side = sideTabs();
        for (int i = 0; i < Math.min(4, side.size()); i++) {
            if (over("side_tab_" + i + "_closed")) {
                openTab = "side:" + str(side.get(i).getAsJsonObject(), "id", "");
                return true;
            }
        }
        searchFocused = over("search_normal");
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
