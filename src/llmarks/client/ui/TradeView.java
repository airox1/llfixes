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
        onModelPanel();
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
        drawTitleAndBalance(c, now);
        drawSearch(c);
        drawGrid(c, now);
        drawScrollbar(c);
        drawButtons(c, now);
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

    // Balance count: eases to the new value over 400 ms when it changes; the coin shimmers once on a trade.
    long balShown = Long.MIN_VALUE, balFrom, balTo;
    long balAt, shimmerAt = -100000;

    long shownBalance(long now) {
        long b = num(model, "balance", 0);
        if (balShown == Long.MIN_VALUE) { balShown = balFrom = balTo = b; balAt = now; }
        if (b != balTo) { balFrom = balShown; balTo = b; balAt = now; }
        float p = Anim.clamp01((now - balAt) / 400f);
        p = 1 - (1 - p) * (1 - p);
        balShown = balFrom + Math.round((balTo - balFrom) * p);
        return balShown;
    }

    void drawTitleAndBalance(HudCanvas c, long now) {
        JsonObject text = L.obj("text");
        JsonObject t = text.getAsJsonObject("title");
        Layout.textCentred(c, str(model, "title", "Marks Exchange"), ox + Layout.f(t, "cx", 179), oy + Layout.f(t, "cy", 35),
                Layout.rgb(t, "col", 0xFADE96), Layout.rgb(t, "shadow", 0x28160A));
        JsonObject b = text.getAsJsonObject("balance");
        String bal = Anim.commas(shownBalance(now));
        int bw = c.width(bal);
        c.text(bal, ox + Layout.i(b, "right", 317) - bw, oy + Layout.f(b, "cy", 34) - 4,
                0xFF000000 | Layout.rgb(b, "col", 0xFFD66E), 0xFF000000 | Layout.rgb(b, "shadow", 0x462E0A));
        JsonObject coin = L.obj("balance_coin");
        int sf = (int) ((now - shimmerAt) / 40);
        if (sf >= 0 && sf < 16) // 16 frames of 17 px down the shimmer strip
            c.sprite(L.tex("marks_coin_shimmer"), ox + Layout.i(coin, "x", 245), oy + Layout.i(coin, "y", 27), 0, sf * 17, 17, 17, 17, 272, 1f, 1f, 0xFFFFFF);
        else L.draw(c, "marks_coin_static", ox + Layout.i(coin, "x", 245), oy + Layout.i(coin, "y", 27), 1f);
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

    void drawButtons(HudCanvas c, long now) {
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
        drawPanel(c, now);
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

    // ---- right panel: item, amount, trade, undo, notice (step 3) ----

    final java.util.Map<String, Integer> amounts = new java.util.HashMap<>(); // per item, for this visit
    boolean amountFocused;
    String amountTyped;          // digits while typing in the amount box
    long lastQuoteAt = -100000;
    boolean quoteWanted;
    long undoEnd = -1;           // when the undo runs out (screen clock)
    boolean undoFresh;
    JsonObject notice;           // {kind, text}
    long noticeAt = -1;
    boolean noticeFresh;
    long shakeAt = -100000, nudgeAt = -100000;
    long heldSince = -1, lastRepeat;
    String heldKey;              // qty_minus / qty_plus held down
    int heldStep;
    long now;                    // last render time

    JsonObject item() {
        return model.has("item") && model.get("item").isJsonObject() ? model.getAsJsonObject("item") : null;
    }

    JsonObject quote() {
        JsonObject it = item();
        if (it != null && it.has("quote") && it.get("quote").isJsonObject()) return it.getAsJsonObject("quote");
        return model.has("quote") && model.get("quote").isJsonObject() ? model.getAsJsonObject("quote") : null;
    }

    int maxAmount() {
        JsonObject it = item();
        return it == null ? 0 : (int) num(it, "max", 0);
    }

    int amount() {
        if (selected == null) return 1;
        return Math.max(1, amounts.getOrDefault(selected, 1));
    }

    void setAmount(int n) {
        if (selected == null) return;
        int max = Math.max(1, maxAmount());
        n = Math.max(1, Math.min(max, n));
        if (n != amount()) {
            amounts.put(selected, n);
            quoteWanted = true;
        }
    }

    // The server's answer: the env notice and sound come with a model (TradeScreen passes them on).
    JsonObject lastNoticeRef;

    public void setNotice(JsonObject n, String sound) {
        if (n != null && n != lastNoticeRef) {
            lastNoticeRef = n;
            notice = n;
            noticeFresh = true;
        }
        if ("trade_ok".equals(sound)) shimmerAt = now;
        if ("cant_afford".equals(sound)) shakeAt = now;
    }

    void onModelPanel() {
        JsonObject u = model.has("undo") && model.get("undo").isJsonObject() ? model.getAsJsonObject("undo") : null;
        if (u == null) undoEnd = -1;
        else undoFresh = true;
        // keep the remembered amount inside what the server allows now (afford / own / today's limit)
        JsonObject it = item();
        if (it != null && selected != null && amounts.containsKey(selected)) {
            int max = maxAmount();
            if (max > 0 && amounts.get(selected) > max) amounts.put(selected, max);
        }
    }

    void drawPanel(HudCanvas c, long now) {
        this.now = now;
        if (undoFresh) {
            JsonObject u = model.getAsJsonObject("undo");
            undoEnd = now + (long) num(u, "msLeft", 10000);
            undoFresh = false;
        }
        if (noticeFresh) {
            noticeAt = now;
            noticeFresh = false;
        }
        repeatHeld(now);
        if (quoteWanted && now - lastQuoteAt >= 150 && selected != null) {
            quoteWanted = false;
            lastQuoteAt = now;
            JsonObject f = new JsonObject();
            f.addProperty("entryId", selected);
            f.addProperty("qty", amount());
            host.act("quote", f);
        }
        JsonObject it = item();
        String id = it != null ? str(it, "id", selected) : selected;
        boolean have = id != null;
        JsonObject text = L.obj("text");
        if (have) {
            // name strip
            JsonObject nm = text.getAsJsonObject("item_name");
            String name = it != null && it.has("label") ? str(it, "label", "") : info == null ? id : info.name(id);
            if (info != null && id != null) name = info.name(id); // the player's own language
            int x0 = Layout.i(nm, "x0", 229), x1 = Layout.i(nm, "x1", 313);
            float cy = Layout.f(nm, "cy", 79);
            int w = c.width(name);
            if (w <= x1 - x0) {
                Layout.textCentred(c, name, ox + (x0 + x1) / 2f, oy + cy, 0xFFFFFF, shadowOf(0xFFFFFF));
            } else {
                // too long: shown from the start; slides slowly to show the rest while the mouse is on it (no scaling)
                float off = 0;
                if (over(x0, (int) cy - 6, x1 - x0, 12)) {
                    float span = w - (x1 - x0), t = (now % (long) (span * 60 + 2400)) / 60f;
                    off = Math.max(0, Math.min(span, t - 20));
                }
                c.clip((int) (ox + x0), (int) (oy + cy - 6), (int) (ox + x1), (int) (oy + cy + 6));
                c.text(name, ox + x0 - Math.round(off), oy + cy - 4, 0xFFFFFFFF);
                c.endClip();
            }
            // showcase: MC item at 2x
            JsonObject sc = L.obj("showcase_item");
            c.item(id, 1, ox + Layout.i(sc, "x", 255), oy + Layout.i(sc, "y", 97), 2);
            // favourite star
            boolean fav = it != null && it.has("fav") && it.get("fav").getAsBoolean();
            button(c, "fav_btn", true);
            boolean hov = over("fav_btn_normal");
            L.halfOrSmall(c, fav ? "icon_star_2x" : hov ? "icon_star_hover_2x" : "icon_star_off_2x", fav ? "icon_star_small" : null,
                    ox + L.x("fav_btn_normal"), oy + L.y("fav_btn_normal") + pressDy("fav_btn"), 16, 16);
            // panel lines: Each (with the mini coin), You have / Stock
            JsonArray lines = it != null ? arr(it, "lines") : new JsonArray();
            JsonObject eachL = text.getAsJsonObject("each_label"), stockL = text.getAsJsonObject("stock_label");
            int lab = Layout.rgb(eachL, "col", 0xECD6AC), labSh = Layout.rgb(eachL, "shadow", 0x462C16);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                JsonObject ln = lines.get(i).getAsJsonObject();
                JsonObject at = i == 0 ? eachL : stockL;
                float ly = oy + Layout.i(at, "y", 165);
                String lt = str(ln, "label", ""), v = str(ln, "value", "");
                if (i == 0) {
                    // "1 M per 4 items" doesn't fit beside "Each": show it as "4 for  1 (coin)"; the coin stands for M
                    java.util.regex.Matcher pm = java.util.regex.Pattern.compile("^([\\d,.]+) M per ([\\d,]+) items?$").matcher(v);
                    if (pm.matches()) { lt = pm.group(2) + " for"; v = pm.group(1); }
                    else if (v.endsWith(" M")) v = v.substring(0, v.length() - 2);
                }
                c.text(lt, ox + Layout.i(at, "x", 228), ly, 0xFF000000 | lab, 0xFF000000 | labSh);
                if (i == 0) {
                    // His fix (Dec 24): the coin sat against the panel edge; its right edge now lines up with the
                    // "You have" number below, and the price sits 2 px left of it.
                    int stockRight = text.has("stock_value_right") ? text.get("stock_value_right").getAsInt() : 314;
                    int mc = stockRight + 1 - 11, right = mc - 2;
                    c.text(v, ox + right - c.width(v), ly, 0xFFFFFFFF);
                    L.draw(c, "marks_coin_small", ox + mc, ly - 1.5f, 1f);
                } else {
                    int right = text.has("stock_value_right") ? text.get("stock_value_right").getAsInt() : 314;
                    c.text(v, ox + right - c.width(v), ly, 0xFFFFFFFF);
                }
            }
        }
        // amount row
        int amt = amount(), max = maxAmount();
        boolean minusOk = have && amt > 1, plusOk = have && amt < max;
        float nd = now - nudgeAt < 200 ? (float) Math.round(Math.sin((now - nudgeAt) / 200.0 * Math.PI * 3) * 1) : 0;
        qtyButton(c, "qty_minus", minusOk, minusOk ? 0 : nd);
        qtyButton(c, "qty_plus", plusOk, 0);
        L.place(c, amountFocused ? "qty_field_focused" : "qty_field_normal", ox, oy);
        if (have) {
            JsonObject a = text.getAsJsonObject("amount");
            String at = amountFocused && amountTyped != null ? amountTyped : Anim.commas(amt);
            if (amountFocused && (now / 500) % 2 == 0) at = at + "_";
            Layout.textCentred(c, at, ox + Layout.f(a, "cx", 271), oy + Layout.f(a, "cy", 149), 0xFFFFFF, shadowOf(0xFFFFFF));
        }
        drawNotice(c, now);
        drawTradeButton(c, now, have);
        drawUndo(c, now);
    }

    void qtyButton(HudCanvas c, String key, boolean ok, float dx) {
        String st = !ok ? "disabled" : key.equals(pressed) ? "pressed" : over(key + "_normal") ? "hover" : "normal";
        L.place(c, key + "_" + st, ox, oy, dx, 0, 1f);
    }

    String quoteState() {
        JsonObject q = quote();
        if (q == null) return null;
        if (q.has("ok") && q.get("ok").getAsBoolean()) return "ok";
        return str(q, "state", "none");
    }

    boolean quoteMatches() {
        JsonObject q = quote();
        return q != null && (!q.has("n") || (long) num(q, "n", 0) == amount());
    }

    void drawTradeButton(HudCanvas c, long now, boolean have) {
        String qs = quoteState();
        boolean ok = have && "ok".equals(qs);
        boolean poor = have && "poor".equals(qs); // can't afford: stays red, shakes on click
        float dx = 0;
        if (now - shakeAt < 300) dx = (float) Math.round(Math.sin((now - shakeAt) / 300.0 * Math.PI * 4) * 2 * (1 - (now - shakeAt) / 300.0));
        String key = sell() ? "trade_sell" : "trade_buy";
        String st;
        if (ok || poor) st = key + "_" + ("trade".equals(pressed) ? "pressed" : over(key + "_normal") ? "hover" : "normal");
        else if (have && ("soldout".equals(qs) || "limit".equals(qs) || "room".equals(qs) || "capped".equals(qs))) st = "trade_soldout";
        else st = "trade_disabled";
        L.place(c, st, ox, oy, dx, 0, 1f);
        if (!have) return;
        JsonObject q = quote();
        String price;
        if (q != null && q.has("pay")) price = Anim.commas((long) num(q, "pay", 0));
        else if (q != null && q.has("cost")) price = Anim.commas((long) num(q, "cost", 0));
        else if (q != null && "poor".equals(qs) && q.has("need")) price = Anim.commas((long) num(q, "need", 0)); // what it would cost
        else price = "";
        if (price.isEmpty() && !ok) return;
        JsonObject b = L.obj(key + "_normal"), tc = L.obj("trade_coin");
        float coinW = 17 * 0.625f, gap = 3, tw = c.width(price);
        float total = coinW + gap + tw;
        float bx = Layout.i(b, "x", 252), bw = Layout.i(b, "w", 64);
        float x = ox + bx + (bw - total) / 2f + dx, cy = oy + Layout.f(tc, "y_centre", 201) + ("trade".equals(pressed) && (ok || poor) ? 1 : 0);
        c.sprite(L.tex("marks_coin_static"), x, cy - coinW / 2f, 0, 0, 17, 17, 17, 17, 0.625f, ok || poor ? 1f : 0.5f, 0xFFFFFF);
        int col = ok || poor ? 0xFFFFFFFF : 0xFFB8A890;
        c.text(price, x + coinW + gap, cy - 4, col);
    }

    void drawUndo(HudCanvas c, long now) {
        boolean live = undoEnd > now && "ok".equals(buttonState("undo"));
        if (!live) {
            L.place(c, "undo_disabled", ox, oy);
            return;
        }
        if ("undo".equals(pressed)) { L.place(c, "undo_pressed", ox, oy); return; }
        // the gold drains out of the arrow over the 10 seconds, one row about every 0.83 s
        long left = undoEnd - now;
        int k = Math.max(0, Math.min(12, (int) ((10000 - left) / (10000 / 12.0))));
        L.place(c, over("undo_active") ? "undo_hover" : k == 0 ? "undo_active" : String.format("undo_timer_%02d", k), ox, oy);
    }

    static final java.util.Map<String, Integer> NOTICE_COL = java.util.Map.of(
            "info", Anim.rgb(214, 220, 232), "warn", Anim.rgb(255, 214, 110), "ok", Anim.rgb(160, 236, 160), "err", Anim.rgb(255, 140, 120));

    // Rises 2 px from behind the trade button in two 35 ms steps, holds about 2 s, sinks back the same way.
    void drawNotice(HudCanvas c, long now) {
        if (notice == null || noticeAt < 0) return;
        long t = now - noticeAt, hold = 2000;
        int dy;
        if (t < 35) dy = 2; else if (t < 70) dy = 1; else if (t < 70 + hold) dy = 0;
        else if (t < 105 + hold) dy = 1; else if (t < 140 + hold) dy = 2; else { notice = null; return; }
        String kind = str(notice, "kind", "info");
        if (!NOTICE_COL.containsKey(kind)) kind = "info";
        JsonObject strip = L.obj("notice_" + kind), nt = L.obj("notice_text");
        c.clip((int) (ox + Layout.i(strip, "x", 227)), (int) (oy + Layout.i(strip, "y", 176)), (int) (ox + Layout.i(strip, "x", 227) + 89), (int) (oy + 190));
        L.place(c, "notice_" + kind, ox, oy, 0, dy, 1f);
        int col = NOTICE_COL.get(kind);
        Layout.textCentred(c, str(notice, "text", ""), ox + Layout.f(nt, "cx_text", 276), oy + Layout.i(nt, "y", 177) + 4.5f + dy, col, shadowOf(col));
        c.endClip();
    }

    void repeatHeld(long now) {
        if (heldKey == null || heldSince < 0) return;
        long held = now - heldSince;
        if (held < 400) return;
        long every = held > 2000 ? 30 : held > 1000 ? 60 : 110; // speeds up while held
        if (now - lastRepeat >= every) {
            lastRepeat = now;
            setAmount(amount() + (heldKey.equals("qty_plus") ? heldStep : -heldStep));
        }
    }

    void trade() {
        if (selected == null) return;
        String qs = quoteState();
        if ("poor".equals(qs)) { shakeAt = now; return; } // can't afford: red shake, no trade
        if (!"ok".equals(qs) || !quoteMatches()) return;
        JsonObject f = new JsonObject();
        f.addProperty("entryId", selected);
        f.addProperty("qty", amount());
        host.act(sell() ? "sell" : "buy", f);
    }

    // Trade button tooltip: "Sell 4 Iron Ingot for 1", balance after, today's limit, sell caps; or why it can't trade.
    java.util.List<String> tradeTooltip(java.util.List<Integer> colors) {
        JsonObject q = quote(), it = item();
        if (q == null || selected == null) return null;
        java.util.List<String> l = new java.util.ArrayList<>();
        boolean ok = "ok".equals(quoteState());
        if (ok) {
            l.add(str(q, "text", "")); colors.add(TT_NAME);
            String ba = str(q, "balanceAfterText", null);
            if (ba != null) { l.add(ba); colors.add(TT_TEXT); }
        } else {
            l.add(str(q, "err", str(q, "text", "Can't trade this now"))); colors.add(TT_RED);
        }
        if (it != null && it.has("todayText")) { l.add(str(it, "todayText", "")); colors.add(TT_TEXT); }
        JsonObject caps = model.has("caps") && model.get("caps").isJsonObject() ? model.getAsJsonObject("caps") : null;
        if (sell() && caps != null)
            { l.add("Sold today: " + Anim.commas((long) num(caps, "day", 0)) + " / " + Anim.commas((long) num(caps, "dayCap", 0)) + " M"); colors.add(TT_TEXT);
              l.add("This week: " + Anim.commas((long) num(caps, "week", 0)) + " / " + Anim.commas((long) num(caps, "weekCap", 0)) + " M"); colors.add(TT_TEXT); }
        return l;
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
        } else if (selected != null && (over("trade_buy_normal"))) {
            lines = tradeTooltip(colors);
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
        if (over("undo_active")) return undoEnd > now ? "Undo (" + Math.max(1, (undoEnd - now + 999) / 1000) + " s)" : "Undo";
        if (selected != null && over("fav_btn_normal")) return item() != null && item().has("fav") && item().get("fav").getAsBoolean() ? "Remove from favourites" : "Add to favourites";
        if (selected != null && over("qty_minus_normal")) return "Less (Shift 16, Ctrl 64)";
        if (selected != null && over("qty_plus_normal")) return "More (Shift 16, Ctrl 64, right-click for max)";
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

    public boolean shift, ctrl; // set by the screen before each input call

    int step() {
        return ctrl ? 64 : shift ? 16 : 1;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        boolean wasAmount = amountFocused;
        amountFocused = false;
        if (wasAmount) commitTyped();
        if (selected != null) {
            if (over("qty_minus_normal")) {
                if (amount() <= 1) nudgeAt = now;
                else { pressed = "qty_minus"; heldKey = "qty_minus"; heldStep = step(); heldSince = now; setAmount(amount() - step()); }
                return true;
            }
            if (over("qty_plus_normal")) {
                if (button == 1) setAmount(Math.max(1, maxAmount())); // right-click: the most you can afford or own
                else { pressed = "qty_plus"; heldKey = "qty_plus"; heldStep = step(); heldSince = now; setAmount(amount() + step()); }
                return true;
            }
            if (over("qty_field_normal")) {
                amountFocused = true;
                amountTyped = "";
                searchFocused = false;
                return true;
            }
            if (over("fav_btn_normal")) {
                pressed = "fav_btn";
                JsonObject f = new JsonObject();
                f.addProperty("entryId", selected);
                host.act("fav", f);
                dirty = true;
                return true;
            }
            if (over("trade_buy_normal")) {
                pressed = "trade";
                trade();
                return true;
            }
        }
        if (over("undo_active")) {
            if (undoEnd > now && "ok".equals(buttonState("undo"))) {
                pressed = "undo";
                host.act("undo", new JsonObject());
            }
            return true;
        }
        if (over("switch_slide_00")) {
            JsonObject f = new JsonObject();
            f.addProperty("entryId", sell() ? "buy" : "sell");
            host.act("mode", f);
            return true;
        }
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
            if (button == 1) { // right-click: favourite shortcut
                JsonObject f = new JsonObject();
                f.addProperty("entryId", cl.id);
                host.act("fav", f);
                return true;
            }
            boolean changed = !cl.id.equals(selected);
            selected = cl.id;
            if (shift) { // a full stack, kept inside what the server allows once it answers
                int stack = info == null ? 64 : info.maxStack(cl.id);
                amounts.put(cl.id, Math.max(1, sell() && cl.own > 0 ? (int) Math.min(stack, cl.own) : stack));
            }
            if (changed || shift) {
                JsonObject f = new JsonObject();
                f.addProperty("entryId", cl.id);
                host.act("select", f);
                quoteWanted = true; // quote the remembered amount once selected
                lastQuoteAt = now;
            }
            return true;
        }
        return searchFocused;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        dragThumb = false;
        heldKey = null;
        heldSince = -1;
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
    void commitTyped() {
        if (amountTyped != null && !amountTyped.isEmpty()) {
            try { setAmount(Integer.parseInt(amountTyped)); } catch (NumberFormatException ignored) {}
        }
        amountTyped = null;
    }

    public boolean charTyped(char ch) {
        if (amountFocused) {
            if (ch >= '0' && ch <= '9' && (amountTyped == null ? 0 : amountTyped.length()) < 6) amountTyped = (amountTyped == null ? "" : amountTyped) + ch;
            return true;
        }
        if (!searchFocused || ch < 32) return false;
        if (search.length() < 50) search += ch;
        scroll = 0;
        dirty = true;
        return true;
    }

    // For the preview tool: the amount picked for the selected item.
    public void previewAmount(int n) {
        if (selected != null) amounts.put(selected, n);
    }

    // For the preview tool: set search text, sort and scroll as if typed/clicked.
    public void previewState(String search, String sort, int scroll) {
        this.search = search;
        this.sort = sort;
        rebuild();
        this.scroll = Math.min(scroll, Math.max(0, totalRows() - ROWS));
    }

    public boolean typing() {
        return searchFocused || amountFocused;
    }

    public boolean keyPressed(int key, boolean ctrl) {
        if (searchFocused && key == 256 && !search.isEmpty()) { // Esc clears the search first
            search = "";
            dirty = true;
            return true;
        }
        if (amountFocused) {
            if (key == 259 && amountTyped != null && !amountTyped.isEmpty()) amountTyped = amountTyped.substring(0, amountTyped.length() - 1);
            if (key == 257 || key == 335 || key == 256) { amountFocused = false; if (key != 256) commitTyped(); else amountTyped = null; }
            return true;
        }
        if (!searchFocused && (key == 257 || key == 335)) { // Enter = trade
            trade();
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
