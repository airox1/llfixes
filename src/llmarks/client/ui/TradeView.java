package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.Anim;
import llmarks.client.hud.HudCanvas;

// The Marks Exchange (Trade handoff v3). Draws the model the server sends and turns clicks into actions; it never
// works out a price or a balance itself. Plain Java: the game wraps it in TradeScreen, the preview tool draws it off-screen.
// Step 1: the static screen (background, tabs, switch, title, balance, buttons, search bar, scrollbar, empty panel).
public class TradeView {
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
        if (wantSell != null && wantSell == sell()) wantSell = null;   // the server took the switch
        if (wantSell == null && sDir == 0) { sFrame = sell() ? 7 : 0; landedSell = sell(); }
        rememberSideTabs();
        // His test.14 note: clicking through items sometimes jumped back to the one before. An answer to an earlier
        // click can land after a newer click; the clicked item stays picked until an answer for it arrives.
        if (model.has("item") && model.get("item").isJsonObject()) {
            String mid = str(model.getAsJsonObject("item"), "id", selected);
            if (pendingSel == null || pendingSel.equals(mid) || now - pendingSelAt > 3000) { selected = mid; pendingSel = null; }
        }
        dirty = true;
        onModelPanel();
        onModelWeekly();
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
        this.now = now;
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
        drawGridVeil(c);
        drawScrollbar(c);
        drawButtons(c, now);
        sw = screenW;
        sh = screenH;
        drawHistory(c, now);
        drawSellAll(c, now);
        drawConfirm(c, now);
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

    // Weekly stock hides the category tabs and shows the countdown plaque instead.
    boolean weeklyTab() {
        return !sell() && openTab.equals("side:weekly");
    }

    boolean builderTab() {
        return !sell() && openTab.equals("side:builder");
    }

    // Tab switch (the Dec 19 handoff design): each tab's "open amount" eases 45% a frame (30 ms) toward 0 or 1, drawn as the
    // open texture over the closed one at that alpha, so the old tab fades shut while the new one fades open (about 120 ms).
    // Once the new tab has settled its icon pops up 1 px for 60 ms (the *_open_pop texture). Spam clicks just retarget the easing.
    final java.util.Map<String, Float> tabAmt = new java.util.HashMap<>();
    long tabAnimAt = 0, popStart = -1, gridSwitchAt = -1;
    String popTab = null;
    static final long POP_MS = 60, VEIL_MS = 150;

    void stepTabs() {
        boolean first = tabAnimAt == 0;
        float k = first ? 1f : (float) (1 - Math.pow(0.55, Math.min(50, Math.max(0, now - tabAnimAt)) / 30.0));   // dt capped so a slow frame doesn't skip the fade
        tabAnimAt = now;
        java.util.Set<String> keys = new java.util.HashSet<>(tabAmt.keySet());
        keys.add(openTab);
        for (String key : keys) {
            float target = key.equals(openTab) ? 1f : 0f, v = tabAmt.getOrDefault(key, first ? target : 0f);
            v += (target - v) * k;
            if (Math.abs(target - v) < 0.02f) {
                if (target == 1f && v != 1f && popTab == null && !first) { popTab = key; popStart = now; }
                v = target;
            }
            tabAmt.put(key, v);
        }
        if (popTab != null && (!popTab.equals(openTab) || now - popStart >= POP_MS)) popTab = null;
    }

    float tabAmount(String key) {
        Float v = tabAmt.get(key);
        return v == null ? (key.equals(openTab) ? 1f : 0f) : v;
    }

