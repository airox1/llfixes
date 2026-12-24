package llmarks.client.hud;

// The left status slot above the hearts: the AFK marker and the login streak (HUD handoff v1, parts 3 and 4).
// They share one slot and never show together: whichever is showing finishes first, then the other plays.
// Plain Java, run by the game and by the preview tool. The server decides AFK and the streak; this only shows them.
public final class StatusLeftHud {
    // AFK
    static final int AFK_FADE_IN = 400;
    static final int AFK_RISE = 2;
    static final int AFK_IDLE_FROM = 500; // the small z starts after the fade-in
    static final int AFK_LOOP = 2000;
    static final int AFK_TEXT_W = 23, AFK_TEXT_H = 8;
    static final int WAKE_TINT = Anim.rgb(236, 236, 244);
    // Puff spots for the wake: {centre x, centre y, start ms} relative to the AFK text's top left.
    static final int[][] WAKE_PUFFS = {{12, -2, 50}, {3, 1, 150}, {35, 0, 250}};

    // Streak
    static final int IGNITE_MS = 100;       // streak_ignite_0..2, then the flicker
    static final int DAY_AT = 300;          // DAY + number pop in with one white frame
    static final int[] DAY_POP_Y = {1, -1, 0};
    static final int ROLL_AT = 550;
    static final int ROLL_BASE = 600, ROLL_STAGGER = 150;
    static final int FLICKER_MS = 150;      // A B A C
    static final int BURN_AT = 5000;        // show_ms 5000: then the flame burns down and the rest dissolves
    static final int DISSOLVE_AT = 5100;
    static final int STREAK_TOTAL = DISSOLVE_AT + Anim.DISSOLVE_MS;
    static final int SMOKE_TINT = Anim.rgb(150, 150, 158);
    static final int[][] SMOKE_PUFFS = {{4, 1, 150}, {3, 4, 350}, {5, -1, 500}}; // relative to the flame's top left, ms after BURN_AT
    static final int DAY_W = 22, DIGIT_W = 7, DIGIT_H = 8, FLAME_W = 9, FLAME_H = 12;
    static final int STEP = 9;
    static final int Y_EASE = 150; // the slot eases when rows come and go (armor, absorption hearts)

    // Server state
    private boolean afk;
    private long afkSince = Long.MIN_VALUE;     // shown from (set when the slot is free)
    private long wakeAt = Long.MIN_VALUE;       // dissolve start
    private float wakeFadeAlpha = 1f;
    private long wakeLoopT;
    private int streakFrom = -1, streakTo = -1; // a queued or playing streak show
    private long streakAt = Long.MIN_VALUE;
    private boolean streakQueued;
    private BalanceHud.Roll streakRoll;
    private boolean shownThisLogin;

    private float yFrom = Float.NaN, yTo = Float.NaN;
    private long yMoveAt;

    public void reset() {
        afk = false;
        afkSince = wakeAt = streakAt = Long.MIN_VALUE;
        streakFrom = streakTo = -1;
        streakQueued = false;
        streakRoll = null;
        shownThisLogin = false;
        yFrom = yTo = Float.NaN;
    }

    public void setAfk(boolean on, long now) {
        if (on == afk) return;
        afk = on;
        if (!on && afkSince != Long.MIN_VALUE && now >= afkSince) {
            wakeAt = now; // dissolve what is showing
            wakeLoopT = now - afkSince;
            wakeFadeAlpha = Anim.progress(now - afkSince, AFK_FADE_IN);
            HudSounds.play(HudSounds.AFK_WAKE);
        }
        afkSince = Long.MIN_VALUE;
    }

    // The streak from the server. earnedNow = the day just paid (after 10 active minutes): roll prevDay -> day.
    // Otherwise the first time a streak arrives after login it shows the current day with no roll.
    public void setStreak(int day, int prevDay, boolean earnedNow, long now) {
        if (earnedNow) {
            queueStreak(prevDay < 0 ? day : prevDay, day, now);
        } else if (!shownThisLogin && day > 0) {
            queueStreak(day, day, now);
        }
        shownThisLogin = true;
    }

    private void queueStreak(int from, int to, long now) {
        streakFrom = from;
        streakTo = to;
        streakQueued = true;
        streakAt = Long.MIN_VALUE;
    }

    private boolean streakPlaying(long now) {
        return streakAt != Long.MIN_VALUE && now < streakAt + STREAK_TOTAL;
    }

    private boolean wakePlaying(long now) {
        return wakeAt != Long.MIN_VALUE && now < wakeAt + Math.max(Anim.DISSOLVE_MS, Puffs.end(WAKE_PUFFS));
    }

