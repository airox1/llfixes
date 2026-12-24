package llmarks.client.hud;

// Draws one Marks toast (HUD handoff v1, parts 6-8) at (0, 0) on the canvas: the dark panel with an icon, a title in
// the kind's colour and a white message; the bounty toast with the target locking on; the copper streak toast.
// sinceLanded = ms since it landed, -1 while it slides in. Plain Java.
public final class ToastArt {
    public static final int W = 160, H = 32;
    static final int TEXT_X = 30, TEXT_MAX = W - TEXT_X - 4;

    // Colours and shadows from layout.json (drawn exactly, not MC's colour/4 shadow).
    static final int MARKS_IN = Anim.rgb(255, 255, 85), MARKS_IN_SH = Anim.rgb(63, 63, 21);
    static final int WARNING = Anim.rgb(255, 85, 85), WARNING_SH = Anim.rgb(63, 21, 21);
    static final int INFO = Anim.rgb(200, 200, 210), INFO_SH = Anim.rgb(50, 50, 54);
    static final int STREAK = Anim.rgb(255, 200, 90), STREAK_SH = Anim.rgb(63, 40, 12);
    static final int WHITE = 0xFFFFFF;
    static final int EMBER = Anim.rgb(255, 170, 60);

    // Bounty lock-on after landing: ticks slide in, ring flashes, then the small target at rest.
    static final String[] LOCK = {"bounty_target_ticks_out_4", "bounty_target_ticks_out_3", "bounty_target_ticks_out_2",
            "bounty_target_ticks_out_1", "bounty_target", "bounty_target_flash"};
    static final int LOCK_STEP = 80;

    // Streak toast timeline after landing
    static final int FLARE_STEP = 100;                 // ignite_0..2, then flicker A B A C
    static final int PIPS_AT = 200, PIP_STEP = 60;
    static final int FLICKER_MS = 150;
    static final int[][] EMBERS = {{9, 2, 0}, {13, 4, 150}, {11, 1, 320}}; // {x, y, start} in toast px, ms after landing

    private ToastArt() {}

    public static void render(HudCanvas c, ToastData d, long sinceLanded) {
        switch (d.kind) {
            case "streak" -> streak(c, d, sinceLanded);
            case "bounty" -> normal(c, d, sinceLanded, true);
            default -> normal(c, d, sinceLanded, false);
        }
    }

    private static void normal(HudCanvas c, ToastData d, long t, boolean bounty) {
        c.sprite("toast_dark", 0, 0, 0, 0, W, H, W, H, 1f, 1f, WHITE);
        int col, sh;
        switch (bounty ? "warning" : d.kind) {
            case "marks_in" -> { col = MARKS_IN; sh = MARKS_IN_SH; }
            case "warning" -> { col = WARNING; sh = WARNING_SH; }
            default -> { col = INFO; sh = INFO_SH; }
        }
        String title = d.title.isEmpty() && bounty ? "Bounty on your head!" : d.title;
        c.text(fit(c, title), TEXT_X, 7, 0xFF000000 | col, 0xFF000000 | sh);
        c.text(fit(c, d.text), TEXT_X, 18, 0xFFFFFFFF);
        if (bounty || "target".equals(d.icon)) {
            target(c, t);
        } else if ("coin".equals(d.icon) || d.icon == null) {
            coin(c, t);
        } else if ("flame".equals(d.icon)) {
            c.sprite("streak_flame_a", 12, 10, 0, 0, 9, 12, 9, 12, 1f, 1f, WHITE);
        } else {
            String id = d.item != null && "item_from_sale".equals(d.icon) ? d.item : d.icon;
            if (!c.item(id, d.count, 8, 8)) {
                if (!c.item("minecraft:book", 1, 8, 8)) coin(c, t);
            }
        }
    }

    // The Marks coin; it shimmers once after landing.
    private static void coin(HudCanvas c, long t) {
        if (t >= 0 && t < 16 * 50) {
            c.sprite("marks_coin_shimmer", 7, 7, 0, (int) (t / 50) * 17, 17, 17, 17, 272, 1f, 1f, WHITE);
        } else {
            c.sprite("marks_coin_static", 7, 7, 0, 0, 17, 17, 17, 17, 1f, 1f, WHITE);
        }
    }

