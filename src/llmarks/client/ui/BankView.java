package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.Anim;
import llmarks.client.hud.HudCanvas;

// The Bank of Live and Let (Bank handoff v3, server model v2). Draws what the server sends and turns clicks into
// actions; it never works out a balance, a fee or who can be paid. Plain Java: BankScreen wraps it in the game,
// the preview tool draws it off-screen. Part 1: frame, balance, Overview, tabs and their switch, message strip, tooltips.
public final class BankView {
    public static final int W = 360, H = 292;
    static final String[] TABS = {"notes", "pay", "history", "top"};

    public interface Host {
        void act(String action, JsonObject fields);
    }

    final Layout L;
    final Host host;
    JsonObject model;          // null until the first model: "Loading..."
    float ox, oy;
    int mouseX = -1000, mouseY = -1000, sw, sh;
    long now;
    public boolean shift, ctrl;
    String pressed;

    public BankView(Layout layout, Host host) {
        this.L = layout;
        this.host = host;
    }

    public void setModel(JsonObject m) {
        String oldTab = openTab();
        model = m;
        String t = openTab();
        if (!java.util.Objects.equals(oldTab, t)) startSwitch(oldTab, t);
    }

    // The tab the model has open, or null on the Overview.
    String openTab() {
        if (model == null) return null;
        if (!"tab".equals(str(model, "view", "overview"))) return null;
        String t = str(model, "tab", null);
        return t == null || indexOf(t) < 0 ? null : t;
    }

    static int indexOf(String id) {
        for (int i = 0; i < TABS.length; i++) if (TABS[i].equals(id)) return i;
        return -1;
    }

    // ---- notice (message strip) ----

    JsonObject notice;
    long noticeAt = -1;
    boolean noticeFresh;
    JsonObject lastNoticeRef;
    long shimmerAt = -100000;

    public void setNotice(JsonObject n, String sound) {
        if (n != null && n != lastNoticeRef) {
            lastNoticeRef = n;
            notice = n;
            noticeFresh = true;
            if ("ok".equals(str(n, "kind", ""))) shimmerFresh = true; // a withdraw, deposit or payment went through
        }
    }

    boolean shimmerFresh;

    // ---- render ----

    public void render(HudCanvas c, int screenW, int screenH, int mx, int my, long now) {
        this.now = now;
        sw = screenW;
        sh = screenH;
        ox = Math.round((screenW - W) / 2f);
        oy = Math.round((screenH - H) / 2f);
        mouseX = mx;
        mouseY = my;
        if (noticeFresh) { noticeAt = now; noticeFresh = false; }
        if (shimmerFresh) { shimmerAt = now; shimmerFresh = false; }
        L.place(c, "background", ox, oy);
        drawOverviewButton(c);
        drawTabs(c, now);
        drawBalance(c, now);
        if (model == null) {
            text(c, "Loading...", ox + 179.5f - c.width("Loading...") / 2f, oy + 192, Anim.rgb(150, 160, 180), Anim.rgb(20, 23, 30));
        } else if (openTab() == null) {
            drawOverview(c, now);
        } else {
            drawTabContent(c, now);
        }
        drawStrip(c, now);
        drawTooltip(c);
    }

    // Parts 2 to 5 fill these in.
    void drawTabContent(HudCanvas c, long now) {}

    // ---- balance: white number, gold " M", centred in the plate; counts to new values over 0.3 s ----

    long balShown = Long.MIN_VALUE, balFrom, balTo, balAt;

    long shownBalance(long now) {
        long b = model == null ? 0 : (long) num(model, "balance", 0);
        if (balShown == Long.MIN_VALUE) { balShown = balFrom = balTo = b; balAt = now; }
        if (b != balTo) { balFrom = balShown; balTo = b; balAt = now; }
        float p = Anim.clamp01((now - balAt) / 300f);
        p = 1 - (1 - p) * (1 - p);
        balShown = balFrom + Math.round((balTo - balFrom) * p);
        return balShown;
    }

    // Full number with commas up to 9,999,999; from 10,000,000 millions with one decimal, rounded down: 12.4m.
    static String bigNumber(long n) {
        if (Math.abs(n) < 10_000_000L) return Anim.commas(n);
        long tenths = n / 100_000L;
        return Anim.commas(tenths / 10) + "." + Math.abs(tenths % 10) + "m";
    }