    private float textTop(HudFrame f, long now) {
        float want = f.leftStackTop() - 11;
        if (Float.isNaN(yTo)) {
            yFrom = yTo = want;
        } else if (want != yTo) {
            yFrom = currentY(now);
            yTo = want;
            yMoveAt = now;
        }
        return currentY(now);
    }

    private float currentY(long now) {
        return yFrom + (yTo - yFrom) * Anim.easeOutCubic(Anim.progress(now - yMoveAt, Y_EASE));
    }

    public void render(HudCanvas c, HudFrame f, long now) {
        float top = Math.round(textTop(f, now)); // pixel art moves in whole GUI pixels
        if (!f.hasStatusRows) return;
        float x = f.hotbarX;

        // Slot order: a wake dissolve or a playing streak finishes first; then a queued streak; then AFK.
        if (wakePlaying(now)) {
            drawWake(c, x, top, now - wakeAt);
            return;
        }
        if (streakPlaying(now)) {
            drawStreak(c, x, top, now - streakAt);
            return;
        }
        if (streakQueued && !(afk && afkSince != Long.MIN_VALUE)) {
            streakQueued = false;
            streakAt = now;
            boolean up = streakTo >= streakFrom;
            streakRoll = streakFrom == streakTo ? null
                    : new BalanceHud.Roll(Integer.toString(streakFrom), Integer.toString(streakTo), streakFrom, up, now + ROLL_AT, ROLL_BASE, ROLL_STAGGER);
            HudSounds.play(HudSounds.STREAK_IGNITE);
            drawStreak(c, x, top, 0);
            return;
        }
        if (afk) {
            if (afkSince == Long.MIN_VALUE) {
                afkSince = now;
                HudSounds.play(HudSounds.AFK_ON);
            }
            drawAfk(c, x, top, now - afkSince, 1f);
        }
    }

    // ---- AFK ----

    private void drawAfk(HudCanvas c, float x, float top, long t, float alphaMul) {
        float p = Anim.progress(t, AFK_FADE_IN);
        float a = p * alphaMul;
        float y = top + Math.round(AFK_RISE * (1 - Anim.easeOutCubic(p)));
        c.sprite("afk_text", x, y, 0, 0, AFK_TEXT_W, AFK_TEXT_H, AFK_TEXT_W, AFK_TEXT_H, 1f, a, 0xFFFFFF);
        float zx = x + AFK_TEXT_W + 3, zy = y + 2;
        // Big z breathes: dim underneath, bright on top fading in and out over the 2 s loop.
        float loop = ((t % AFK_LOOP) + AFK_LOOP) % AFK_LOOP / (float) AFK_LOOP;
        float bright = 0.5f + 0.5f * (float) Math.cos(loop * Math.PI * 2);
        c.sprite("afk_z_big_dim", zx, zy, 0, 0, 7, 6, 7, 6, 1f, a, 0xFFFFFF);
        c.sprite("afk_z_big_bright", zx, zy, 0, 0, 7, 6, 7, 6, 1f, a * bright, 0xFFFFFF);
        if (t >= AFK_IDLE_FROM) {
            float q = ((t - AFK_IDLE_FROM) % AFK_LOOP) / (float) AFK_LOOP;
            float sa = q < 0.2f ? q / 0.2f : (q > 0.7f ? (1 - q) / 0.3f : 1f);
            float sx = Math.round(zx + 7 + 2 * q), sy = Math.round(top + 0 - 5 * q);
            c.sprite("afk_z_small", sx, sy, 0, 0, 5, 5, 5, 5, 1f, a * sa, 0xFFFFFF);
        }
    }

    private void drawWake(HudCanvas c, float x, float top, long t) {
        int k = (int) (t / 50);
        float a = wakeFadeAlpha;
        PixelArt.dissolve(c, "afk_text", AFK_TEXT_W, 0, 0, AFK_TEXT_W, AFK_TEXT_H, x, top, k, a, 0, 0);
        float zx = x + AFK_TEXT_W + 3;
        PixelArt.dissolve(c, "afk_z_big_bright", 7, 0, 0, 7, 6, zx, top + 2, k, a, AFK_TEXT_W + 3, 2);
        Puffs.draw(c, x, top, WAKE_PUFFS, t, WAKE_TINT, 1f);
    }

    // ---- Streak ----

