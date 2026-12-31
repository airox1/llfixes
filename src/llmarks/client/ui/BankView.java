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
        drawDialog(c, now);
        drawTooltip(c);
    }

    // ======== tabs (parts 2 to 5) ========

    void drawTabContent(HudCanvas c, long now) {
        String t = openTab();
        repeatHeld(now);
        sendQuotes(now);
        if ("notes".equals(t)) drawNotes(c, now);
        else if ("pay".equals(t)) drawPay(c, now);
        else if ("history".equals(t)) drawHistory(c, now);
        else if ("top".equals(t)) drawTop(c, now);
    }

    // ---- shared: a button with normal / hover / pressed / disabled at one box ----

    String btnState(String key, boolean enabled) {
        if (!enabled) return "disabled";
        if (key.equals(pressed)) return "pressed";
        return over(key + "_normal") ? "hover" : "normal";
    }

    void button(HudCanvas c, String key, boolean enabled) {
        L.place(c, key + "_" + btnState(key, enabled), ox, oy);
    }

    // The server's state for one of its buttons ("ok" when it doesn't list it).
    JsonObject serverButton(JsonArray buttons, String id) {
        for (JsonElement e : buttons) if (id.equals(str(e.getAsJsonObject(), "id", ""))) return e.getAsJsonObject();
        return null;
    }

    boolean ok(JsonObject b) {
        return b == null || "ok".equals(str(b, "state", "ok"));
    }

    boolean moneyOn() {
        return model != null && "ok".equals(str(model, "state", "ok"));
    }

    // ---- amount rows (Notes withdraw and Pay share the same rules as the Trade screen's amount) ----

    final java.util.Map<String, Long> amount = new java.util.HashMap<>();
    final java.util.Map<String, Boolean> quoteWanted = new java.util.HashMap<>();
    String focus;           // "notes" / "pay" amount field, or "search"
    String typed;           // digits while typing in an amount field
    long lastQuote = -100000;
    String heldKey; long heldSince = -1, lastRepeat; int heldStep;

    JsonObject side(String p) {
        return "notes".equals(p) ? obj(obj(model, "notes"), "withdraw") : obj(model, "pay");
    }

    long amountOf(String p) {
        if (!amount.containsKey(p)) amount.put(p, (long) num(side(p), "amount", 0));
        return amount.get(p);
    }

    long maxOf(String p) {
        return (long) num(side(p), "max", num(model, "balance", 0));
    }

    void setAmount(String p, long n) {
        n = Math.max(0, Math.min(maxOf(p), n));
        if (n != amountOf(p)) { amount.put(p, n); quoteWanted.put(p, true); }
    }

    // Quotes at most every 150 ms, so the server's button states and tooltips follow the amount.
    void sendQuotes(long now) {
        if (now - lastQuote < 150) return;
        for (String p : new String[]{"notes", "pay"}) {
            if (!Boolean.TRUE.equals(quoteWanted.get(p))) continue;
            quoteWanted.put(p, false);
            lastQuote = now;
            JsonObject f = new JsonObject();
            f.addProperty("qty", amountOf(p));
            if ("pay".equals(p)) { String to = str(obj(model, "pay"), "selected", null); if (to != null) f.addProperty("entryId", to); }
            host.act("notes".equals(p) ? "wd_quote" : "pay_quote", f);
        }
    }

    void repeatHeld(long now) {
        if (heldKey == null || heldSince < 0) return;
        long held = now - heldSince;
        if (held < 400) return;
        long every = held > 2000 ? 30 : held > 1000 ? 60 : 110;
        if (now - lastRepeat >= every) {
            lastRepeat = now;
            String p = heldKey.contains("notes") ? "notes" : "pay";
            setAmount(p, amountOf(p) + (heldKey.endsWith("plus") ? heldStep : -heldStep));
        }
    }

    JsonObject textSpec(String p) {
        JsonObject n = L.obj("notes_text_and_rows");
        return "notes".equals(p) ? obj(n, "withdraw_side") : L.obj("pay_text_and_rows");
    }

    void drawAmountRow(HudCanvas c, String p) {
        JsonObject ws = obj(L.obj("notes_text_and_rows"), "withdraw_side"), sp = textSpec(p);
        JsonArray sb = arr(side(p), "buttons");
        long amt = amountOf(p), max = maxOf(p);
        boolean on = moneyOn();
        String bp = "btn_" + p;
        boolean minus = on && amt > 0, plus = on && amt < max;
        button(c, bp + "_minus", minus);
        button(c, bp + "_plus", plus);
        JsonObject pm = obj(ws, "pm_colour");
        for (String k : new String[]{"minus", "plus"}) {
            JsonObject lab = obj(sp, k + "_label");
            boolean en = k.equals("minus") ? minus : plus;
            int dy = (bp + "_" + k).equals(pressed) ? 1 : 0;
            textC(c, str(lab, "text", k.equals("minus") ? "-" : "+"), Layout.f(lab, "centre_x", 196), Layout.i(lab, "y", 187) + dy,
                    en ? Layout.rgb(pm, "normal", 0xFFFFFF) : Layout.rgb(pm, "disabled", 0x707684), en ? Layout.rgb(pm, "shadow", 0x3E3E3E) : Layout.rgb(pm, "disabled_shadow", 0x161921));
        }
        // the field: number + gold M, a gold ring while it has focus
        if (p.equals(focus)) L.place(c, p + "_amount_focus", ox, oy);
        JsonObject af = obj(sp, "amount_field");
        String num = p.equals(focus) && typed != null ? typed : fieldNumber(c, amt, 60);
        String caret = p.equals(focus) && (now / 500) % 2 == 0 ? "_" : "";
        float cx = Layout.f(af, "centre_x", 236), w = c.width(num + " M" + caret);
        float x = ox + Math.round(cx - w / 2f), y = oy + Layout.i(af, "y", 187);
        text(c, num, x, y, 0xFFFFFF, 0x3E3E3E);
        text(c, " M" + caret, x + c.width(num), y, Anim.rgb(244, 200, 88), Anim.rgb(70, 52, 24));
        // quick buttons: 10, 100, 1k add; All sets the whole balance
        JsonObject ql = obj(ws, "quick_labels");
        JsonArray texts = arr(ql, "texts"), cxs = arr(ql, "centre_x");
        String[] keys = {"10", "100", "1k", "all"};
        String[] ids = "notes".equals(p) ? new String[]{"wd_q10", "wd_q100", "wd_q1k", "wd_max"} : new String[]{null, null, null, "pay_all"};
        for (int i = 0; i < 4; i++) {
            String k = bp + "_quick_" + keys[i];
            boolean en = on && max > 0 && (ids[i] == null || ok(serverButton(sb, ids[i])));
            button(c, k, en);
            boolean all = i == 3, hov = en && over(k + "_normal");
            int col = !en ? Layout.rgb(ql, "disabled", 0x707684) : all ? Layout.rgb(ql, "all_colour", 0xFFECA0) : hov ? Layout.rgb(ql, "hover", 0xECF0F8) : Layout.rgb(ql, "colour", 0xC8D0E0);
            int shc = !en ? Layout.rgb(ql, "disabled_shadow", 0x161921) : all ? Layout.rgb(ql, "all_shadow", 0x463418) : Layout.rgb(ql, "shadow", 0x1A1E28);
            textC(c, texts.get(i).getAsString(), cxs.get(i).getAsFloat(), Layout.i(ql, "y", 203) + (k.equals(pressed) ? 1 : 0), col, shc);
        }
        // the action button: Withdraw / Send, with its icon
        String act = "notes".equals(p) ? "btn_withdraw" : "btn_send";
        JsonObject ab = serverButton(sb, "notes".equals(p) ? "withdraw" : "pay");
        boolean en = on && amt > 0 && ok(ab) && quoteFresh(p);
        button(c, act, en);
        JsonObject spec = "notes".equals(p) ? obj(L.obj("notes_text_and_rows"), "withdraw_button") : obj(sp, "send_button");
        iconButtonLabel(c, act, "notes".equals(p) ? "icon_notes" : "icon_pay", "notes".equals(p) ? "Withdraw" : "Send", spec, en);
    }

    // The server's quote has caught up with the amount on screen (so its button state applies to it).
    boolean quoteFresh(String p) {
        JsonObject q = obj(side(p), "quote");
        return !Boolean.TRUE.equals(quoteWanted.get(p)) && (!q.has("amount") || (long) num(q, "amount", -1) == amountOf(p));
    }

    // icon + 3 px + label, centred as one group on the button; down 1 px while pressed.
    void iconButtonLabel(HudCanvas c, String key, String icon, String label, JsonObject spec, boolean en) {
        JsonObject wb = obj(L.obj("notes_text_and_rows"), "withdraw_button");
        String ic = en ? icon : (L.has(icon + "_disabled") ? icon + "_disabled" : icon);
        JsonObject b = L.obj(key + "_normal");
        int bx = Layout.i(b, "x", 0), bw = Layout.i(b, "w", 94);
        float group = L.texW(ic) + 3 + c.width(label);
        float gx = ox + Math.round(bx + (bw - group) / 2f);
        int dy = key.equals(pressed) ? 1 : 0;
        L.draw(c, ic, gx, oy + Layout.i(spec, "icon_y", 219) + dy, 1f);
        int col = en ? Layout.rgb(wb, "colour", 0x3C240A) : Layout.rgb(wb, "disabled", 0x2E261A);
        int shc = en ? Layout.rgb(wb, "shadow", 0xFFECA0) : Layout.rgb(wb, "disabled_shadow", 0x827050);
        text(c, label, gx + L.texW(ic) + 3, oy + Layout.i(spec, "y", 221) + dy, col, shc);
    }

    void textC(HudCanvas c, String s, float cx, float y, int rgb, int shadow) {
        text(c, s, ox + Math.round(cx - c.width(s) / 2f), oy + y, rgb, shadow);
    }

    // ---- Notes tab ----

    int notesScroll;
    JsonArray lastNotes = new JsonArray();
    int goneIndex = -1; long goneAt = -100000; JsonObject goneRow;

    JsonArray noteRows() {
        return arr(obj(model, "notes"), "list");
    }

    void trackNotes(long now) {
        JsonArray rows = noteRows();
        if (rows.size() == lastNotes.size() - 1) { // one note deposited: fade it and slide the rows below up
            for (int i = 0; i < lastNotes.size(); i++) {
                String s = str(lastNotes.get(i).getAsJsonObject(), "serial", "");
                boolean still = false;
                for (JsonElement e : rows) if (s.equals(str(e.getAsJsonObject(), "serial", ""))) still = true;
                if (!still) { goneIndex = i; goneRow = lastNotes.get(i).getAsJsonObject(); goneAt = now; break; }
            }
        }
        lastNotes = rows;
        notesScroll = Math.max(0, Math.min(notesScroll, Math.max(0, rows.size() - 2)));
    }

    void drawNotes(HudCanvas c, long now) {
        trackNotes(now);
        L.place(c, "notes_panel", ox, oy);
        JsonObject nt = L.obj("notes_text_and_rows"), sum = obj(nt, "summary"), rs = obj(nt, "rows");
        JsonObject summary = obj(obj(model, "notes"), "summary");
        // summary bar
        L.place(c, over("notes_info_normal") ? "notes_info_hover" : "notes_info_normal", ox, oy);
        long count = (long) num(summary, "count", noteRows().size());
        String label = str(summary, "countText", count + (count == 1 ? " note" : " notes"));
        int lx = Layout.i(sum, "x", 89), ly = Layout.i(sum, "y", 174);
        text(c, label, ox + lx, oy + ly, Layout.rgb(sum, "label_colour", 0x96A0B4), Layout.rgb(sum, "label_shadow", 0x14171E));
        int lw = c.width(label);
        L.draw(c, "gold_dot", ox + lx + lw + 4, oy + ly + 3, 1f); // a 2 px gap either side of the dot
        long totN = (long) num(summary, "total", 0);
        String tot = Anim.commas(totN), mS = " M";
        int troom = 177 - 1 - (lx + lw + 8);   // the summary box ends at x 177
        if (c.width(tot + mS) > troom) mS = "";
        if (c.width(tot) > troom) tot = fieldK(totN);
        text(c, tot, ox + lx + lw + 8, oy + ly, Layout.rgb(sum, "total_colour", 0xFFFFFF), Layout.rgb(sum, "total_shadow", 0x0E1016));
        if (!mS.isEmpty()) text(c, mS, ox + lx + lw + 8 + c.width(tot), oy + ly, Layout.rgb(sum, "M", 0xF4C858), Anim.rgb(70, 52, 24));
        // the list: 2 rows in view, 13 px pitch
        JsonArray rows = noteRows();
        int rx = Layout.i(rs, "x", 75), ry0 = Layout.i(rs, "y", 187), pitch = Layout.i(rs, "pitch", 13);
        c.clip((int) ox + rx, (int) oy + ry0, (int) ox + rx + 96, (int) oy + ry0 + 2 * pitch);
        long ga = now - goneAt;
        int slide = ga < 50 ? 9 : ga < 100 ? 5 : 0; // rows below the deposited one slide up 4, 8, 13 px
        if (ga < 150 && goneRow != null) {
            float a = ga < 50 ? 0.66f : ga < 100 ? 0.33f : 0f;
            int vi = goneIndex - notesScroll;
            if (a > 0 && vi >= 0 && vi < 2) noteRow(c, goneRow, rx, ry0 + vi * pitch, vi + notesScroll, a, false);
        }
        for (int i = 0; i < 3; i++) {
            int idx = notesScroll + i;
            if (idx >= rows.size()) break;
            int dy = ga < 150 && goneIndex >= 0 && idx >= goneIndex ? slide + (ga < 150 && slide > 0 ? 0 : 0) : 0;
            float y = ry0 + i * pitch + (ga < 150 && idx >= goneIndex ? dy : 0);
            noteRow(c, rows.get(idx).getAsJsonObject(), rx, y, idx, 1f, true);
        }
        c.endClip();
        if (rows.isEmpty()) {
            JsonObject em = obj(rs, "empty");
            textC(c, str(model.has("empty") ? obj(model, "empty") : em, "notes", "No notes"), Layout.f(em, "centre_x", 122.5f), Layout.i(em, "y", 197),
                    Layout.rgb(em, "colour", 0x60687C), Layout.rgb(em, "shadow", 0x0E1016));
        }
        // thumb: 3-slice, height max(8, round(23*2/notes)); hidden with 2 or fewer
        if (rows.size() > 2) {
            int th = Math.max(8, Math.round(23 * 2f / rows.size())), range = 23 - th;
            int ty = 188 + Math.round(range * notesScroll / (float) (rows.size() - 2));
            thumb3(c, 173, ty, th);
        }
        // Deposit all
        JsonObject da = obj(obj(obj(model, "notes"), "deposit"), "button");
        boolean daOn = moneyOn() && ok(da) && !rows.isEmpty();
        button(c, "btn_deposit_all", daOn);
        iconButtonLabel(c, "btn_deposit_all", "icon_notes", "Deposit all", obj(nt, "deposit_all_button"), daOn);
        // Withdraw a note
        JsonObject hd = obj(obj(nt, "withdraw_side"), "header");
        textC(c, str(hd, "text", "Withdraw a note"), Layout.f(hd, "centre_x", 236), Layout.i(hd, "y", 173), Layout.rgb(hd, "colour", 0x96A0B4), Layout.rgb(hd, "shadow", 0x14171E));
        drawAmountRow(c, "notes");
    }

    void thumb3(HudCanvas c, int x, int y, int h) {
        L.draw(c, "notes_thumb_top", ox + x, oy + y, 1f);
        for (int yy = y + 2; yy < y + h - 1; yy++) L.draw(c, "notes_thumb_mid", ox + x, oy + yy, 1f);
        L.draw(c, "notes_thumb_bottom", ox + x, oy + y + h - 1, 1f);
    }

    void noteRow(HudCanvas c, JsonObject r, float rx, float y, int idx, float a, boolean live) {
        JsonObject rs = obj(L.obj("notes_text_and_rows"), "rows"), am = obj(rs, "amount"), dp = obj(rs, "deposit");
        L.draw(c, idx % 2 == 0 ? "notes_row_a" : "notes_row_b", ox + rx, oy + y, a);
        L.draw(c, "mini_note", ox + rx + 2, oy + y + 3, a);
        long n = (long) num(r, "amount", 0);
        int room = Layout.i(dp, "x_in_row", 52) - 3 - Layout.i(am, "x_in_row", 16);
        // Commas first (his rule), dropping " M" before falling back to 7.5k / 150k only when even that doesn't fit.
        String s = Anim.commas(n), mS = " M";
        if (c.width(s + mS) > room) mS = "";
        if (c.width(s + mS) > room) { s = fieldK(n); mS = " M"; }
        if (c.width(s + mS) > room) mS = "";
        float tx = ox + rx + Layout.i(am, "x_in_row", 16), ty = oy + y + Layout.i(am, "y_in_row", 3);
        c.text(s, tx, ty, Anim.argb(a, 0xFFFFFF), Anim.argb(a, 0x3E3E3E));
        if (!mS.isEmpty()) c.text(mS, tx + c.width(s), ty, Anim.argb(a, Anim.rgb(244, 200, 88)), Anim.argb(a, Anim.rgb(70, 52, 24)));
        JsonObject b = obj(r, "button");
        boolean en = live && moneyOn() && ok(b);
        float bx = rx + Layout.i(dp, "x_in_row", 52), by = y + Layout.i(dp, "y_in_row", 0);
        boolean hov = en && over((int) bx, (int) by, 41, 12);
        String key = "note" + idx;
        String st = !en ? "disabled" : key.equals(pressed) ? "pressed" : hov ? "hover" : "normal";
        L.draw(c, "btn_note_deposit_" + st, ox + bx, oy + by, a);
        int col = !en ? Layout.rgb(dp, "disabled", 0x707684) : hov ? Layout.rgb(dp, "hover", 0xFFECA0) : Layout.rgb(dp, "colour", 0xE2E6EE);
        int shc = !en ? Layout.rgb(dp, "disabled_shadow", 0x161921) : Layout.rgb(dp, "shadow", 0x1A1E28);
        c.text("Deposit", ox + bx + Layout.i(dp, "label_x_in_button", 3), oy + by + Layout.i(dp, "label_y_in_button", 2) + (key.equals(pressed) ? 1 : 0), Anim.argb(a, col), Anim.argb(a, shc));
    }

    int noteRowAt() {
        JsonObject rs = obj(L.obj("notes_text_and_rows"), "rows");
        int rx = Layout.i(rs, "x", 75), ry0 = Layout.i(rs, "y", 187);
        for (int i = 0; i < 2; i++) {
            int idx = notesScroll + i;
            if (idx >= noteRows().size()) break;
            if (over(rx + 52, ry0 + i * 13, 41, 12)) return idx;
        }
        return -1;
    }

    // ---- Pay tab ----

    String search = "";
    long searchAt = -1;
    int payScroll;
    boolean payDrag;

    JsonArray players() {
        return arr(obj(model, "pay"), "players");
    }

    void drawPay(HudCanvas c, long now) {
        L.place(c, "pay_panel", ox, oy);
        JsonObject pt = L.obj("pay_text_and_rows"), se = obj(pt, "search"), rs = obj(pt, "rows");
        if (searchAt >= 0 && now - searchAt > 200) { // live filter, sent after a short pause in typing
            searchAt = -1;
            JsonObject f = new JsonObject();
            f.addProperty("search", search);
            host.act("pay_search", f);
        }
        if ("search".equals(focus)) L.place(c, "pay_search_focus", ox, oy);
        float sx = ox + Layout.i(se, "text_x", 89), sy = oy + Layout.i(se, "y", 174);
        if (search.isEmpty() && !"search".equals(focus)) text(c, str(se, "placeholder", "Search"), sx, sy, Layout.rgb(se, "placeholder_colour", 0x60687C), Layout.rgb(se, "shadow", 0x0E1016));
        else {
            text(c, search, sx, sy, 0xFFFFFF, Layout.rgb(se, "shadow", 0x0E1016));
            if ("search".equals(focus) && (now / 500) % 2 == 0) c.fill(sx + c.width(search) + 1, sy - 1, 1, 9, 0xFFFFFFFF);
        }
        JsonArray pl = players();
        String sel = str(obj(model, "pay"), "selected", null);
        int rx = Layout.i(rs, "x", 75), ry0 = Layout.i(rs, "y", 187), pitch = Layout.i(rs, "pitch", 14);
        payScroll = Math.max(0, Math.min(payScroll, Math.max(0, pl.size() - 3)));
        JsonObject nm = obj(rs, "name"), hf = obj(rs, "head_frame"), dot = obj(rs, "dot");
        for (int i = 0; i < 3; i++) {
            int idx = payScroll + i;
            if (idx >= pl.size()) break;
            JsonObject p = pl.get(idx).getAsJsonObject();
            float y = ry0 + i * pitch;
            boolean isSel = str(p, "uuid", "").equals(sel);
            L.draw(c, isSel ? "pay_row_selected" : idx % 2 == 0 ? "pay_row_a" : "pay_row_b", ox + rx, oy + y, 1f);
            if (!isSel && over(rx, (int) y, 96, pitch)) L.draw(c, "pay_row_hover", ox + rx, oy + y, 1f);
            L.draw(c, "head_frame", ox + rx + Layout.i(hf, "x_in_row", 3), oy + y + Layout.i(hf, "y_in_row", 2), 1f);
            c.face(str(p, "uuid", ""), str(p, "name", ""), ox + rx + Layout.i(hf, "face_x_in_row", 4), oy + y + Layout.i(hf, "face_y_in_row", 3), 1f);
            text(c, str(p, "name", ""), ox + rx + Layout.i(nm, "x_in_row", 16), oy + y + Layout.i(nm, "y_in_row", 3),
                    isSel ? Layout.rgb(nm, "selected", 0xFFECA0) : Layout.rgb(nm, "colour", 0xE2E6EE), isSel ? Layout.rgb(nm, "selected_shadow", 0x463418) : Layout.rgb(nm, "shadow", 0x282C38));
            boolean online = p.has("online") && p.get("online").getAsBoolean();
            L.draw(c, online ? "pay_dot_online" : "pay_dot_offline", ox + rx + Layout.i(dot, "x_in_row", 88), oy + y + Layout.i(dot, "y_in_row", 5), 1f);
        }
        if (pl.isEmpty()) textC(c, str(obj(model, "empty"), "pay", "No players found"), 123, 203, Anim.rgb(96, 104, 124), Anim.rgb(14, 16, 22));
        if (pl.size() > 3) { // 16 px thumb from y 188 to 211
            int ty = 188 + Math.round(23 * payScroll / (float) (pl.size() - 3));
            String st = payDrag ? "drag" : over(173, ty, 4, 16) ? "hover" : "normal";
            L.draw(c, "pay_thumb_" + st, ox + 173, oy + ty, 1f);
        }
        // To: name
        JsonObject to = obj(pt, "to_line");
        String lbl = str(to, "label", "To:");
        float tx = ox + Layout.i(to, "x", 190), ty = oy + Layout.i(to, "y", 173);
        text(c, lbl, tx, ty, Layout.rgb(to, "label_colour", 0x96A0B4), Layout.rgb(to, "label_shadow", 0x14171E));
        String who = str(obj(model, "pay"), "selectedName", "");
        if (!who.isEmpty()) text(c, who, tx + c.width(lbl + " "), ty, Layout.rgb(to, "name_colour", 0xFFECA0), Layout.rgb(to, "name_shadow", 0x463418));
        drawAmountRow(c, "pay");
    }

    int payRowAt() {
        JsonObject rs = obj(L.obj("pay_text_and_rows"), "rows");
        int rx = Layout.i(rs, "x", 75), ry0 = Layout.i(rs, "y", 187);
        for (int i = 0; i < 3; i++) {
            int idx = payScroll + i;
            if (idx >= players().size()) break;
            if (over(rx, ry0 + i * 14, 96, 14)) return idx;
        }
        return -1;
    }

    // ---- History tab ----

    int histScroll;
    long histPage = -1, pageAt = -100000;
    int pageDir;
    JsonArray oldPage = new JsonArray();
    boolean histDrag;

    JsonObject hist() {
        return obj(model, "history");
    }

    void drawHistory(HudCanvas c, long now) {
        JsonObject h = hist();
        JsonArray rows = arr(h, "rows");
        long pg = (long) num(h, "page", 0);
        if (histPage >= 0 && pg != histPage) { pageDir = pg > histPage ? -1 : 1; pageAt = now; histScroll = 0; }
        if (pg != histPage) histPage = pg;
        L.place(c, "history_track", ox, oy);
        long t = now - pageAt;
        c.clip((int) ox + 74, (int) oy + 169, (int) ox + 275, (int) oy + 169 + 48);
        if (t < 90) { // old rows slide 3 then 6 px toward their side (alpha 0.6, 0.2); new rows come in from 6 then 3 px (0.4, 0.8)
            histRows(c, oldPage, 0, (t < 45 ? 3 : 6) * pageDir, t < 45 ? 0.6f : 0.2f);
            histRows(c, rows, histScroll, (t < 45 ? 6 : 3) * -pageDir, t < 45 ? 0.4f : 0.8f);
        } else {
            histRows(c, rows, histScroll, 0, 1f);
            oldPage = rows;
        }
        c.endClip();
        if (rows.isEmpty()) {
            textC(c, str(h, "empty", "No activity yet").isEmpty() ? "No activity yet" : str(h, "empty", "No activity yet"), 174.5f, 189, Anim.rgb(96, 104, 124), Anim.rgb(14, 16, 22));
            return; // no pager
        }
        if (rows.size() > 3) {
            JsonObject th = obj(L.obj("history_text"), "thumb");
            int y0 = Layout.i(th, "y_top", 170), y1 = Layout.i(th, "y_max", 199);
            int ty = y0 + Math.round((y1 - y0) * histScroll / (float) (rows.size() - 3));
            L.draw(c, "history_thumb_" + (histDrag ? "drag" : over(277, ty, 7, 16) ? "hover" : "normal"), ox + 277, oy + ty, 1f);
        }
        JsonArray hb = arr(h, "buttons");
        button(c, "btn_page_prev", ok(serverButton(hb, "hist_prev")));
        button(c, "btn_page_next", ok(serverButton(hb, "hist_next")));
        JsonObject tx = obj(obj(L.obj("history_text"), "pager"), "text");
        textC(c, str(h, "pageText", "Page " + (pg + 1) + "/" + (long) num(h, "pages", 1)), Layout.f(tx, "centre_x", 179.5f), Layout.i(tx, "y", 223),
                Layout.rgb(tx, "colour", 0xAAB4C8), Layout.rgb(tx, "shadow", 0x14171E));
    }

    void histRows(HudCanvas c, JsonArray rows, int scroll, int dx, float a) {
        JsonObject ht = L.obj("history_text"), de = obj(ht, "description"), am = obj(ht, "amount"), tm = obj(ht, "time");
        // the time column: left of the widest amount on screen, minus 8
        int widest = 0;
        for (int i = 0; i < 3 && scroll + i < rows.size(); i++) widest = Math.max(widest, c.width(amountText(rows.get(scroll + i).getAsJsonObject()) + " M"));
        int right = Layout.i(am, "right_edge", 271), timeRight = right - widest - 8;
        for (int i = 0; i < 4; i++) {
            int idx = scroll + i;
            if (idx >= rows.size()) break;
            JsonObject r = rows.get(idx).getAsJsonObject();
            float y = oy + 169 + i * 16, x = ox + 74 + dx;
            L.draw(c, idx % 2 == 0 ? "history_row_a" : "history_row_b", x, y, a);
            boolean in = "in".equals(str(r, "kind", "in"));
            L.draw(c, in ? "badge_in" : "badge_out", x + 4, y + 3, a);
            // a long source text ends in "..." before the time column
            String ago0 = str(r, "ago", "");
            int room = timeRight - c.width(ago0) - 5 - Layout.i(de, "x_in_row", 17) - 74;
            String desc = str(r, "desc", "");
            if (c.width(desc) > room) { while (desc.length() > 1 && c.width(desc + "...") > room) desc = desc.substring(0, desc.length() - 1); desc = desc.trim() + "..."; }
            c.text(desc, x + Layout.i(de, "x_in_row", 17), y + Layout.i(de, "y_in_row", 4), Anim.argb(a, Layout.rgb(de, "colour", 0xE2E6EE)), Anim.argb(a, Layout.rgb(de, "shadow", 0x282C38)));
            String at = amountText(r);
            float axr = ox + right + dx - c.width(at + " M");
            c.text(at, axr, y + 4, Anim.argb(a, in ? Layout.rgb(am, "in", 0x82E282) : Layout.rgb(am, "out", 0xF06E68)), Anim.argb(a, Layout.rgb(am, "shadow", 0x1E221E)));
            c.text(" M", axr + c.width(at), y + 4, Anim.argb(a, Layout.rgb(am, "M", 0xF4C858)), Anim.argb(a, Layout.rgb(am, "M_shadow", 0x3C2C14)));
            String ago = str(r, "ago", "");
            c.text(ago, ox + timeRight + dx - c.width(ago), y + 4, Anim.argb(a, Layout.rgb(tm, "colour", 0x767E90)), Anim.argb(a, Layout.rgb(tm, "shadow", 0x14171E)));
        }
    }

    static String amountText(JsonObject r) {
        String t = str(r, "amountText", null);
        if (t != null) return t;
        long n = (long) num(r, "amount", 0);
        return (n >= 0 ? "+" : "-") + Anim.commas(Math.abs(n));
    }

    // ---- Top tab ----

    void drawTop(HudCanvas c, long now) {
        JsonObject top = obj(model, "top"), tt = L.obj("top_text_and_heads");
        JsonArray rows = arr(top, "rows");
        JsonObject nm = obj(tt, "name"), bal = obj(tt, "balance"), cols = obj(nm, "colours");
        for (int i = 0; i < Math.min(3, rows.size()); i++) {
            JsonObject r = rows.get(i).getAsJsonObject();
            String rk = String.valueOf(i + 1);
            JsonObject box = L.obj("top_row_" + rk);
            float x = ox + Layout.i(box, "x", 74), y = oy + Layout.i(box, "y", 169 + i * 16);
            L.draw(c, "top_row_" + rk, x, y, 1f);
            L.draw(c, "medal_" + rk, x + 4, y + 3, 1f);
            L.draw(c, "head_frame", x + 19, y + 3, 1f);
            c.face(str(r, "uuid", ""), str(r, "name", ""), x + 20, y + 4, 1f);
            text(c, str(r, "name", ""), ox + Layout.i(nm, "x", 107), y + Layout.i(nm, "y_in_row", 4), Layout.rgb(cols, rk, 0xFFFFFF), Layout.rgb(nm, "shadow", 0x1E1A14));
            moneyRight(c, (long) num(r, "balance", 0), ox + Layout.i(bal, "right_edge", 281), y + 4, 0xFFFFFF, Layout.rgb(bal, "shadow", 0x282828), Layout.rgb(bal, "M", 0xF4C858), Layout.rgb(bal, "M_shadow", 0x3C2C14));
        }
        if (rows.isEmpty()) textC(c, str(obj(model, "empty"), "top", "Nobody on the board yet"), 179.5f, 189, Anim.rgb(96, 104, 124), Anim.rgb(14, 16, 22));
        L.place(c, "top_divider", ox, oy);
        // your own row and the show / hide eye
        JsonObject you = obj(top, "you");
        boolean shown = you.has("shown") && you.get("shown").getAsBoolean();
        L.place(c, shown ? "top_you_row" : "top_you_row_hidden", ox, oy);
        JsonObject yr = L.obj("top_you_row"), rank = obj(tt, "you_rank");
        float y = oy + Layout.i(yr, "y", 220), x = ox + Layout.i(yr, "x", 74);
        String rt = shown ? str(you, "rankText", "-") : "-";
        text(c, rt, ox + Layout.i(rank, "right_edge", 90) - c.width(rt), oy + Layout.i(rank, "y", 224),
                shown ? Layout.rgb(rank, "colour", 0xAAB4C8) : Layout.rgb(rank, "hidden_colour", 0x646C7C), Layout.rgb(rank, "shadow", 0x14171E));
        L.draw(c, "head_frame", x + 19, y + 2, 1f);
        c.face(str(you, "uuid", ""), str(you, "name", ""), x + 20, y + 3, shown ? 1f : 0.55f);
        text(c, "You", ox + Layout.i(nm, "x", 107), y + 4, shown ? Layout.rgb(cols, "you", 0xFFECA0) : Layout.rgb(cols, "you_hidden", 0x788090),
                shown ? Layout.rgb(nm, "you_shadow", 0x3C2C14) : Layout.rgb(nm, "you_hidden_shadow", 0x14171E));
        moneyRight(c, (long) num(you, "balance", 0), ox + Layout.i(bal, "you_right_edge", 265), y + 4, shown ? 0xFFFFFF : Layout.rgb(bal, "you_hidden", 0x788090),
                Layout.rgb(bal, "shadow", 0x282828), shown ? Layout.rgb(bal, "M", 0xF4C858) : Layout.rgb(bal, "you_hidden_M", 0x826E46), Layout.rgb(bal, "M_shadow", 0x3C2C14));
        JsonObject tg = obj(top, "toggle");
        if (tg.size() == 0) tg = obj(you, "toggle");
        boolean en = moneyOn() && ok(tg);
        String key = shown ? "toggle_shown" : "toggle_hidden";
        String st = !en ? "normal" : "toggle".equals(pressed) ? "pressed" : over("toggle_shown_normal") ? "hover" : "normal";
        L.place(c, key + "_" + st, ox, oy, 0, 0, en ? 1f : 0.5f);
    }

    void moneyRight(HudCanvas c, long n, float right, float y, int col, int shadow, int mcol, int mshadow) {
        String s = bigNumber(n);
        float x = right - c.width(s + " M");
        text(c, s, x, y, col, shadow);
        text(c, " M", x + c.width(s), y, mcol, mshadow);
    }

    // ---- B1 confirm dialogs (vault look): open frames 1-4 at 45 ms, close 3-0 ----

    JsonObject dlgShown;      // the confirm being drawn (kept while it closes)
    long dlgAt = -100000;
    boolean dlgClosing;

    JsonObject confirm() {
        return model != null && model.has("confirm") && model.get("confirm").isJsonObject() ? model.getAsJsonObject("confirm") : null;
    }

    void drawDialog(HudCanvas c, long now) {
        JsonObject cf = confirm();
        if (cf != null && cf != dlgShown) { if (dlgShown == null || dlgClosing) dlgAt = now; dlgShown = cf; dlgClosing = false; }
        if (cf == null && dlgShown != null && !dlgClosing) { dlgClosing = true; dlgAt = now; }
        if (dlgShown == null) return;
        JsonObject dg = L.obj("dialogs");
        JsonArray alpha = arr(obj(dg, "backdrop"), "alpha_by_frame"), dys = arr(dg, "open_dy");
        int f = (int) ((now - dlgAt) / 45);
        int frame = dlgClosing ? 3 - f : Math.min(4, f + 1);
        if (dlgClosing && frame < 0) { dlgShown = null; return; }
        frame = Math.max(0, Math.min(4, frame));
        int a = alpha.get(frame).getAsInt(), dy = dys.get(Math.min(frame, dys.size() - 1)).getAsInt();
        if (frame == 0) dy = 6;
        c.layer(450);
        c.fill(0, 0, sw, sh, (a << 24) | Anim.rgb(8, 10, 16));
        boolean note = "withdraw".equals(str(dlgShown, "kind", ""));
        String p = note ? "dlg_note" : "dlg_confirm";
        JsonObject spec = obj(dg, note ? "confirm_note" : "confirm"), base = obj(dg, "confirm");
        float panelA = frame == 0 ? 0f : 1f;
        if (panelA > 0) {
            L.place(c, p + "_panel", ox, oy, 0, dy, 1f);
            JsonObject title = obj(dg, "title");
            JsonObject pb = L.obj(p + "_panel");
            textC(c, str(dlgShown, "title", "Confirm"), Layout.f(title, "centre_x", 179.5f), Layout.i(pb, "y", 134) + Layout.i(title, "y_offset_from_panel_top", 6) + dy,
                    Layout.rgb(title, "colour", 0xFFECA0), Layout.rgb(title, "shadow", 0x463418));
            String l1 = str(dlgShown, "text", ""), extra = str(dlgShown, "extra", "");
            String l2 = extra.contains(". ") ? extra.substring(0, extra.indexOf(". ") + 1) : extra;
            JsonObject s1 = obj(base, "line1"), s2 = obj(base, "line2");
            textC(c, l1, 179.5f, Layout.i(obj(spec, "line1"), "y", 159) + dy, Layout.rgb(s1, "colour", 0xFFFFFF), Layout.rgb(s1, "shadow", 0x3E3E3E));
            textC(c, l2, 179.5f, Layout.i(obj(spec, "line2"), "y", 169) + dy, Layout.rgb(s2, "colour", 0xA0AABE), Layout.rgb(s2, "shadow", 0x14171E));
            if (note) {
                JsonObject s3 = obj(spec, "line3");
                textC(c, str(s3, "text", "Notes drop into your grave."), 179.5f, Layout.i(s3, "y", 173) + dy, Layout.rgb(s3, "colour", 0xFFCE6E), Layout.rgb(s3, "shadow", 0x463418));
            }
            JsonObject bl = obj(dg, "button_labels");
            for (String k : new String[]{"ok", "cancel"}) {
                String key = p + "_" + k;
                JsonObject box = L.obj(key + "_normal");
                boolean hov = !dlgClosing && over(Layout.i(box, "x", 0), Layout.i(box, "y", 0) + dy, Layout.i(box, "w", 70), Layout.i(box, "h", 19));
                String st = key.equals(pressed) ? "pressed" : hov ? "hover" : "normal";
                L.place(c, key + "_" + st, ox, oy, 0, dy, 1f);
                JsonObject lab = obj(bl, k.equals("ok") ? "ok_gold" : "cancel_steel");
                String txt = k.equals("ok") ? "Confirm" : "Cancel";
                int col = k.equals("cancel") && hov ? Layout.rgb(lab, "hover", 0xECF0F8) : Layout.rgb(lab, "colour", 0xFFFFFF);
                textC(c, txt, Layout.i(box, "x", 0) + Layout.i(box, "w", 70) / 2f, Layout.i(box, "y", 0) + Layout.i(box, "h", 19) / 2f - 3 + dy + (key.equals(pressed) ? 1 : 0), col, Layout.rgb(lab, "shadow", 0x3E3E3E));
            }
        }
        c.endLayer();
    }

    boolean dialogUp() {
        return confirm() != null;
    }

    void dialogYes() {
        JsonObject cf = confirm();
        if (cf == null) return;
        JsonObject f = new JsonObject();
        f.addProperty("token", str(cf, "token", ""));
        host.act("withdraw".equals(str(cf, "kind", "")) ? "withdraw_confirm" : "pay_confirm", f);
    }

    boolean dialogClick() {
        JsonObject cf = confirm();
        String p = "withdraw".equals(str(cf, "kind", "")) ? "dlg_note" : "dlg_confirm";
        if (over(p + "_ok_normal")) { pressed = p + "_ok"; dialogYes(); }
        else if (over(p + "_cancel_normal")) { pressed = p + "_cancel"; host.act("cancel", new JsonObject()); }
        return true;
    }

    // ---- balance: white number, gold " M", centred in the plate; counts to new values over 0.3 s ----

    long balShown = Long.MIN_VALUE, balFrom, balTo, balAt;
    final llmarks.client.hud.ScreenBalance balAnim = new llmarks.client.hud.ScreenBalance();   // the HUD's +/- change animation (his test.13 note)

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

    static String fieldK(long n) {
        return Anim.commas(n / 1000) + ((n % 1000) / 100 > 0 ? "." + (n % 1000) / 100 : "") + "k";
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
        if (model == null) return;
        long bnow = (long) num(model, "balance", 0);
        balAnim.set(bnow, now);
        String num = bigNumber(bnow);
        int x0 = f.get(0).getAsInt(), x1 = f.get(2).getAsInt();
        int w = c.width(num + " M");
        float x = ox + Math.round((x0 + x1 + 1 - w) / 2f), y = oy + Layout.i(bt, "text_y", 114);
        if (Math.abs(bnow) < 10_000_000L)   // the HUD's reels and +/- pop (his test.13 note); 12.4m stays plain
            balAnim.draw(c, null, x + c.width(num), y, Layout.rgb(bt, "colour", 0xFFFFFF), Layout.rgb(bt, "shadow", 0x3E3E3E), now);
        else text(c, num, x, y, Layout.rgb(bt, "colour", 0xFFFFFF), Layout.rgb(bt, "shadow", 0x3E3E3E));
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
        segments(c, shrink(c, line1, 197), Layout.f(ov.getAsJsonObject("line1"), "centre_x", 179.5f), Layout.i(ov.getAsJsonObject("line1"), "y", 170));
        segments(c, shrink(c, line2, 197), Layout.f(ov.getAsJsonObject("line2"), "centre_x", 179.5f), Layout.i(ov.getAsJsonObject("line2"), "y", 180));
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
            // Whole-number economy (Dec 28): bigger caps. Room is from the bar's end to the edge; drop the unit, then the
            // limit (the bar already shows how full it is), so the numbers never run over the bar.
            int vroom = right - (Layout.i(bars, "fill_x", 154) + Layout.i(bars, "fill_full_w", 55) + 3);
            if (c.width(val + us) > vroom) us = "";
            if (c.width(val + us) > vroom) { val = Anim.commas(used); us = " " + unit; }
            if (c.width(val + us) > vroom) us = "";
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

    int segWidth(HudCanvas c, Object[][] segs) {
        int w = 0;
        for (int i = 0; i < segs.length; i++) w += (segs[i][0] == null ? 3 : c.width((String) segs[i][0])) + (i > 0 ? 4 : 0);
        return w;
    }

    // Too wide for the panel (big whole numbers): drop the "M" pieces, then the words after the numbers (earned, spent,
    // today); the numbers and their colours stay.
    Object[][] shrink(HudCanvas c, Object[][] segs, int maxW) {
        if (segWidth(c, segs) <= maxW) return segs;
        java.util.List<Object[]> l = new java.util.ArrayList<>(java.util.Arrays.asList(segs));
        l.removeIf(sg -> "M".equals(sg[0]));
        if (segWidth(c, l.toArray(new Object[0][])) <= maxW) return l.toArray(new Object[0][]);
        l.removeIf(sg -> "earned".equals(sg[0]) || "spent".equals(sg[0]) || "today".equals(sg[0]));
        return l.toArray(new Object[0][]);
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
        if (dlgShown != null) return;
        String t = openTab();
        if (model != null && t != null) {
            if ("notes".equals(t)) {
                if (over("notes_info_normal")) {
                    for (JsonElement e : arr(obj(obj(model, "notes"), "summary"), "tooltip")) { lines.add(e.getAsString()); cols.add(lines.size() == 1 ? TT_MAIN : TT_SECOND); }
                    if (lines.isEmpty()) { lines.add("Notes are items: they drop into your grave"); cols.add(TT_MAIN); lines.add("when you die. Your balance is always safe."); cols.add(TT_SECOND); }
                    return;
                }
                int r = noteRowAt();
                if (r >= 0) { tipFromButton(obj(noteRows().get(r).getAsJsonObject(), "button"), lines, cols); return; }
                if (over("btn_deposit_all_normal")) { tipFromButton(obj(obj(obj(model, "notes"), "deposit"), "button"), lines, cols); return; }
            }
            if ("notes".equals(t) || "pay".equals(t)) {
                String act = "notes".equals(t) ? "btn_withdraw_normal" : "btn_send_normal";
                if (over(act)) { tipFromButton(serverButton(arr(side(t), "buttons"), "notes".equals(t) ? "withdraw" : "pay"), lines, cols); return; }
                String bp = "btn_" + t;
                if (over(bp + "_minus_normal")) { lines.add("Less (Shift 16, Ctrl 64)"); cols.add(TT_MAIN); return; }
                if (over(bp + "_plus_normal")) { lines.add("More (Shift 16, Ctrl 64)"); cols.add(TT_MAIN); return; }
            }
            if ("top".equals(t) && over("toggle_shown_normal")) {
                JsonObject tg = obj(obj(model, "top"), "toggle");
                boolean en = moneyOn() && ok(tg);
                lines.add(str(tg, "tooltip", "")); cols.add(en ? TT_MAIN : TT_WARN);
                return;
            }
        }
        if (over("btn_overview_normal")) { lines.add(model == null ? "Overview" : str(obj(model, "overviewButton"), "tooltip", "Overview")); cols.add(TT_MAIN); return; }
        for (int i = 0; i < 4; i++) {
            if (overTab(i) && tabLocked(i)) {
                lines.add(L.obj("tab_icon_and_label").getAsJsonArray("labels").get(i).getAsString()); cols.add(TT_MAIN);
                for (JsonElement e : arr(model, "tabs")) {
                    JsonObject tb = e.getAsJsonObject();
                    if (TABS[i].equals(str(tb, "id", "")) && !str(tb, "note", "").isEmpty()) { lines.add(str(tb, "note", "")); cols.add(TT_WARN); }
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

    // Tooltip from a server button: its own words ("Adds 500 M to your balance"), in red when it says why it's off.
    void tipFromButton(JsonObject b, java.util.List<String> lines, java.util.List<Integer> cols) {
        if (b == null) return;
        String tip = str(b, "tooltip", "");
        if (tip.isEmpty()) return;
        lines.add(tip);
        cols.add(ok(b) && moneyOn() ? TT_MAIN : TT_WARN);
    }

    // ---- input ----

    int step() {
        return ctrl ? 64 : shift ? 16 : 1;
    }

    void commitTyped() {
        if (typed != null && focus != null && !focus.equals("search")) {
            try { if (!typed.isEmpty()) setAmount(focus, Long.parseLong(typed)); } catch (NumberFormatException ignored) {}
        }
        typed = null;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (dialogUp()) return dialogClick();
        String wasFocus = focus;
        if (focus != null) commitTyped();
        focus = null;
        String t = openTab();
        if (model != null && moneyOn() && ("notes".equals(t) || "pay".equals(t))) {
            String bp = "btn_" + t;
            long amt = amountOf(t), max = maxOf(t);
            if (over(bp + "_minus_normal")) {
                if (amt > 0) { pressed = bp + "_minus"; heldKey = pressed; heldStep = step(); heldSince = now; setAmount(t, amt - step()); }
                return true;
            }
            if (over(bp + "_plus_normal")) {
                if (amt < max) { pressed = bp + "_plus"; heldKey = pressed; heldStep = step(); heldSince = now; setAmount(t, amt + step()); }
                return true;
            }
            long[] adds = {10, 100, 1000};
            String[] keys = {"10", "100", "1k"};
            for (int i = 0; i < 3; i++) if (over(bp + "_quick_" + keys[i] + "_normal") && max > 0) { pressed = bp + "_quick_" + keys[i]; setAmount(t, amt + adds[i]); return true; }
            if (over(bp + "_quick_all_normal") && max > 0) { pressed = bp + "_quick_all"; setAmount(t, max); return true; }
            JsonObject af = obj(textSpec(t), "amount_field");
            JsonArray box = af.getAsJsonArray("box");
            if (box != null && over(box.get(0).getAsInt(), box.get(1).getAsInt(), box.get(2).getAsInt() - box.get(0).getAsInt(), box.get(3).getAsInt() - box.get(1).getAsInt())) {
                focus = t; typed = ""; return true;
            }
            String act = "notes".equals(t) ? "btn_withdraw" : "btn_send";
            if (over(act + "_normal")) {
                JsonObject ab = serverButton(arr(side(t), "buttons"), "notes".equals(t) ? "withdraw" : "pay");
                if (amt > 0 && ok(ab) && quoteFresh(t)) {
                    pressed = act;
                    JsonObject f = new JsonObject();
                    f.addProperty("qty", amt);
                    if ("pay".equals(t)) f.addProperty("entryId", str(obj(model, "pay"), "selected", ""));
                    host.act("notes".equals(t) ? "withdraw" : "pay", f); // over 1,000 M the server answers with the confirm
                }
                return true;
            }
            if ("notes".equals(t)) {
                int r = noteRowAt();
                if (r >= 0) {
                    JsonObject row = noteRows().get(r).getAsJsonObject();
                    if (ok(obj(row, "button"))) {
                        pressed = "note" + r;
                        JsonObject f = new JsonObject();
                        f.addProperty("entryId", str(row, "serial", ""));
                        host.act("deposit_note", f);
                    }
                    return true;
                }
                if (over("btn_deposit_all_normal")) {
                    if (ok(obj(obj(obj(model, "notes"), "deposit"), "button")) && !noteRows().isEmpty()) { pressed = "btn_deposit_all"; host.act("deposit_all", new JsonObject()); }
                    return true;
                }
            }
        }
        if (model != null && "pay".equals(t)) {
            JsonObject se = obj(L.obj("pay_text_and_rows"), "search");
            JsonArray box = se.getAsJsonArray("box");
            if (box != null && over(box.get(0).getAsInt(), box.get(1).getAsInt(), box.get(2).getAsInt() - box.get(0).getAsInt(), box.get(3).getAsInt() - box.get(1).getAsInt())) { focus = "search"; return true; }
            int r = payRowAt();
            if (r >= 0) {
                JsonObject f = new JsonObject();
                f.addProperty("entryId", str(players().get(r).getAsJsonObject(), "uuid", ""));
                host.act("pay_select", f);
                quoteWanted.put("pay", true);
                return true;
            }
            if (players().size() > 3 && over(172, 187, 6, 40)) { payDrag = true; mouseDragged(mx, my); return true; }
        }
        if (model != null && "history".equals(t)) {
            JsonArray hb = arr(hist(), "buttons");
            if (over("btn_page_prev_normal") && ok(serverButton(hb, "hist_prev"))) { pressed = "btn_page_prev"; host.act("hist_prev", new JsonObject()); return true; }
            if (over("btn_page_next_normal") && ok(serverButton(hb, "hist_next"))) { pressed = "btn_page_next"; host.act("hist_next", new JsonObject()); return true; }
            if (arr(hist(), "rows").size() > 3 && over(276, 169, 9, 47)) { histDrag = true; mouseDragged(mx, my); return true; }
        }
        if (model != null && "top".equals(t) && over("toggle_shown_normal")) {
            if (moneyOn() && ok(obj(obj(model, "top"), "toggle"))) { pressed = "toggle"; host.act("top_toggle", new JsonObject()); }
            return true;
        }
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
        heldKey = null;
        heldSince = -1;
        payDrag = histDrag = false;
        return false;
    }

    public boolean mouseDragged(double mx, double my) {
        mouseX = (int) mx;
        mouseY = (int) my;
        if (payDrag) {
            float p = Anim.clamp01((float) ((my - oy - 188 - 8) / 23));
            payScroll = Math.round(p * Math.max(0, players().size() - 3));
            return true;
        }
        if (histDrag) {
            float p = Anim.clamp01((float) ((my - oy - 170 - 8) / 29));
            histScroll = Math.round(p * Math.max(0, arr(hist(), "rows").size() - 3));
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        String t = openTab();
        int d = -(int) Math.signum(amount);
        if ("notes".equals(t)) { notesScroll = Math.max(0, Math.min(Math.max(0, noteRows().size() - 2), notesScroll + d)); return true; }
        if ("pay".equals(t)) { payScroll = Math.max(0, Math.min(Math.max(0, players().size() - 3), payScroll + d)); return true; }
        if ("history".equals(t)) { histScroll = Math.max(0, Math.min(Math.max(0, arr(hist(), "rows").size() - 3), histScroll + d)); return true; }
        return false;
    }

    public boolean charTyped(char ch) {
        if (focus == null) return false;
        if ("search".equals(focus)) {
            if (ch >= 32 && search.length() < 16) { search += ch; searchAt = now; }
            return true;
        }
        if (ch >= '0' && ch <= '9' && (typed == null ? 0 : typed.length()) < 9) typed = (typed == null ? "" : typed) + ch;
        return true;
    }

    public boolean keyPressed(int key) {
        if (dialogUp()) { // Enter = Confirm, Esc = Cancel
            if (key == 257 || key == 335) { dialogYes(); return true; }
            if (key == 256) { host.act("cancel", new JsonObject()); return true; }
            return true;
        }
        if (focus != null) {
            if (key == 259) { // backspace
                if ("search".equals(focus)) { if (!search.isEmpty()) { search = search.substring(0, search.length() - 1); searchAt = now; } }
                else if (typed != null && !typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
                return true;
            }
            if (key == 257 || key == 335) { commitTyped(); focus = null; return true; }
            if (key == 256) { typed = null; focus = null; return true; }
        }
        return false;
    }

    public boolean typing() {
        return focus != null;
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