    // For amount fields: if it doesn't fit, thousands with one decimal (125.4k), rounded down.
    static String fieldNumber(HudCanvas c, long n, int fieldW) {
        String s = Anim.commas(n);
        if (c.width(s + " M") <= fieldW - 8) return s;
        long tenths = n / 100L;
        return Anim.commas(tenths / 10) + "." + (tenths % 10) + "k";
    }

    void drawBalance(HudCanvas c, long now) {
        JsonObject bt = L.obj("balance_text");
        JsonArray f = bt.getAsJsonArray("field");
        String num = model == null ? "" : bigNumber(shownBalance(now));
        if (num.isEmpty()) return;
        int x0 = f.get(0).getAsInt(), x1 = f.get(2).getAsInt();
        int w = c.width(num + " M");
        float x = ox + Math.round((x0 + x1 + 1 - w) / 2f), y = oy + Layout.i(bt, "text_y", 114);
        text(c, num, x, y, Layout.rgb(bt, "colour", 0xFFFFFF), Layout.rgb(bt, "shadow", 0x3E3E3E));
        text(c, " M", x + c.width(num), y, Layout.rgb(bt, "M", Anim.rgb(244, 200, 88)), Anim.rgb(70, 52, 24));
        // the coin is baked into the plate; after a money move the Trade screen's shimmer plays over it
        int sf = (int) ((now - shimmerAt) / 40);
        if (sf >= 0 && sf < 16 && L.has("marks_coin_shimmer")) {
            JsonObject co = L.obj("balance_coin");
            c.sprite(L.tex("marks_coin_shimmer"), ox + Layout.i(co, "x", 100), oy + Layout.i(co, "y", 109), 0, sf * 17, 17, 17, 17, 272, 1f, 1f, 0xFFFFFF);
        }
    }

    // ---- Overview button and tabs ----

    void drawOverviewButton(HudCanvas c) {
        boolean active = model != null && openTab() == null;
        String st = active ? "active" : "ov".equals(pressed) ? "pressed" : over("btn_overview_normal") ? "hover" : "normal";
        L.place(c, "btn_overview_" + st, ox, oy);
    }

    // The switch: the old tab sinks (sink1, sink2) while the new one rises (rise1, rise2), then open_pop, then open.
    String switchFrom, switchTo;
    long switchAt = -100000;

    void startSwitch(String from, String to) {
        switchFrom = from;
        switchTo = to;
        switchAt = now;
    }

    static final int[] TOP_OFF = {0, -1, -2, -2, -1, -3, -4}; // closed, rise1, rise2, sink1, sink2, open, open_pop

    // The frame each tab shows now: closed / hover / pressed / rise1 / rise2 / open_pop / open / sink1 / sink2.
    String tabFrame(int i) {
        String id = TABS[i], open = openTab();
        long t = now - switchAt;
        if (id.equals(switchTo) && t < 160) return t < 50 ? "rise1" : t < 100 ? "rise2" : "open_pop";
        if (id.equals(switchFrom) && t < 100) return t < 50 ? "sink1" : "sink2";
        if (id.equals(open)) return "open";
        if (("tab" + i).equals(pressed)) return "pressed";
        if (overTab(i)) return "hover";
        return "closed";
    }

    static int topOffset(String frame) {
        switch (frame) {
            case "rise1": case "sink2": return -1;
            case "rise2": case "sink1": return -2;
            case "open": return -3;
            case "open_pop": return -4;
            case "hover": return -1;
            case "pressed": return 1;
            default: return 0;
        }
    }

    boolean overTab(int i) {
        JsonObject o = L.obj("tab_" + i + "_closed");
        return over(Layout.i(o, "x", 0), Layout.i(o, "y", 0), Layout.i(o, "w", 0), Math.min(Layout.i(o, "h", 0), 24));
    }

    boolean tabLocked(int i) {
        if (model == null) return false;
        for (JsonElement e : arr(model, "tabs")) {
            JsonObject t = e.getAsJsonObject();
            if (TABS[i].equals(str(t, "id", ""))) return "locked".equals(str(t, "state", "ok"));
        }
        return false;
    }

    void drawTabs(HudCanvas c, long now) {
        // closed and moving tabs first, the open (or rising) tab last so it sits over its neighbours
        int top = -1;
        for (int i = 0; i < 4; i++) {
            String fr = tabFrame(i);
            if (fr.equals("open") || fr.equals("open_pop") || fr.startsWith("rise")) { top = i; continue; }
            drawTab(c, i, fr);
        }
        if (top >= 0) drawTab(c, top, tabFrame(top));
    }