    // One row of tabs: closed ones first, then every tab that is partly or fully open, least open first (the open one on top).
    void drawTabRow(HudCanvas c, JsonArray tabs, int max, String prefix, String keyPrefix, JsonArray slots) {
        int n = Math.min(max, tabs.size());
        java.util.List<Integer> opening = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            JsonObject t = tabs.get(i).getAsJsonObject();
            float a = tabAmount(keyPrefix + str(t, "id", ""));
            if (a < 1f) {
                L.place(c, prefix + i + "_closed", ox, oy, 0, 0, rowAlpha);
                if (rowIcons) icon(c, t, slots, i, 0);
                if (a <= 0f && "locked".equals(str(t, "state", "ok"))) { // greyed: the server has it switched off
                    JsonObject o = L.obj(prefix + i + "_closed");
                    c.layer(250);
                    c.fill(ox + Layout.i(o, "x", 12) + 2, oy + Layout.i(o, "y", 70) + 2, Layout.i(o, "w", 30) - 4, Layout.i(o, "h", 28) - 4, 0x8C140C06);
                    c.endLayer();
                }
            }
            if (a > 0f) opening.add(i);
        }
        opening.sort(java.util.Comparator.comparingDouble(i -> tabAmount(keyPrefix + str(tabs.get(i).getAsJsonObject(), "id", ""))));
        for (int i : opening) {
            JsonObject t = tabs.get(i).getAsJsonObject();
            String key = keyPrefix + str(t, "id", "");
            float a = tabAmount(key);
            boolean pop = key.equals(popTab);
            String tex = prefix + i + (pop && L.has(prefix + i + "_open_pop") ? "_open_pop" : "_open");
            L.place(c, tex, ox, oy, 0, 0, a * rowAlpha);
            if (a >= 0.5f && rowIcons) icon(c, t, slots, i, pop ? -1 : 0);
        }
    }

    void drawTopTabs(HudCanvas c) {
        stepTabs();
        if (weeklyTab()) { drawWeeklyPlaque(c); return; }
        drawTabRow(c, topTabs(), 6, "tab_", "top:", L.arr("tab_icon_slots"));
    }

    // The grid's new contents come in under a dark veil that lifts over 150 ms with the tab fade (items themselves can't fade).
    void drawGridVeil(HudCanvas c) {
        if (gridSwitchAt < 0) return;
        float t = (now - gridSwitchAt) / (float) VEIL_MS;
        if (t >= 1f) { gridSwitchAt = -1; return; }
        float e = 1 - (1 - t) * (1 - t);   // ease out
        int alpha = Math.round(0xB0 * (1 - e));
        c.layer(260);
        c.fill(ox + slotX(0), oy + slotY(0), COLS * 18, ROWS * 18, (alpha << 24) | 0x1E120A);
        c.endLayer();
    }

    void icon(HudCanvas c, JsonObject tab, JsonArray slots, int i, int dy) {
        if (i >= slots.size()) return;
        JsonObject s = slots.get(i).getAsJsonObject();
        if (s.has("closed")) s = s.getAsJsonObject("closed");
        c.item(str(tab, "icon", "minecraft:chest"), 1, ox + Layout.i(s, "x", 0), oy + Layout.i(s, "y", 0) + dy);
    }

    void drawSideTabs(HudCanvas c) {
        String m = wantSell != null ? (wantSell ? "sell" : "buy") : mode();
        JsonArray want = sideTabsByMode.getOrDefault(m, sideTabs());
        if (shownSide == null) shownSide = want;
        if (!want.equals(shownSide)) { prevSide = shownSide; shownSide = want; sideFadeAt = now; }
        long t = now - sideFadeAt;
        if (prevSide != null && sideFadeAt >= 0 && t < 80) {
            float k = t < 40 ? 1 / 3f : 2 / 3f;   // two steps, 40 ms each
            rowAlpha = 1 - k; rowIcons = t < 40;
            drawTabRow(c, prevSide, 4, "side_tab_", "side:", L.arr("side_tab_icon_slots"));
            rowAlpha = k; rowIcons = t >= 40;
            drawTabRow(c, shownSide, 4, "side_tab_", "side:", L.arr("side_tab_icon_slots"));
            rowAlpha = 1f; rowIcons = true;
            return;
        }
        drawTabRow(c, shownSide, 4, "side_tab_", "side:", L.arr("side_tab_icon_slots"));
    }

    float rowAlpha = 1f;
    boolean rowIcons = true;

    // ---- switch, title, balance ----

    // BUY / SELL switch, his approved spec (Trade handoff v3, switch-buy-to-sell.gif): frames 01..06 show for 60, 50, 50,
    // 50, 60, 60 ms, then the knob rests on 07 (Sell) or 00 (Buy); Sell to Buy plays them backwards. A click mid-slide
    // turns back from the frame it is on. The labels and the trade button change when the knob lands. The switch moves
    // at once; if the server keeps the old mode, it slides back.
    static final int[] FRAME_MS = {0, 60, 50, 50, 50, 60, 60, 0};
    Boolean wantSell;
    int sFrame = -1, sDir;
    long sStepAt, modeClickAt;
    boolean landedSell;
    String pendingSel;
    long pendingSelAt;

    int switchFrame() {
        if (sFrame < 0) { sFrame = sell() ? 7 : 0; landedSell = sell(); }
        while (sDir != 0 && sFrame > 0 && sFrame < 7 && now - sStepAt >= FRAME_MS[sFrame]) {
            sStepAt += FRAME_MS[sFrame];
            sFrame += sDir;
        }
        if (sDir != 0 && (sFrame == 0 || sFrame == 7)) { landedSell = sFrame == 7; sDir = 0; }
        if (wantSell != null && now - modeClickAt > 2500) {   // no answer, or the server said no: back to what it says
            wantSell = null;
            if (sell() != (sDir > 0 || (sDir == 0 && sFrame == 7))) turnSwitch(sell());
        }
        return sFrame;
    }

    void turnSwitch(boolean toSell) {
        switchFrame();
        int dir = toSell ? 1 : -1;
        if (sDir == 0) {
            if ((toSell && sFrame == 7) || (!toSell && sFrame == 0)) return;
            sFrame += dir;
        }
        sDir = dir;
        sStepAt = now;
    }

    void flipSwitch() {
        switchFrame();
        boolean toSell = !(sDir != 0 ? sDir > 0 : sFrame == 7);
        turnSwitch(toSell);
        wantSell = toSell;
        modeClickAt = now;
        gridSwitchAt = now;
    }

    // The side tab column for each mode as last seen, so the switch can show the other mode's tabs at once; when the
    // column changes it crossfades in 2 steps of 40 ms (a11-mode-switch-side-tabs.gif).
    final java.util.Map<String, JsonArray> sideTabsByMode = new java.util.HashMap<>();
    JsonArray shownSide, prevSide;
    long sideFadeAt = -1;

    void rememberSideTabs() {
        JsonArray t = arr(model, "sideTabs");
        if (t.size() > 0) sideTabsByMode.put(mode(), t);
    }

    void drawSwitch(HudCanvas c) {
        L.place(c, String.format("switch_slide_%02d", switchFrame()), ox, oy);
        JsonObject t = L.obj("switch_text");
        JsonArray buy = t.getAsJsonArray("buy"), sellPt = t.getAsJsonArray("sell");
        String buyLabel = "BUY", sellLabel = "SELL";
        for (JsonElement e : arr(model, "modes")) {
            JsonObject m = e.getAsJsonObject();
            if ("buy".equals(str(m, "id", ""))) buyLabel = str(m, "label", buyLabel);
            if ("sell".equals(str(m, "id", ""))) sellLabel = str(m, "label", sellLabel);
        }
        boolean s = landedSell;   // the colours swap when the knob lands
        Layout.textCentred(c, buyLabel, ox + buy.get(0).getAsFloat(), oy + buy.get(1).getAsFloat(),
                s ? SWITCH_OFF : CREAM_ACTIVE, s ? -1 : shadowOf(CREAM_ACTIVE));
        if (sellLocked()) { // Weekly stock / Builder: Sell darkened with a padlock; a click only nudges it
            float nd = now - lockNudgeAt < 200 ? (float) Math.round(Math.sin((now - lockNudgeAt) / 200.0 * Math.PI * 3)) : 0;
            JsonObject lk = L.obj("switch_sell_locked");
            L.place(c, "switch_sell_locked", ox, oy, nd, 0, 1f);
            c.text(sellLabel, ox + Layout.i(lk, "x", 273) + 15 + nd, oy + Layout.i(lk, "y", 55) + 3, 0xFF000000 | Anim.rgb(96, 70, 46), 0);
            return;
        }
        Layout.textCentred(c, sellLabel, ox + sellPt.get(0).getAsFloat(), oy + sellPt.get(1).getAsFloat(),
                s ? CREAM_ACTIVE : SWITCH_OFF, s ? shadowOf(CREAM_ACTIVE) : -1);
    }

    long lockNudgeAt = -100000;

    boolean sellLocked() {
        return weeklyTab() || builderTab();
    }

    static int shadowOf(int rgb) {
        return ((rgb & 0xFCFCFC) >> 2);
    }

    // Balance: the HUD's change animation (reels, tint, +/- pop) on every change the model brings (his test.13 note).
    final llmarks.client.hud.ScreenBalance bal = new llmarks.client.hud.ScreenBalance();
    long shimmerAt = -100000;

    long shownBalance(long now) {
        bal.set(num(model, "balance", 0), now);
        return bal.value();
    }

    void drawTitleAndBalance(HudCanvas c, long now) {
        JsonObject text = L.obj("text");
        JsonObject t = text.getAsJsonObject("title");
        Layout.textCentred(c, str(model, "title", "Marks Exchange"), ox + Layout.f(t, "cx", 170), oy + Layout.f(t, "cy", 35),
                Layout.rgb(t, "col", 0xFADE96), Layout.rgb(t, "shadow", 0x28160A));
        JsonObject b = text.getAsJsonObject("balance");
        shownBalance(now);
        // text top 1 px lower than before (cy 35): it touched the top of its box in his test.13 shot
        bal.draw(c, null, ox + Layout.i(b, "right", 317), oy + Layout.f(b, "cy", 35) - 4,
                Layout.rgb(b, "col", 0xFFD66E), Layout.rgb(b, "shadow", 0x462E0A), now);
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

    // The server's view of the selected item. A click shows the new item at once (his test.13 note: it appeared late), so
    // the model's item counts only once it is the clicked one; until then the panel draws from the catalog row.
    // Every action goes through here. With the Builder side tab open, select / quote / buy (and the confirm's buy) carry
    // "list":"builder", so the server sells the build-only item at the Builder price (his test.13 acacia wood).
    void act(String a, JsonObject f) {
        if (builderTab() && (a.equals("select") || a.equals("quote") || a.equals("buy")) && !f.has("list")) f.addProperty("list", "builder");
        host.act(a, f);
    }

    JsonObject item() {
        if (!(model.has("item") && model.get("item").isJsonObject())) return null;
        JsonObject it = model.getAsJsonObject("item");
        if (selected != null && !selected.equals(str(it, "id", selected))) return null;
        return it;
    }

    JsonObject quote() {
        JsonObject it = item();
        if (it == null && selected != null) return null;   // the clicked item's quote hasn't come yet
        if (it != null && it.has("quote") && it.get("quote").isJsonObject()) return it.getAsJsonObject("quote");
        return model.has("quote") && model.get("quote").isJsonObject() ? model.getAsJsonObject("quote") : null;
    }

    int maxAmount() {
        JsonObject it = item();
        return it == null ? 0 : (int) num(it, "max", 0);
    }

    // Whole prices (Dec 28): an item worth under 1 M is traded in lots of N ("1 M per 3 items"), so amounts go in
    // steps of the lot. The item view carries lot; older servers don't, so it's worked out from the price (1/N).
    int lot() {
        JsonObject it = item();
        if (it == null) return 1;
        if (it.has("lot")) return Math.max(1, (int) num(it, "lot", 1));
        double p = dnum(it, "price", 1);
        return p > 0 && p < 1 ? (int) Math.max(1, Math.round(1 / p)) : 1;
    }

    int amount() {
        if (selected == null) return 1;
        return Math.max(lot(), amounts.getOrDefault(selected, lot()));
    }

    void setAmount(int n) {
        if (selected == null) return;
        int lot = lot();
        int max = Math.max(lot, maxAmount() / lot * lot);
        n = Math.max(lot, Math.min(max, n / lot * lot));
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
            int max = maxAmount(), lot = lot(), a = amounts.get(selected);
            if (max > 0 && a > max) a = max;
            amounts.put(selected, Math.max(lot, a / lot * lot));   // whole lots only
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
        if (quoteWanted && now - lastQuoteAt >= 60 && selected != null) {
            quoteWanted = false;
            lastQuoteAt = now;
            JsonObject f = new JsonObject();
            f.addProperty("entryId", selected);
            f.addProperty("qty", amount());
            act("quote", f);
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
            JsonArray lines = it != null ? arr(it, "lines") : catalogLines(id);
            JsonObject eachL = text.getAsJsonObject("each_label"), stockL = text.getAsJsonObject("stock_label");
            int lab = Layout.rgb(eachL, "col", 0xECD6AC), labSh = Layout.rgb(eachL, "shadow", 0x462C16);
            // The notice and Build only strips sit on the second line; the game draws text after pictures, so a hidden
            // "You have" count would show through them (Dec 27, his test.6 play): skip that line while a strip is up.
            boolean stripUp = (notice != null && noticeAt >= 0) || (builderTab() && have);
            for (int i = 0; i < Math.min(stripUp ? 1 : 2, lines.size()); i++) {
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
                    v = fit(c, v, right - (Layout.i(at, "x", 228) + c.width(lt) + 4));
                    c.text(v, ox + right - c.width(v), ly, 0xFFFFFFFF);
                    L.draw(c, "marks_coin_small", ox + mc, ly - 1.5f, 1f);
                } else {
                    int right = text.has("stock_value_right") ? text.get("stock_value_right").getAsInt() : 314;
                    v = fit(c, v, right - (Layout.i(at, "x", 228) + c.width(lt) + 4));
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
        if (builderTab() && have) { // the Build only strip stays up over the second panel line
            JsonObject nb = L.obj("notice_build_only"), nt = L.obj("notice_text");
            float bx = ox + Layout.i(nb, "x", 227), by = oy + Layout.i(nb, "y", 176);
            L.draw(c, "notice_build_only", bx, by, 1f);
            L.halfOrSmall(c, "icon_brick_2x", "icon_brick_small", bx + 4, by + 3, 7, 5);
            int col = Anim.rgb(255, 214, 110);
            Layout.textCentred(c, "Build only", ox + Layout.f(nt, "cx_text", 276), by + 7, col, shadowOf(col));   // 1 row clear of the rim
        }
        drawNotice(c, now);
        drawTradeButton(c, now, have);
        drawUndo(c, now);
    }

    // Until the server answers a click: the price line from the catalog row (grid cell) the player clicked.
    JsonArray catalogLines(String id) {
        JsonArray out = new JsonArray();
        for (Cell cl : cells) {
            if (id == null || !id.equals(cl.id) || cl.price <= 0) continue;
            String v = priceText(cl.price);
            if (v.endsWith(" each")) v = v.substring(0, v.length() - 5);
            JsonObject ln = new JsonObject();
            ln.addProperty("label", "Each");
            ln.addProperty("value", v);
            out.add(ln);
            break;
        }
        return out;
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
        String key = landedSell ? "trade_sell" : "trade_buy";
        String st;
        if (ok || poor) st = key + "_" + ("trade".equals(pressed) ? "pressed" : over(key + "_normal") ? "hover" : "normal");
        else if (have && ("soldout".equals(qs) || "limit".equals(qs) || "room".equals(qs) || "capped".equals(qs))) st = "trade_soldout";
        else st = "trade_disabled";
        L.place(c, st, ox, oy, dx, 0, 1f);
        if (!have) return;
        if ("trade_soldout".equals(st)) { // faded label: why it can't trade
            String why = "soldout".equals(qs) ? "Sold out" : "room".equals(qs) ? "Inventory full" : "Limit reached";
            JsonObject b = L.obj("trade_soldout");
            Layout.textCentred(c, why, ox + Layout.i(b, "x", 252) + Layout.i(b, "w", 64) / 2f + dx, oy + Layout.i(b, "y", 190) + 11, Anim.rgb(150, 150, 150), -1);
            return;
        }
        JsonObject q = quote();
        String price;
        long local = localTotal();
        if (local > 0 && !quoteMatches()) price = Anim.commas(local);   // his test.14 note: the total follows the amount at once
        else if (q != null && q.has("pay")) price = Anim.commas((long) num(q, "pay", 0));
        else if (q != null && q.has("cost")) price = Anim.commas((long) num(q, "cost", 0));
        else if (q != null && "poor".equals(qs) && q.has("need")) price = Anim.commas((long) num(q, "need", 0)); // what it would cost
        else price = "";
        if (price.isEmpty() && !ok) return;
        JsonObject b = L.obj(key + "_normal"), tc = L.obj("trade_coin");
        float bx = Layout.i(b, "x", 252), bw = Layout.i(b, "w", 64);
        // Big totals (whole numbers, Dec 28): tighten the gap, then drop the coin, so 1,500,000 or 23,040,000 still fits.
        float room = bw - 6, coinW = 17 * 0.625f, gap = 3, tw = c.width(price);
        if (coinW + gap + tw > room) gap = 1;
        boolean coin = coinW + gap + tw <= room;
        if (!coin) { coinW = 0; gap = 0; price = fit(c, price, (int) room); tw = c.width(price); }
        float total = coinW + gap + tw;
        float x = ox + bx + (bw - total) / 2f + dx, cy = oy + Layout.f(tc, "y_centre", 201) + ("trade".equals(pressed) && (ok || poor) ? 1 : 0);
        if (coin) c.sprite(L.tex("marks_coin_static"), x, cy - coinW / 2f, 0, 0, 17, 17, 17, 17, 0.625f, ok || poor ? 1f : 0.5f, 0xFFFFFF);
        int col = ok || poor ? 0xFFFFFFFF : 0xFFB8A890;
        c.text(price, x + coinW + gap, cy - 4, col);
    }

    // The total for the amount picked, worked out here until the server's quote for that amount arrives: the item's
    // price times the amount, rounded up when buying and down when selling, at least 1 M (the server's rule).
    long localTotal() {
        if (selected == null) return 0;
        double p = 0;
        JsonObject it = item();
        if (it != null && it.has("price")) p = dnum(it, "price", 0);
        if (p <= 0) for (Cell cl : cells) if (selected.equals(cl.id) && cl.price > 0) { p = cl.price; break; }
        if (p <= 0) return 0;
        double t = p * amount();
        long v = landedSell ? (long) Math.floor(t + 1e-9) : (long) Math.ceil(t - 1e-9);
        return Math.max(1, v);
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
        // Text fits in the 72 px beside the badge ("Sold for 36,000" becomes "Sold 36,000" first); a longer line
        // slides left at 40 px/s after 0.9 s so the whole of it, numbers included, can be read, and the strip
        // stays up long enough for that (Dec 28: cutting it with "..." hid amounts).
        String text = str(notice, "text", "");
        int room = 72;
        if (c.width(text) > room) text = text.replaceFirst("^(Sold|Bought) for ", "$1 ");
        int tw = c.width(text), over = Math.max(0, tw - room);
        long slide = over == 0 ? 0 : 900 + over * 25L + 700;
        long t = now - noticeAt, hold = 2000 + slide;
        int dy;
        if (t < 35) dy = 2; else if (t < 70) dy = 1; else if (t < 70 + hold) dy = 0;
        else if (t < 105 + hold) dy = 1; else if (t < 140 + hold) dy = 2; else { notice = null; return; }
        String kind = str(notice, "kind", "info");
        if (!NOTICE_COL.containsKey(kind)) kind = "info";
        JsonObject strip = L.obj("notice_" + kind), nt = L.obj("notice_text");
        int sx = Layout.i(strip, "x", 227), sy = Layout.i(strip, "y", 176);
        c.clip((int) (ox + sx), (int) (oy + sy), (int) (ox + sx + 89), (int) (oy + 190));
        L.place(c, "notice_" + kind, ox, oy, 0, dy, 1f);
        c.endClip();
        int col = NOTICE_COL.get(kind);
        // Centred in the strip's dark inside (rows 2-10 of 13): text top on row 3 (it sat on row 2, against the rim).
        float ty = oy + sy + 7 + dy;
        if (over == 0) {
            float ncx = Math.min(ox + Layout.f(nt, "cx_text", 276), ox + sx + 86 - tw / 2f);
            ncx = Math.max(ncx, ox + sx + 13 + tw / 2f);
            c.clip((int) (ox + sx), (int) (oy + sy), (int) (ox + sx + 89), (int) (oy + 190));
            Layout.textCentred(c, text, ncx, ty, col, shadowOf(col));
            c.endClip();
        } else {
            float off = Math.max(0, Math.min(over, (t - 70 - 900) * 0.04f));
            c.clip((int) (ox + sx + 13), (int) (oy + sy), (int) (ox + sx + 86), (int) (oy + 190));
            c.text(text, Math.round(ox + sx + 14 - off), Math.round(ty - 4), 0xFF000000 | col, 0xFF000000 | shadowOf(col));
            c.endClip();
        }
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
        if ("poor".equals(qs) || "soldout".equals(qs) || "room".equals(qs) || "limit".equals(qs) || "capped".equals(qs)) { shakeAt = now; return; } // can't trade: the shake, no trade
        if (!"ok".equals(qs) || !quoteMatches()) return;
        JsonObject f = new JsonObject();
        f.addProperty("entryId", selected);
        f.addProperty("qty", amount());
        act(sell() ? "sell" : "buy", f);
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

    // ---- step 4: history sheet, Sell all confirm ----

    int sw, sh;
    String viewShown;        // the view the last frames were drawn for (history / sellall)
    long viewAt = -1;        // when it opened (screen clock)
    long sheetClosingAt = -1;
    int histScroll, listScroll;

    String view() {
        return str(model, "view", "grid");
    }

    JsonArray history() {
        if (model.has("history") && model.get("history").isJsonArray()) return model.getAsJsonArray("history");
        if (model.has("history") && model.get("history").isJsonObject()) return arr(model.getAsJsonObject("history"), "rows");
        return new JsonArray();
    }

    boolean sheetOpen() {
        return "history".equals(view());
    }

    boolean dialogOpen() {
        return "sellall".equals(view()) && model.has("preview") && model.get("preview").isJsonObject();
    }

    void trackView(long now) {
        String v = view();
        if (!v.equals(viewShown)) {
            if ("history".equals(viewShown)) sheetClosingAt = now; // roll it back up
            viewShown = v;
            viewAt = now;
            histScroll = 0;
            listScroll = 0;
        }
    }

    // Parchment roll over the grid: unrolls down from the top roll over about 0.2 s, rolls back up to close.
    void drawHistory(HudCanvas c, long now) {
        trackView(now);
        JsonObject hs = L.obj("history_sheet");
        int x = Layout.i(hs, "x", 37), y = Layout.i(hs, "y", 68), w = Layout.i(hs, "w", 178), h = Layout.i(hs, "h", 153);
        float open;
        if (sheetOpen()) open = Anim.clamp01((now - viewAt) / 200f);
        else if (sheetClosingAt >= 0 && now - sheetClosingAt < 200) open = 1 - (now - sheetClosingAt) / 200f;
        else return;
        open = 1 - (1 - open) * (1 - open);
        int shown = Math.max(6, Math.round(h * open));
        c.layer(400);
        c.clip((int) (ox + x), (int) (oy + y), (int) (ox + x + w), (int) (oy + y + shown));
        L.draw(c, "history_sheet", ox + x, oy + y, 1f);
        JsonObject hr = L.obj("history_rows");
        JsonObject col = hr.has("colors") ? hr.getAsJsonObject("colors") : new JsonObject();
        int ink = Layout.rgb(col, "ink", Anim.rgb(84, 52, 28)), faded = Layout.rgb(col, "faded", Anim.rgb(150, 118, 80));
        int bought = Layout.rgb(col, "bought", Anim.rgb(40, 116, 40)), sold = Layout.rgb(col, "sold", Anim.rgb(160, 44, 32));
        int x0 = Layout.i(hr, "x0", 42), y0 = Layout.i(hr, "y0", 90), pitch = Layout.i(hr, "pitch", 18), vis = Layout.i(hr, "visible", 6);
        String title = str(hr, "title", "Recent trades");
        float cx = x + w / 2f;
        Layout.textCentred(c, title, ox + cx, oy + y0 - 7, ink, -1);
        c.fill(ox + x0 + 9, oy + y0 - 1, w - 28, 1, 0xFF000000 | Anim.rgb(140, 108, 70));
        JsonArray rows = history();
        if (rows.isEmpty()) {
            Layout.textCentred(c, "No trades yet", ox + cx, oy + y0 + 40, faded, -1);
        }
        int hover = historyRowAt();
        for (int r = 0; r < Math.min(vis, rows.size() - histScroll); r++) {
            JsonObject e = rows.get(histScroll + r).getAsJsonObject();
            float ry = oy + y0 + r * pitch;
            if (histScroll + r == hover) L.draw(c, "history_row_hover", ox + x0, ry, 1f);
            else if (r > 0) c.fill(ox + x0 + 4, ry, 150, 1, 0xFF000000 | Anim.rgb(200, 174, 120));
            String id = str(e, "id", null);
            if (id != null) c.item(id, 1, ox + x0 + Layout.i(hr, "icon_dx", 5), ry + Layout.i(hr, "icon_dy", 1));
            String amt = str(e, "amountText", "");
            boolean b = !"sold".equals(str(e, "color", "bought"));
            float ty = ry + Layout.i(hr, "text_dy", 6) - 1;
            c.text(amt, ox + x0 + Layout.i(hr, "amount_dx", 25), ty, 0xFF000000 | (b ? bought : sold), 0);
            String pt = str(e, "priceText", "");
            int pr = x0 + Layout.i(hr, "price_right_dx", 127) - 3; // 3 px left so the coin clears times like "12m"
            c.text(pt, ox + pr - c.width(pt), ty, 0xFF000000 | ink, 0);
            L.draw(c, "marks_coin_small", ox + pr + 2, ty - 1.5f, 1f);
            String ago = str(e, "ago", "");
            int tr = x0 + Layout.i(hr, "time_right_dx", 156);
            c.text(ago, ox + tr - c.width(ago), ty, 0xFF000000 | faded, 0);
        }
        if (rows.size() > vis) { // thin ink scrollbar
            int bx = x + w - 13, track = vis * pitch, th = Math.max(8, track * vis / rows.size());
            int ty = y0 + Math.round((track - th) * (histScroll / (float) (rows.size() - vis)));
            c.fill(ox + bx, oy + ty, 2, th, 0xFF000000 | Anim.rgb(140, 108, 70));
        }
        c.endClip();
        c.endLayer();
    }

    int historyRowAt() {
        if (!sheetOpen() || now - viewAt < 200) return -1;
        JsonObject hr = L.obj("history_rows");
        int x0 = Layout.i(hr, "x0", 42), y0 = Layout.i(hr, "y0", 90), pitch = Layout.i(hr, "pitch", 18), vis = Layout.i(hr, "visible", 6);
        if (!over(x0, y0, 157, vis * pitch)) return -1;
        int r = (int) ((mouseY - oy - y0) / pitch) + histScroll;
        return r < history().size() ? r : -1;
    }

    // Parchment dialog: dim fades in over 5 steps; the dialog fades in and slides up 6 px with a 1 px overshoot.
    float[] dialogFrame(HudCanvas c, String tex, long now) {
        long t = now - viewAt;
        int step = (int) Math.min(5, t / 35);
        c.fill(0, 0, sw, sh, ((150 * step / 5) << 24) | Anim.rgb(10, 6, 3));
        float dy = t < 160 ? 6 - 7 * (t / 160f) : t < 200 ? -1 + (t - 160) / 40f : 0;
        float a = Anim.clamp01(t / 160f);
        int w = L.texW(tex), h = L.texH(tex);
        float x = Math.round((sw - w) / 2f), y = Math.round((sh - h) / 2f) + 2 + Math.round(dy);
        L.draw(c, tex, x, y, a);
        return new float[]{x, y, w, h, a};
    }

    static final int INK = Anim.rgb(70, 44, 24), INK_RULE = Anim.rgb(140, 108, 70), PBTN_LIGHT = Anim.rgb(255, 244, 220);

    void dialogTitle(HudCanvas c, float[] d, String title) {
        int tw = c.width(title);
        Layout.textCentred(c, title, d[0] + d[2] / 2f, d[1] + 13, INK, -1);
        c.fill(d[0] + d[2] / 2f - tw / 2f - 6, d[1] + 18, tw + 12, 1, 0xFF000000 | INK_RULE);
    }

    // A parchment button; kind cancel / confirm / danger. Returns whether the mouse is on it.
    boolean pbutton(HudCanvas c, String kind, String label, float x, float y, boolean enabled, String key) {
        boolean hov = enabled && mouseX >= x && mouseY >= y && mouseX < x + 62 && mouseY < y + 17;
        String st = !enabled ? "disabled" : key.equals(pressed) ? "pressed" : hov ? "hover" : "normal";
        L.draw(c, "pbtn_" + kind + "_" + st, x, y, 1f);
        int col = "cancel".equals(kind) ? INK : PBTN_LIGHT;
        if (!enabled) col = Anim.rgb(150, 132, 110);
        Layout.textCentred(c, label, x + 31, y + 8.5f + (key.equals(pressed) ? 1 : 0), col, "cancel".equals(kind) || !enabled ? -1 : Anim.rgb(90, 24, 16));
        return hov;
    }

    float[] dlg; // the open dialog's box, for clicks

    void drawSellAll(HudCanvas c, long now) {
        if (!dialogOpen()) { dlg = null; return; }
        JsonObject pv = model.getAsJsonObject("preview");
        c.layer(450);
        float[] d = dialogFrame(c, "dialog_sellall_list", now);
        dlg = d;
        dialogTitle(c, d, "Sell all?");
        JsonObject sl = L.obj("sellall_list");
        JsonObject col = sl.has("colors") ? sl.getAsJsonObject("colors") : new JsonObject();
        int lx0 = Layout.i(sl, "x0", 9), lx1 = (int) d[2] - Layout.i(sl, "x1_from_right", 16), ly0 = Layout.i(sl, "y0", 22);
        int rh = Layout.i(sl, "row_h", 18), vis = Layout.i(sl, "rows_visible", 4);
        JsonArray lines = arr(pv, "lines");
        float lx = d[0] + lx0, ly = d[1] + ly0;
        int lw = lx1 - lx0;
        // frame
        int frame = Layout.rgb(col, "frame", INK_RULE);
        c.fill(lx - 1, ly - 1, lw + 2, 1, 0xFF000000 | frame);
        c.fill(lx - 1, ly + vis * rh, lw + 2, 1, 0xFF000000 | frame);
        c.fill(lx - 1, ly, 1, vis * rh, 0xFF000000 | frame);
        c.fill(lx + lw, ly, 1, vis * rh, 0xFF000000 | frame);
        int gold = Layout.rgb(col, "gold_ink", Anim.rgb(150, 96, 14));
        if (lines.isEmpty()) {
            c.fill(lx, ly, lw, vis * rh, 0xFF000000 | Layout.rgb(col, "row_a", Anim.rgb(250, 236, 196)));
            Layout.textCentred(c, "Nothing to sell", lx + lw / 2f, ly + vis * rh / 2f, INK, -1);
        }
        for (int r = 0; r < vis; r++) {
            float ry = ly + r * rh;
            c.fill(lx, ry, lw, rh, 0xFF000000 | Layout.rgb(col, r % 2 == 0 ? "row_a" : "row_b", r % 2 == 0 ? Anim.rgb(250, 236, 196) : Anim.rgb(240, 222, 176)));
            if (r > 0) c.fill(lx, ry, lw, 1, 0xFF000000 | Layout.rgb(col, "row_line", Anim.rgb(200, 174, 120)));
            int i = listScroll + r;
            if (i >= lines.size()) continue;
            JsonObject e = lines.get(i).getAsJsonObject();
            c.item(str(e, "id", "minecraft:barrier"), 1, lx + 2, ry + 1);
            c.text("x" + Anim.commas((long) num(e, "n", 0)), lx + 22, ry + 5, 0xFF000000 | INK, 0);
            String pay = Anim.commas((long) num(e, "pay", 0));
            float coinX = lx + lw - 3 - 11;
            c.text(pay, coinX - 2 - c.width(pay), ry + 5, 0xFF000000 | gold, 0);
            L.draw(c, "marks_coin_small", coinX, ry + 3.5f, 1f);
        }
        if (lines.size() > vis) { // ink scrollbar, 4 px wide at the dialog's right - 13
            float bx = d[0] + d[2] - 13;
            int track = vis * rh, th = Math.max(8, track * vis / lines.size());
            float ty = ly + Math.round((track - th) * (listScroll / (float) (lines.size() - vis)));
            c.fill(bx, ly, 4, track, 0xFF000000 | Anim.rgb(214, 190, 140));
            c.fill(bx, ty, 4, th, 0xFF000000 | frame);
        }
        // total in gold ink with the coin; favourites line in faded ink
        String total = "Total " + Anim.commas((long) num(pv, "total", 0));
        float tw = c.width(total) + 2 + 11, tcx = d[0] + d[2] / 2f;
        float tx = Math.round(tcx - tw / 2f), tyy = ly + vis * rh + 4;
        c.text(total, tx, tyy, 0xFF000000 | gold, 0);
        L.draw(c, "marks_coin_small", tx + c.width(total) + 2, tyy - 1.5f, 1f);
        if (num(pv, "skippedFavs", 0) > 0) Layout.textCentred(c, "Favourites are kept", tcx, tyy + 15, Anim.rgb(150, 118, 80), -1);
        float by = d[1] + d[3] - 25;
        pbutton(c, "cancel", "Cancel", d[0] + 10, by, true, "dlg_cancel");
        pbutton(c, "danger", "Sell all", d[0] + d[2] - 10 - 62, by, !lines.isEmpty(), "dlg_ok");
        c.endLayer();
    }

    boolean dialogClick() {
        if (dlg == null) return false;
        float by = dlg[1] + dlg[3] - 25;
        if (mouseX >= dlg[0] + 10 && mouseX < dlg[0] + 72 && mouseY >= by && mouseY < by + 17) {
            pressed = "dlg_cancel";
            act("back", new JsonObject());
        } else if (mouseX >= dlg[0] + dlg[2] - 72 && mouseX < dlg[0] + dlg[2] - 10 && mouseY >= by && mouseY < by + 17) {
            JsonObject pv = model.getAsJsonObject("preview");
            if (!arr(pv, "lines").isEmpty()) {
                pressed = "dlg_ok";
                JsonObject f = new JsonObject();
                f.addProperty("token", str(pv, "token", ""));
                act("sellall", f);
            }
        }
        return true; // a dialog takes every click
    }

    // ---- step 5: Weekly stock, Builder, confirms ----

    long weeklyEnd = -1;      // countdown end on the screen clock
    boolean weeklyFresh;
    String weekShown;
    long glintAt = -100000;
    static boolean builderNoticeSeen; // the Builder's stock notice shows once per game session

    JsonObject weekly() {
        return model.has("weekly") && model.get("weekly").isJsonObject() ? model.getAsJsonObject("weekly") : null;
    }

    static String countdown(long ms) { // same wording as the server: "New stock in 2d 5h"
        long m = Math.max(0, (ms + 59999) / 60000), d = m / 1440, h = (m % 1440) / 60, mi = m % 60;
        return "New stock in " + (d > 0 ? d + "d " + h + "h" : h > 0 ? h + "h " + mi + "m" : Math.max(1, mi) + "m");
    }

    void drawWeeklyPlaque(HudCanvas c) {
        JsonObject wk = weekly();
        if (wk == null) return;
        if (weeklyFresh) { weeklyEnd = now + (long) num(wk, "msLeft", 0); weeklyFresh = false; }
        String text = weeklyEnd >= 0 ? countdown(weeklyEnd - now) : str(wk, "countdownText", "");
        JsonObject pq = L.obj("weekly_plaque");
        float x = ox + Layout.i(pq, "x", 37), y = oy + Layout.i(pq, "y", 51);
        int w = c.width(text) + 21, tw = L.texW("weekly_plaque"), th = L.texH("weekly_plaque");
        String t = L.tex("weekly_plaque");
        // the clock end stays whole; the board is cut to length (tiled past the texture's own width) with its 3 px right edge
        int body = w - 3;
        int first = Math.min(body, tw - 3);
        c.sprite(t, x, y, 0, 0, first, th, tw, th, 1f, 1f, 0xFFFFFF);
        for (int dx = first; dx < body; dx += tw - 23) c.sprite(t, x + dx, y, 20, 0, Math.min(tw - 23, body - dx), th, tw, th, 1f, 1f, 0xFFFFFF);
        c.sprite(t, x + body, y, tw - 3, 0, 3, th, tw, th, 1f, 1f, 0xFFFFFF);
        c.text(text, x + 15, y + 3, 0xFF000000 | Anim.rgb(255, 214, 110));
        int gf = (int) ((now - glintAt) / 35);
        if (gf >= 0 && gf < 13) { // restock: the glint runs over the plaque
            c.clip((int) x, (int) y, (int) (x + w), (int) (y + th));
            L.draw(c, String.format("weekly_glint_%02d", gf), x, y, 1f);
            c.endClip();
        }
    }

    void onModelWeekly() {
        JsonObject wk = weekly();
        if (wk == null) return;
        weeklyFresh = true;
        String w = str(wk, "week", "");
        if (weekShown != null && !weekShown.equals(w)) { glintAt = now; dirty = true; }
        weekShown = w;
    }

    JsonObject confirmModel() {
        return model.has("confirm") && model.get("confirm").isJsonObject() ? model.getAsJsonObject("confirm") : null;
    }

    boolean confirmOpen() {
        return confirmModel() != null || builderNoticeUp();
    }

    boolean builderNoticeUp() {
        return builderTab() && !builderNoticeSeen && builderOn();
    }

    boolean builderOn() {
        for (JsonElement e : sideTabs()) {
            JsonObject t = e.getAsJsonObject();
            if ("builder".equals(str(t, "id", ""))) return "ok".equals(str(t, "state", "ok"));
        }
        return false;
    }

    long confirmAt = -1;
    Object confirmShown;

    // Big-buy confirm, Builder buy confirm and the Builder's first-open notice: parchment dialogs like Sell all.
    void drawConfirm(HudCanvas c, long now) {
        JsonObject cf = confirmModel();
        Object key = cf != null ? cf : builderNoticeUp() ? "notice" : null;
        if (key == null) { confirmShown = null; cdlg = null; return; }
        if (confirmShown == null || !confirmShown.equals(key)) { confirmShown = key; confirmAt = now; }
        long saved = viewAt;
        viewAt = confirmAt; // dialogFrame animates from viewAt
        c.layer(450);
        int gold = Anim.rgb(150, 96, 14);
        if (cf == null) { // "Builder's stock" notice, one "I understand" button
            float[] d = dialogFrame(c, "dialog_builder_notice", now);
            cdlg = d;
            dialogTitle(c, d, "Builder's stock");
            buildOnlyLine(c, d[0] + d[2] / 2f, d[1] + 26, gold);
            String[] ln = {"You can place it and", "mine it by hand.", "It can't be crafted, used", "or broken by machines."};
            float y = d[1] + 38; // MC 9 px lines, a 3 px gap between the two sentences
            for (int i = 0; i < ln.length; i++) { Layout.textCentred(c, ln[i], d[0] + d[2] / 2f, y + 4, INK, -1); y += i == 1 ? 12 : 9; }
            float bx = d[0] + (d[2] - 84) / 2f, by = d[1] + d[3] - 25;
            boolean hov = mouseX >= bx && mouseY >= by && mouseX < bx + 84 && mouseY < by + 17;
            L.draw(c, "dlg_ok".equals(pressed) ? "pbtn_wide_confirm_pressed" : hov ? "pbtn_wide_confirm_hover" : "pbtn_wide_confirm_normal", bx, by, 1f);
            Layout.textCentred(c, "I understand", bx + 42, by + 8.5f + ("dlg_ok".equals(pressed) ? 1 : 0), PBTN_LIGHT, Anim.rgb(24, 70, 24));
        } else {
            boolean builder = "builder".equals(str(cf, "kind", "")) || cf.has("buildOnly") && cf.get("buildOnly").getAsBoolean();
            float[] d = dialogFrame(c, builder ? "dialog_buy_confirm" : "dialog_bigbuy_confirm", now);
            cdlg = d;
            dialogTitle(c, d, "Buy?");
            String id = str(cf, "id", null);
            String name = id != null && info != null ? info.name(id) : str(cf, "label", "");
            float cx = d[0] + d[2] / 2f;
            Layout.textCentred(c, "Buy " + Anim.commas((long) num(cf, "n", 0)) + " " + name, cx, d[1] + 28, INK, -1);
            String total = "for " + Anim.commas((long) num(cf, "total", 0));
            float tw = c.width(total) + 2 + 11, tx = Math.round(cx - tw / 2f);
            c.text(total, tx, d[1] + 34, 0xFF000000 | (builder ? gold : INK), 0);
            L.draw(c, "marks_coin_small", tx + c.width(total) + 2, d[1] + 32.5f, 1f);
            if (builder) buildOnlyLine(c, cx, d[1] + 47, gold);
            float by = d[1] + d[3] - 25;
            pbutton(c, "cancel", "Cancel", d[0] + 10, by, true, "dlg_cancel");
            pbutton(c, "confirm", "Buy", d[0] + d[2] - 10 - 62, by, true, "dlg_ok");
        }
        c.endLayer();
        viewAt = saved;
    }

    // "(brick badge) For building only" in gold ink, centred.
    void buildOnlyLine(HudCanvas c, float cx, float y, int col) {
        String t = "For building only";
        float w = 7 + 3 + c.width(t), x = Math.round(cx - w / 2f);
        L.halfOrSmall(c, "icon_brick_2x", "icon_brick_small", x, y + 1.5f, 7, 5);
        c.text(t, x + 10, y, 0xFF000000 | col, 0);
    }

    float[] cdlg;

    boolean confirmClick() {
        if (cdlg == null) return true;
        float by = cdlg[1] + cdlg[3] - 25;
        JsonObject cf = confirmModel();
        if (cf == null) { // the notice's one button
            float bx = cdlg[0] + (cdlg[2] - 84) / 2f;
            if (mouseX >= bx && mouseY >= by && mouseX < bx + 84 && mouseY < by + 17) { pressed = "dlg_ok"; builderNoticeSeen = true; }
            return true;
        }
        if (mouseX >= cdlg[0] + 10 && mouseX < cdlg[0] + 72 && mouseY >= by && mouseY < by + 17) {
            pressed = "dlg_cancel";
            act("back", new JsonObject());
        } else if (mouseX >= cdlg[0] + cdlg[2] - 72 && mouseX < cdlg[0] + cdlg[2] - 10 && mouseY >= by && mouseY < by + 17) {
            pressed = "dlg_ok";
            confirmYes(cf);
        }
        return true;
    }

    void confirmYes(JsonObject cf) {
        JsonObject f = new JsonObject();
        f.addProperty("entryId", str(cf, "id", selected == null ? "" : selected));
        f.addProperty("qty", (long) num(cf, "n", amount()));
        f.addProperty("token", str(cf, "token", ""));
        act("buy", f);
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
        int invSlot = -1; // Your inventory: the real slot
        boolean weekly;
        long left, stock;  // weekly: what's left of this week's stock
    }

    java.util.Set<String> favSet = new java.util.HashSet<>();
    boolean invMode;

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
        if (weeklyTab()) { // this week's stock only, with what's left
            JsonObject wk = weekly();
            for (JsonElement e : wk == null ? new JsonArray() : arr(wk, "slots")) {
                JsonObject o = e.getAsJsonObject();
                Cell cl = new Cell();
                cl.id = str(o, "id", null);
                if (cl.id == null || (info != null && !info.exists(cl.id))) continue;
                cl.price = num(o, "price", 0);
                cl.left = (long) num(o, "left", 0);
                cl.stock = (long) num(o, "stock", 0);
                cl.own = -1;
                cl.dim = cl.left < 1;
                cl.weekly = true;
                cells.add(cl);
            }
            if (wk == null) emptyText = "Loading...";
            else if (cells.isEmpty()) emptyText = "Nothing here yet";
            scroll = 0;
            return;
        }
        JsonObject cat = builderTab() ? catalogs.get("builder") : catalog();
        if (cat == null && !(sell() && openTab.equals("side:inv"))) {
            emptyText = "Loading...";
            return;
        }
        JsonObject own = model.has("own") && model.get("own").isJsonObject() ? model.getAsJsonObject("own") : new JsonObject();
        JsonObject states = model.has("states") && model.get("states").isJsonObject() ? model.getAsJsonObject("states") : new JsonObject();
        java.util.Set<String> favs = new java.util.HashSet<>();
        for (JsonElement e : arr(model, "favs")) favs.add(e.getAsString());
        favSet = favs;
        invMode = sell() && openTab.equals("side:inv");
        if (invMode) { // Your inventory: the real 36 slots (rows 1-3 main, row 4 hotbar), not sorted or searched
            JsonObject inv = model.has("inventory") && model.get("inventory").isJsonObject() ? model.getAsJsonObject("inventory") : new JsonObject();
            for (JsonElement e : arr(inv, "slots")) {
                JsonObject o = e.getAsJsonObject();
                Cell cl = new Cell();
                cl.id = str(o, "id", null);
                cl.own = (long) num(o, "count", 0);
                cl.state = str(o, "state", "empty");
                cl.note = str(o, "note", null);
                cl.dim = cl.id != null && !"ok".equals(cl.state);
                cl.invSlot = (int) num(o, "slot", -1);
                cells.add(cl);
            }
            if (cells.isEmpty()) emptyText = "Loading...";
            scroll = 0;
            return;
        }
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
                if (cl.id == null) continue; // empty inventory slot
                float x = ox + slotX(col), y = oy + slotY(row);
                boolean sel = cl.id.equals(selected) && (!invMode || cl.invSlot == selectedSlot);
                if (sel) L.draw(c, "slot_selected", x - 1, y - 1, 1f);
                // Counts up to 999 fit in a slot; above that the slot shows 1k+ (the only short number, it marks a slot that is full) and the tooltip has the full number.
                c.item(cl.id, cl.own > 999 ? 1 : (int) Math.max(1, cl.own), x + 1, y + 1);
                if (builderTab()) { // build-only badge (his pick, Dec 24: the approved brick badge, not the MC block)
                    c.layer(240);
                    L.halfOrSmall(c, "icon_brick_2x", "icon_brick_small", x + 1, y + 1 + 11, 7, 5);
                    c.endLayer();
                }
                if (cl.own > 999) {
                    c.layer(200);
                    c.text("1k+", x + 18 - c.width("1k+"), y + 10, 0xFFFFFFFF);
                    c.endLayer();
                }
                // overlays go above the item and its count (items render at z 150+, counts at 200 in the game)
                c.layer(250);
                if (cl.dim) L.draw(c, "slot_dim", x + 1, y + 1, 1f);
                if ("fav_locked".equals(cl.state) || "locked".equals(cl.state)) L.draw(c, "slot_mark_lock", x + 2, y + 2, 1f);
                else if ("capped".equals(cl.state) || "limit".equals(cl.state)) L.draw(c, "slot_mark_limit", x + 2, y + 2, 1f);
                else if (!invMode && favSet.contains(cl.id)) L.draw(c, "slot_fav_sparkle_" + sparkleFrame(now), x, y, 1f);
                if (i == hover && !cl.dim) L.draw(c, "slot_hover", x + 1, y + 1, 1f);
                c.endLayer();
                if (cl.weekly && cl.left < 1) { // sold out: greyed with a red 0 on top
                    c.layer(260);
                    c.text("0", x + 18 - c.width("0"), y + 10, 0xFFFF5040);
                    c.endLayer();
                }
            }
        }
        if (invMode) { // gold hairline between the main inventory and the hotbar, a darker line above it
            JsonObject yi = L.obj("your_inventory");
            int dy = Layout.i(yi, "divider_y", 127);
            c.fill(ox + slotX(0), oy + dy - 1, 9 * 18, 1, 0xFF000000 | Anim.rgb(74, 42, 10));
            c.fill(ox + slotX(0), oy + dy, 9 * 18, 1, 0xFF000000 | Anim.rgb(190, 132, 34));
        }
        if (emptyText != null) drawEmptyPlate(c);
    }

    int selectedSlot = -1;
    static final int[] SPARKLE_MS = {400, 200, 200, 400, 200, 200};

    // The favourite sparkle loops on favourited slots (6 frames, 1.6 s).
    static int sparkleFrame(long now) {
        long t = Math.floorMod(now, 1600L);
        for (int i = 0; i < 6; i++) { if (t < SPARKLE_MS[i]) return i; t -= SPARKLE_MS[i]; }
        return 0;
    }

    void drawEmptyPlate(HudCanvas c) {
        JsonObject p = L.obj("empty_plate");
        int cx = Layout.i(p, "x", 67) + Layout.i(p, "w", 113) / 2;
        // Fit inside the grid (Dec 27: the Favourites hint ran over the frame): wrap to 2 lines at most.
        java.util.List<String> lines = wrap(c, emptyText, 136, 2);
        int tw = 0; for (String s : lines) tw = Math.max(tw, c.width(s));
        int w = Math.max(110, tw + 20), h = Layout.i(p, "h", 53);
        int x = cx - w / 2, y = Layout.i(p, "y", 115);
        if (!emptySearch) h = 18 + 10 * lines.size();
        else if (lines.size() > 1) { y -= 10; h += 10; }   // two lines: grow upward, the Clear button stays put
        L.nine(c, "empty_plate", ox + x, oy + y, w, h, 8);   // 8 keeps the inner rim in the corners (5 repeated it mid-plate)
        float ty = emptySearch ? 13 : h / 2f - 5 * (lines.size() - 1);
        for (int i = 0; i < lines.size(); i++)
            Layout.textCentred(c, lines.get(i), ox + cx, oy + y + ty + 10 * i, Anim.rgb(236, 214, 172), Anim.rgb(70, 44, 22));
        if (emptySearch) {
            boolean hov = over("clear_btn_normal");
            String st = "clear".equals(pressed) ? "clear_btn_pressed" : hov ? "clear_btn_hover" : "clear_btn_normal";
            L.place(c, st, ox, oy);
            JsonObject b = L.obj("clear_btn_normal");
            Layout.textCentred(c, "Clear search", ox + Layout.i(b, "x", 81) + Layout.i(b, "w", 83) / 2f,
                    oy + Layout.i(b, "y", 139) + 8 + ("clear".equals(pressed) ? 1 : 0), Anim.rgb(236, 214, 172), Anim.rgb(70, 44, 22));
        }
    }

    // Fit text in maxW pixels: drop trailing decimals of the last number first, then cut with "...". Whole numbers
    // with commas (36,000 or 150,000) are never cut where they fit.
    static String fit(HudCanvas c, String s, int maxW) {
        if (s == null || c.width(s) <= maxW) return s;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d)\\.(\\d+)").matcher(s);
        int at = -1; while (m.find()) at = m.start(2);
        if (at >= 0) {
            int end = at; while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
            for (int keep = end - at - 1; keep >= 0; keep--) {
                String t = s.substring(0, keep == 0 ? at - 1 : at + keep) + s.substring(end);
                if (c.width(t) <= maxW) return t;
                if (keep == 0) s = t;
            }
        }
        if (c.width(s) <= maxW) return s;
        while (s.length() > 1 && c.width(s + "...") > maxW) s = s.substring(0, s.length() - 1);
        return s.trim() + "...";
    }

    // Word wrap to maxW pixels, at most maxLines (the last line is cut with "..." if it still doesn't fit).
    static java.util.List<String> wrap(HudCanvas c, String s, int maxW, int maxLines) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String t = line.length() == 0 ? word : line + " " + word;
            if (c.width(t) <= maxW || line.length() == 0) { line.setLength(0); line.append(t); continue; }
            out.add(line.toString()); line.setLength(0); line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        while (out.size() > maxLines) { String last = out.remove(out.size() - 1); out.set(out.size() - 1, out.get(out.size() - 1) + " " + last); }
        String last = out.get(out.size() - 1);
        if (c.width(last) > maxW) { while (last.length() > 1 && c.width(last + "...") > maxW) last = last.substring(0, last.length() - 1); out.set(out.size() - 1, last.trim() + "..."); }
        return out;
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
        if (sheetOpen() || dialogOpen() || confirmOpen()) {
            if (dialogOpen() || confirmOpen()) return; // nothing under a dialog has a tooltip
            int r = historyRowAt();
            if (r >= 0) {
                JsonObject h = history().get(r).getAsJsonObject();
                lines = new java.util.ArrayList<>();
                lines.add(str(h, "id", null) != null && info != null ? info.name(str(h, "id", "")) : str(h, "label", "")); colors.add(TT_NAME);
                lines.add("Click to pick it again"); colors.add(TT_TEXT);
            }
        } else if (hover >= 0 && invMode) {
            Cell cl = cells.get(hover);
            if (cl.id == null) return;
            lines = new java.util.ArrayList<>();
            lines.add(name(cl.id)); colors.add(TT_NAME);
            if ("fav_locked".equals(cl.state)) { lines.add("Favourite"); colors.add(Anim.rgb(150, 118, 80)); }
            else if ("ok".equals(cl.state)) { lines.add("Stack of " + Anim.commas(cl.own)); colors.add(TT_TEXT); }
            if (cl.note != null && !cl.note.isEmpty()) { lines.add(cl.note); colors.add(TT_RED); }
        } else if (hover >= 0) {
            Cell cl = cells.get(hover);
            lines = new java.util.ArrayList<>();
            lines.add(name(cl.id)); colors.add(TT_NAME);
            if (cl.price > 0) { lines.add(priceText(cl.price)); colors.add(TT_TEXT); }
            if (sell()) { lines.add("You have: " + Anim.commas(Math.max(0, cl.own))); colors.add(TT_TEXT); }
            else if (cl.weekly) {
                lines.add(cl.left < 1 ? "Sold out until the new stock" : "Server stock: " + Anim.commas(cl.left)); colors.add(cl.left < 1 ? TT_RED : TT_TEXT);
                JsonObject wk = weekly();
                if (wk != null && wk.has("tip")) { lines.add(str(wk, "tip", "")); colors.add(Anim.rgb(190, 170, 130)); }
            } else if (builderTab()) { lines.add("Stock: no limit"); colors.add(TT_TEXT); lines.add("For building only"); colors.add(Anim.rgb(255, 214, 110)); }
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
            if (over("side_tab_" + i + "_closed")) {
                JsonObject t = side.get(i).getAsJsonObject();
                String note = str(t, "note", "");
                return str(t, "label", "") + ("locked".equals(str(t, "state", "ok")) && !note.isEmpty() ? ": " + note : "");
            }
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
        c.layer(900);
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
        int base = ctrl ? 64 : shift ? 16 : 1, lot = lot();
        return (base + lot - 1) / lot * lot;   // whole lots: 1 -> one lot, 16 and 64 rounded up to lots
    }

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (confirmOpen()) return confirmClick();
        if (dialogOpen()) return dialogClick();
        if (sellLocked() && over("switch_slide_00") && mouseX - ox >= Layout.i(L.obj("switch_sell_locked"), "x", 273)) {
            lockNudgeAt = now; // Sell is locked on Weekly stock and Builder
            return true;
        }
        if (sheetOpen()) {
            int r = historyRowAt();
            if (over("history_btn_normal") || r < 0) { // history button again, or a click outside: roll it up
                if (!over(L.x("history_sheet"), L.y("history_sheet"), 178, 153) || over("history_btn_normal")) act("back", new JsonObject());
                return true;
            }
            String id = str(history().get(r).getAsJsonObject(), "id", null);
            act("back", new JsonObject());
            if (id != null) {
                selected = id;
                pendingSel = id;
                pendingSelAt = now;
                JsonObject f = new JsonObject();
                f.addProperty("entryId", id);
                act("select", f);
            }
            return true;
        }
        if (over("history_btn_normal")) {
            pressed = "history_btn";
            act("history", new JsonObject());
            return true;
        }
        if (sell() && over("sellall_btn_normal")) {
            if ("ok".equals(buttonState("sellall"))) {
                pressed = "sellall_btn";
                act("sellall_preview", new JsonObject());
            }
            return true;
        }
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
                act("fav", f);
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
                act("undo", new JsonObject());
            }
            return true;
        }
        if (over("switch_slide_00")) {
            JsonObject f = new JsonObject();
            flipSwitch();
            f.addProperty("entryId", wantSell ? "sell" : "buy");
            act("mode", f);
            return true;
        }
        JsonArray tabs = weeklyTab() ? new JsonArray() : topTabs();
        for (int i = 0; i < Math.min(6, tabs.size()); i++) {
            if (over("tab_" + i + "_closed")) {
                setTab("top:" + str(tabs.get(i).getAsJsonObject(), "id", ""));
                return true;
            }
        }
        JsonArray side = sideTabs();
        for (int i = 0; i < Math.min(4, side.size()); i++) {
            if (over("side_tab_" + i + "_closed")) {
                if (!"locked".equals(str(side.get(i).getAsJsonObject(), "state", "ok"))) setTab("side:" + str(side.get(i).getAsJsonObject(), "id", ""));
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
            if (cl.id == null) return true; // empty inventory slot
            if (invMode && "not_taken".equals(cl.state)) return true;
            selectedSlot = invMode ? cl.invSlot : -1;
            if (button == 1) { // right-click: favourite shortcut
                JsonObject f = new JsonObject();
                f.addProperty("entryId", cl.id);
                act("fav", f);
                return true;
            }
            boolean changed = !cl.id.equals(selected);
            selected = cl.id;
            if (changed) { pendingSel = cl.id; pendingSelAt = now; }
            if (shift) { // a full stack, kept inside what the server allows once it answers
                int stack = info == null ? 64 : info.maxStack(cl.id);
                amounts.put(cl.id, Math.max(1, invMode ? (int) cl.own : sell() && cl.own > 0 ? (int) Math.min(stack, cl.own) : stack));
            }
            if (changed || shift) {
                JsonObject f = new JsonObject();
                f.addProperty("entryId", cl.id);
                act("select", f);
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
        if (dialogOpen()) {
            int n = arr(model.getAsJsonObject("preview"), "lines").size();
            listScroll = Math.max(0, Math.min(Math.max(0, n - 4), listScroll - (int) Math.signum(amount)));
            return true;
        }
        if (sheetOpen()) {
            histScroll = Math.max(0, Math.min(Math.max(0, history().size() - 6), histScroll - (int) Math.signum(amount)));
            return true;
        }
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
            gridSwitchAt = now;
        }
    }

    // For the preview tool: click a tab at a given time.
    public void previewTab(String t, long at) {
        now = at;
        setTab(t);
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

    // For the preview tool: whether the Builder notice was already seen this session.
    public static void previewNoticeSeen(boolean seen) {
        builderNoticeSeen = seen;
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
        if (confirmOpen() && (key == 256 || key == 257 || key == 335)) {
            JsonObject cf = confirmModel();
            if (cf == null) builderNoticeSeen = key != 256 || builderNoticeSeen; // Esc leaves the notice up
            else if (key == 256) act("back", new JsonObject());
            else confirmYes(cf);
            return true;
        }
        if ((dialogOpen() || sheetOpen()) && key == 256) { // Esc closes the dialog or the history, not the screen
            act("back", new JsonObject());
            return true;
        }
        if (dialogOpen() && (key == 257 || key == 335)) { // Enter confirms Sell all
            mouseX = -1000;
            JsonObject pv = model.getAsJsonObject("preview");
            if (!arr(pv, "lines").isEmpty()) {
                JsonObject f = new JsonObject();
                f.addProperty("token", str(pv, "token", ""));
                act("sellall", f);
            }
            return true;
        }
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

    static double dnum(JsonObject o, String k, double def) {
        try {
            return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : def;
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