    private static void target(HudCanvas c, long t) {
        if (t < 0) {
            c.sprite(LOCK[0], 4, 4, 0, 0, 21, 21, 21, 21, 1f, 0.5f, WHITE);
            return;
        }
        int k = (int) (t / LOCK_STEP);
        if (k < LOCK.length) c.sprite(LOCK[k], 4, 4, 0, 0, 21, 21, 21, 21, 1f, 1f, WHITE);
        else c.sprite("toast_bounty_target", 9, 9, 0, 0, 13, 13, 13, 13, 1f, 1f, WHITE);
    }

    private static void streak(HudCanvas c, ToastData d, long t) {
        c.sprite("toast_streak", 0, 0, 0, 0, W, H, W, H, 1f, 1f, WHITE);
        // Flame at 2x (one of the two fixed-size draws in mod-notes): an ember while sliding in, flares, then flickers.
        String flame;
        if (t < 0) flame = "streak_ignite_0";
        else if (t < 3 * FLARE_STEP) flame = "streak_ignite_" + (int) (t / FLARE_STEP);
        else flame = "streak_flame_" + "abac".charAt((int) ((t - 3 * FLARE_STEP) / FLICKER_MS) % 4);
        c.sprite(flame, 6, 4, 0, 0, 9, 12, 9, 12, 2f, 1f, WHITE);
        // Embers drift up from the flame after it flares.
        if (t >= 0) {
            for (int[] e : EMBERS) {
                long te = t - e[2];
                if (te < 0 || te >= 600) continue;
                float p = te / 600f;
                c.sprite("puff_0", e[0] + Math.round(p * 2), e[1] + 6 - Math.round(p * 7), 0, 0, 1, 1, 1, 1, 1f, 1 - p, EMBER);
            }
        }
        c.text(fit(c, d.title.isEmpty() ? "Login streak" : d.title), TEXT_X, 6, 0xFF000000 | STREAK, 0xFF000000 | STREAK_SH);
        String msg = !d.text.isEmpty() ? d.text : (d.reward > 0 ? "+" + Anim.num(d.reward) + " M" : "");
        c.text(fit(c, msg), TEXT_X, 18, 0xFFFFFFFF);
        // Week bar: pips light one by one up to weekPos.
        int lit = t < PIPS_AT ? 0 : Math.min(d.weekPos, (int) ((t - PIPS_AT) / PIP_STEP) + 1);
        for (int i = 0; i < 7; i++) {
            String pip = i < lit ? "toast_streak_pip_on" : "toast_streak_pip_off";
            c.sprite(pip, 111 + 6 * i, 18, 0, 0, 5, 6, 5, 6, 1f, 1f, WHITE);
        }
        // DAY n, right-aligned to x 152 at y 5; pops with one white frame after the pips.
        long dayAt = PIPS_AT + (long) Math.max(1, d.weekPos) * PIP_STEP + 100;
        if (t < dayAt || d.day <= 0) return;
        String n = Integer.toString(d.day);
        int width = 28 + n.length() * 7;
        float x = 152 - width;
        int frame = (int) ((t - dayAt) / 50);
        float y = 5 + (frame == 0 ? 1 : frame == 1 ? -1 : 0);
        PixelArt.Mapper m = frame == 0 ? (px, py, a) -> PixelArt.whiten(a) : (px, py, a) -> a;
        PixelArt.draw(c, "streak_day", 22, 8, x, y, m);
        for (int i = 0; i < n.length(); i++)
            PixelArt.draw(c, "streak_digit_" + n.charAt(i), 7, 8, x + 28 + i * 7, y, m);
    }

    // A 32 px toast can't wrap, so a line that doesn't fit ends in "...".
    static String fit(HudCanvas c, String s) {
        if (s == null) return "";
        if (c.width(s) <= TEXT_MAX) return s;
        String dots = "...";
        int end = s.length();
        while (end > 0 && c.width(s.substring(0, end) + dots) > TEXT_MAX) end--;
        return s.substring(0, end).stripTrailing() + dots;
    }
}