    void drawTab(HudCanvas c, int i, String fr) {
        L.place(c, "tab_" + i + "_" + fr, ox, oy);
        JsonObject il = L.obj("tab_icon_and_label");
        JsonArray tx = il.getAsJsonArray("tab_x"), tw = il.getAsJsonArray("tab_w");
        JsonObject closed = il.getAsJsonObject("closed").getAsJsonObject(String.valueOf(i));
        int dy = topOffset(fr);
        boolean isOpen = fr.equals("open") || fr.equals("open_pop");
        boolean lit = isOpen || fr.startsWith("rise");
        String name = TABS[i];
        String icon = "icon_" + name + (tabLocked(i) && L.has("icon_" + name + "_disabled") ? "_disabled" : lit ? "" : "_dim");
        String label = il.getAsJsonArray("labels").get(i).getAsString();
        int iw = L.texW(icon), ih = L.texH(icon);
        float drawW = name.equals("history") ? Math.round(iw * 0.875f) : iw;
        float group = drawW + Layout.i(il, "gap", 3) + c.width(label);
        float gx = ox + Math.round(tx.get(i).getAsInt() + (tw.get(i).getAsInt() - group) / 2f);
        float iy = oy + Layout.i(closed, "icon_y", 145) + dy;
        if (name.equals("history")) { // his call: the art kept, drawn at 0.875 about its centre (the only scaled texture)
            float cx = gx + drawW / 2f, cy = iy + ih / 2f;
            c.sprite(L.tex(icon), cx - iw * 0.875f / 2f, cy - ih * 0.875f / 2f, 0, 0, iw, ih, iw, ih, 0.875f, 1f, 0xFFFFFF);
        } else {
            L.draw(c, icon, gx, iy, 1f);
        }
        JsonObject col = il.getAsJsonObject("label_colour");
        int rgb = lit ? Layout.rgb(col, "open", 0xFFECA0) : fr.equals("hover") ? Layout.rgb(col, "hover", 0xD6DCE8) : Layout.rgb(col, "closed", 0x96A0B4);
        int sh = lit ? Layout.rgb(col, "open_shadow", 0x463418) : Layout.rgb(col, "closed_shadow", 0x1A1E28);
        text(c, label, gx + drawW + Layout.i(il, "gap", 3), oy + Layout.i(closed, "text_y", 147) + dy, rgb, sh);
    }

    // ---- Overview (no tab open) ----

    final float[] barShown = new float[4];
    final boolean[] barInit = new boolean[4];
    long barLast = -1;