    private void drawStreak(HudCanvas c, float x, float top, long t) {
        float flameY = top - 4;
        // Flame: ignite stages, flicker A B A C, then burn down (ignite stages backwards) and go out.
        String flame = null;
        float flameA = 1f;
        if (t < DAY_AT) flame = "streak_ignite_" + Math.min(2, (int) (t / IGNITE_MS));
        else if (t < BURN_AT) flame = "streak_flame_" + "abac".charAt((int) ((t - DAY_AT) / FLICKER_MS) % 4);
        else if (t < BURN_AT + 2 * IGNITE_MS) flame = "streak_ignite_" + (2 - (int) ((t - BURN_AT) / IGNITE_MS));
        else if (t < BURN_AT + 600) {
            flame = "streak_ignite_0";
            flameA = 1 - Anim.progress(t - BURN_AT - 400, 200);
        }
        if (flame != null) c.sprite(flame, x, flameY, 0, 0, FLAME_W, FLAME_H, FLAME_W, FLAME_H, 1f, flameA, 0xFFFFFF);
        if (t >= BURN_AT) Puffs.draw(c, x, flameY, SMOKE_PUFFS, t - BURN_AT, SMOKE_TINT, 1f);

        if (t < DAY_AT) return;
        float dayX = x + 11;
        float digitsX = dayX + 24 + 4;
        if (t >= DISSOLVE_AT) {
            int k = (int) ((t - DISSOLVE_AT) / 50);
            PixelArt.dissolve(c, "streak_day", DAY_W, 0, 0, DAY_W, DIGIT_H, dayX, top, k, 1f, 0, 0);
            String s = Integer.toString(streakTo);
            for (int i = 0; i < s.length(); i++) {
                int ox = (int) (digitsX - dayX) + i * DIGIT_W;
                PixelArt.dissolve(c, "streak_digit_" + s.charAt(i), DIGIT_W, 0, 0, DIGIT_W, DIGIT_H, digitsX + i * DIGIT_W, top, k, 1f, ox, 0);
            }
            return;
        }
        int frame = (int) ((t - DAY_AT) / 50);
        float y = top + (frame < DAY_POP_Y.length ? DAY_POP_Y[frame] : 0);
        boolean white = frame == 0;
        if (white) {
            PixelArt.draw(c, "streak_day", DAY_W, DIGIT_H, dayX, y, (px, py, a) -> PixelArt.whiten(a));
            String s = startDigits();
            for (int i = 0; i < s.length(); i++)
                if (s.charAt(i) >= '0' && s.charAt(i) <= '9')
                    PixelArt.draw(c, "streak_digit_" + s.charAt(i), DIGIT_W, DIGIT_H, digitsX + i * DIGIT_W, y, (px, py, a) -> PixelArt.whiten(a));
            return;
        }
        c.sprite("streak_day", dayX, y, 0, 0, DAY_W, DIGIT_H, DAY_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
        drawDigits(c, digitsX, y, t);
    }

    private void drawDigits(HudCanvas c, float x, float y, long t) {
        BalanceHud.Roll r = streakRoll;
        long now = streakAt + t;
        if (r == null || now >= r.spinEnd() + BalanceHud.BOUNCE_MS) {
            String s = Integer.toString(streakTo);
            for (int i = 0; i < s.length(); i++) digit(c, s.charAt(i), x + i * DIGIT_W, y);
            return;
        }
        long rt = now - r.start;
        int dir = r.up ? -1 : 1;
        // Columns are right-aligned to the longer of the two numbers and laid out from x.
        c.clip((int) x - 1, (int) y - 1, (int) x + r.cols.size() * DIGIT_W + 1, (int) y + DIGIT_H + 1);
        for (int i = 0; i < r.cols.size(); i++) {
            BalanceHud.Col col = r.cols.get(i);
            float cx = x + i * DIGIT_W;
            if (col.reel == null) {
                digit(c, col.fixed, cx, y);
            } else if (rt < 0) {
                digit(c, col.reel[0], cx, y);
            } else if (rt >= col.dur) {
                digit(c, col.finalSym, cx, y + (rt - col.dur < BalanceHud.BOUNCE_MS / 2 ? dir : 0));
            } else {
                float pos = Anim.easeOutCubic(Anim.progress(rt, col.dur)) * (col.reel.length - 1);
                int k = Math.min((int) pos, col.reel.length - 2);
                float fr = pos - k;
                float off = Math.round(dir * fr * STEP);
                digit(c, col.reel[k], cx, y + off);
                digit(c, col.reel[k + 1], cx, y + off - dir * STEP);
            }
        }
        c.endClip();
    }

    // The number as it shows before the roll (column layout when a roll is coming).
    private String startDigits() {
        if (streakRoll == null) return Integer.toString(streakTo);
        StringBuilder b = new StringBuilder();
        for (BalanceHud.Col col : streakRoll.cols) b.append(col.reel == null ? col.fixed : col.reel[0]);
        return b.toString();
    }

    private static void digit(HudCanvas c, char ch, float x, float y) {
        if (ch < '0' || ch > '9') return;
        c.sprite("streak_digit_" + ch, x, y, 0, 0, DIGIT_W, DIGIT_H, DIGIT_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
    }
}