    void drawOverview(HudCanvas c, long now) {
        L.place(c, "overview_panel", ox, oy);
        JsonObject ov = L.obj("overview"), data = obj(model, "overview");
        JsonObject today = obj(data, "today"), streak = obj(data, "streak");
        int lab = Anim.rgb(150, 160, 180), labSh = Anim.rgb(20, 23, 30), gold = Anim.rgb(244, 200, 88), goldSh = Anim.rgb(70, 52, 24);
        int green = Anim.rgb(130, 226, 130), red = Anim.rgb(240, 110, 104), numSh = Anim.rgb(30, 34, 30);
        long earned = (long) num(today, "earned", 0), spent = (long) num(today, "spent", 0);
        Object[][] line1 = {{"Today:", lab, labSh}, {"+" + Anim.commas(earned), green, numSh}, {"M", gold, goldSh}, {"earned", lab, labSh}, {null},
                {"-" + Anim.commas(spent), red, numSh}, {"M", gold, goldSh}, {"spent", lab, labSh}};
        Object[][] line2 = {{"Login streak:", lab, labSh}, {"day " + Anim.commas((long) num(streak, "day", 0)), 0xFFFFFF, Anim.rgb(62, 62, 62)}, {null},
                {"+" + Anim.commas((long) num(streak, "today", 0)), green, numSh}, {"M", gold, goldSh}, {"today", lab, labSh}};
        segments(c, line1, Layout.f(ov.getAsJsonObject("line1"), "centre_x", 179.5f), Layout.i(ov.getAsJsonObject("line1"), "y", 170));
        segments(c, line2, Layout.f(ov.getAsJsonObject("line2"), "centre_x", 179.5f), Layout.i(ov.getAsJsonObject("line2"), "y", 180));
        JsonObject rows = ov.getAsJsonObject("rows"), bars = ov.getAsJsonObject("bars");
        JsonArray ys = rows.getAsJsonArray("y"), labels = rows.getAsJsonArray("labels");
        JsonArray bd = arr(data, "bars");
        float dt = barLast < 0 ? 1000 : now - barLast;
        barLast = now;
        for (int r = 0; r < 4; r++) {
            int y = ys.get(r).getAsInt();
            JsonObject b = r < bd.size() ? bd.get(r).getAsJsonObject() : new JsonObject();
            String label = str(b, "label", labels.get(r).getAsString());
            text(c, label, ox + Layout.i(rows, "label_x", 76), oy + y, lab, labSh);
            long used = (long) num(b, "used", 0), limit = (long) num(b, "limit", 0);
            String unit = str(b, "unit", r < 2 ? "min" : "M");
            String val = Anim.commas(used) + "/" + Anim.commas(limit), us = " " + unit;
            int right = Layout.i(rows, "value_right_edge", 282);
            float vx = ox + right - c.width(val + us);
            text(c, val, vx, oy + y, 0xFFFFFF, Anim.rgb(62, 62, 62));
            text(c, us, vx + c.width(val), oy + y, "M".equals(unit) ? gold : lab, "M".equals(unit) ? goldSh : labSh);
            // fill: the left part of the bar texture, eased toward the new value (never scaled)
            float target = limit > 0 ? Math.min(1f, used / (float) limit) : 0;
            if (!barInit[r]) { barShown[r] = target; barInit[r] = true; }
            barShown[r] += (target - barShown[r]) * Math.min(1f, dt / 120f);
            int fullW = Layout.i(bars, "fill_full_w", 55), fw = Math.round(fullW * barShown[r]);
            if (fw > 0) {
                String st = str(b, "state", target >= 1 ? "red" : target >= 0.8f ? "amber" : "green");
                String tex = "overview_bar_" + st;
                c.sprite(L.tex(tex), ox + Layout.i(bars, "fill_x", 154), oy + y + Layout.i(bars, "fill_y_in_row", 2), 0, 0, fw, 3, L.texW(tex), L.texH(tex), 1f, 1f, 0xFFFFFF);
            }
        }
    }

    // A centred line of text segments with 4 px gaps; null = the gold dot (2x2, 3 px wide, at text y+3).
    void segments(HudCanvas c, Object[][] segs, float cx, int y) {
        int w = 0;
        for (int i = 0; i < segs.length; i++) w += (segs[i][0] == null ? 3 : c.width((String) segs[i][0])) + (i > 0 ? 4 : 0);
        float x = ox + Math.round(cx - w / 2f);
        for (int i = 0; i < segs.length; i++) {
            if (i > 0) x += 4;
            if (segs[i][0] == null) { L.draw(c, "gold_dot", x, oy + y + 3, 1f); x += 3; continue; }
            String s = (String) segs[i][0];
            text(c, s, x, oy + y, (Integer) segs[i][1], (Integer) segs[i][2]);
            x += c.width(s);
        }
    }

    // ---- message strip: fades in (0.33, 0.66), holds about 1.6 s, fades out (0.66, 0.33); no slide, no scale ----

    static final java.util.Map<String, Integer> STRIP_COL = java.util.Map.of(
            "info", Anim.rgb(214, 220, 232), "warn", Anim.rgb(255, 236, 160), "ok", Anim.rgb(160, 236, 160), "err", Anim.rgb(255, 140, 126));

    void drawStrip(HudCanvas c, long now) {
        if (notice == null || noticeAt < 0) return;
        long t = now - noticeAt;
        float a;
        if (t < 50) a = 0.33f; else if (t < 100) a = 0.66f; else if (t < 1700) a = 1f;
        else if (t < 1760) a = 0.66f; else if (t < 1820) a = 0.33f; else { notice = null; return; }
        String kind = str(notice, "kind", "info");
        if (!STRIP_COL.containsKey(kind)) kind = "info";
        String text = str(notice, "text", "");
        int w = 15 + c.width(text) + 6;
        float x = ox + Math.round(179.5f - w / 2f), y = oy + 278;
        String l = "notice_" + kind + "_left", m = "notice_" + kind + "_mid", r = "notice_" + kind + "_right";
        int th = L.texH(l), mw = L.texW(m);
        c.sprite(L.tex(l), x, y, 0, 0, 4, th, L.texW(l), th, 1f, a, 0xFFFFFF);
        for (float mx = x + 4; mx < x + w - 2 - 2; mx += mw) {
            int pw = (int) Math.min(mw, x + w - 4 - mx);
            if (pw > 0) c.sprite(L.tex(m), mx, y, 0, 0, pw, L.texH(m), mw, L.texH(m), 1f, a, 0xFFFFFF);
        }
        c.sprite(L.tex(r), x + w - 4, y, 0, 0, L.texW(r), L.texH(r), L.texW(r), L.texH(r), 1f, a, 0xFFFFFF);
        L.draw(c, "notice_badge_" + kind, x + 3, oy + 280, a);
        int col = STRIP_COL.get(kind);
        c.text(text, x + 15, oy + 281, Anim.argb(a, col), Anim.argb(a, Anim.rgb(14, 16, 22)));
    }

    // ---- tooltips (vault skin) ----

    static final int TT_MAIN = 0xFFFFFF, TT_SECOND = Anim.rgb(160, 170, 190), TT_WARN = Anim.rgb(255, 140, 126);

    void drawTooltip(HudCanvas c) {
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
        L.nine(c, "tooltip_9slice", x, y, w, h, 3);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 4, y + 4 + i * 10, 0xFF000000 | cols.get(i), 0xFF000000 | Anim.rgb(14, 16, 22));
        c.endLayer();
    }

    void tooltipFor(java.util.List<String> lines, java.util.List<Integer> cols) {
        if (over("btn_overview_normal")) { lines.add(model == null ? "Overview" : str(obj(model, "overviewButton"), "tooltip", "Overview")); cols.add(TT_MAIN); return; }
        for (int i = 0; i < 4; i++) {
            if (overTab(i) && tabLocked(i)) {
                lines.add(L.obj("tab_icon_and_label").getAsJsonArray("labels").get(i).getAsString()); cols.add(TT_MAIN);
                for (JsonElement e : arr(model, "tabs")) {
                    JsonObject t = e.getAsJsonObject();
                    if (TABS[i].equals(str(t, "id", "")) && !str(t, "note", "").isEmpty()) { lines.add(str(t, "note", "")); cols.add(TT_WARN); }
                }
                return;
            }
        }
        JsonObject bt = L.obj("balance_text");
        JsonArray f = bt.getAsJsonArray("field");
        if (model != null && over(f.get(0).getAsInt(), f.get(1).getAsInt(), f.get(2).getAsInt() - f.get(0).getAsInt(), f.get(3).getAsInt() - f.get(1).getAsInt())) {
            long b = (long) num(model, "balance", 0);
            if (b >= 10_000_000L) { lines.add(Anim.commas(b) + " M"); cols.add(TT_MAIN); } // the exact number behind 12.4m
        }
    }

    // ---- input ----

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (over("btn_overview_normal")) {
            if (openTab() != null) { pressed = "ov"; host.act("overview", new JsonObject()); }
            return true;
        }
        for (int i = 0; i < 4; i++) {
            if (overTab(i)) {
                if (!tabLocked(i) && !TABS[i].equals(openTab())) {
                    pressed = "tab" + i;
                    JsonObject f = new JsonObject();
                    f.addProperty("entryId", TABS[i]);
                    host.act("tab", f);
                }
                return true;
            }
        }
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        pressed = null;
        return false;
    }

    public boolean mouseDragged(double mx, double my) {
        mouseX = (int) mx;
        mouseY = (int) my;
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        return false;
    }

    public boolean charTyped(char ch) {
        return false;
    }

    public boolean keyPressed(int key) {
        return false;
    }

    public boolean typing() {
        return false;
    }

    // ---- helpers ----

    boolean over(String key) {
        JsonObject o = L.obj(key);
        return over(Layout.i(o, "x", 0), Layout.i(o, "y", 0), Layout.i(o, "w", 0), Layout.i(o, "h", 0));
    }

    boolean over(int x, int y, int w, int h) {
        float mx = mouseX - ox, my = mouseY - oy;
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    // MC text with a chosen shadow colour (rgb, no alpha).
    static void text(HudCanvas c, String s, float x, float y, int rgb, int shadow) {
        c.text(s, x, y, 0xFF000000 | rgb, 0xFF000000 | shadow);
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
