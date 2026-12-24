package llmarks.client.hud;

import java.util.Random;

// The bounty marker on the right, above the hunger bar (HUD handoff v1, part 5): target + pot in our digit sprites +
// gold M. Lock-on when it appears, still most of the time, random close calls about once a minute (rare: some minutes have none), the pot's digits roll up
// when it rises, and it is shot away in pieces when the bounty ends by timeout or death.
// Plain Java, run by the game and by the preview tool. The server decides the bounty; this only shows it.
public final class BountyHud {
    static final int DIGIT_H = 8, M_W = 8, COMMA_W = 3, DIGIT_W = 7, TEX = 21;
    static final int STEP = 9;
    static final int Y_EASE = 150;

    // Lock-on: ticks come in (ticks_out_4..1), the pot pops with a white frame, the ring flashes, then rest.
    static final int LOCK_TICK_MS = 50;
    static final int POT_AT = 200;
    static final int[] POT_POP_Y = {1, -1, 0};
    static final int LOCK_FLASH_AT = 350, LOCK_FLASH_MS = 100, LOCK_END = 450;

    // Pot rise: ring flash, then the changed digits roll up.
    static final int RISE_FLASH_MS = 100;
    static final int ROLL_AT = 150, ROLL_BASE = 600, ROLL_STAGGER = 150;

    // Close calls
    static final int GAP_MIN = 30000, GAP_MAX = 90000;
    static final float SKIP_MINUTE = 0.4f;
    static final int BEAT_MS = 250;
    // A "watched"
    static final int A_DRIFT = 1000, A_SETTLE = 700, A_FLASH = 100, A_HOLD = 1200, A_LEAVE = 500;
    static final int A_FROM_X = -28, A_DRIFT_TO_X = -8;
    static final int[][] SWAY = {{0, 0}, {0, 0}, {1, 0}, {1, 0}, {1, 1}, {0, 1}, {0, 1}, {0, 0}, {-1, 0}, {-1, 0}, {-1, -1}, {-1, -1},
            {0, -1}, {0, 0}, {0, 0}, {1, 0}, {1, 0}, {1, 1}, {0, 1}, {0, 0}, {-1, 0}, {-1, 0}, {0, 0}, {0, 0}};
    // B "searched"
    static final int[] SEARCH_X = {0, 0, -1, -1, -1, -2, -2, -2, -2, -1, -1, 0, 0, 1, 1, 1, 2, 2, 2, 2, 1, 1, 0, 0, 0, -1, -1, 0, 0, 0};
    static final int B_SEARCH = SEARCH_X.length * 50, B_BUILD = 700, B_FLASH = 100, B_HOLD = 1000;
    static final String[] B_OUT = {"bounty_target_tight", "bounty_target", "bounty_target_ticks_out_1", "bounty_target"};
    static final int B_OUT_MS = 150;

    // Shot away (50 ms frames)
    static final int TRACER_RGB = Anim.rgb(255, 250, 220);
    static final int SHOT_FRAMES = 4 + 14;

    private final Random rnd = new Random();

    private boolean active;
    private long pot;
    private long shownAt = Long.MIN_VALUE;     // lock-on start
    private long riseAt = Long.MIN_VALUE;
    private BalanceHud.Roll roll;
    private long nextCall = Long.MIN_VALUE;
    private long callAt = Long.MIN_VALUE;
    private boolean callA;
    // end
    private long endAt = Long.MIN_VALUE;
    private boolean endShot;                   // shot away (timeout, death); otherwise dissolve
    private boolean endWaitsForRespawn;
    private long endPot;

    private float yFrom = Float.NaN, yTo = Float.NaN;
    private long yMoveAt;

    public void reset() {
        active = false;
        pot = 0;
        shownAt = riseAt = nextCall = callAt = endAt = Long.MIN_VALUE;
        roll = null;
        yFrom = yTo = Float.NaN;
    }

    // From the server: the bounty on this player, or null when there is none. ended = claimed | expired | died | cancelled.
    public void set(Long newPot, String ended, long now) {
        boolean on = newPot != null && newPot > 0 && ended == null;
        if (on && !active) {
            active = true;
            pot = newPot;
            shownAt = now;
            roll = null;
            riseAt = Long.MIN_VALUE;
            endAt = Long.MIN_VALUE;
            callAt = Long.MIN_VALUE;
            nextCall = now + LOCK_END + gap();
            HudSounds.play(HudSounds.BOUNTY_LOCK);
            return;
        }
        if (on) {
            if (newPot != pot) {
                roll = new BalanceHud.Roll(Anim.num(pot), Anim.num(newPot), pot, newPot > pot, now + ROLL_AT, ROLL_BASE, ROLL_STAGGER);
                riseAt = now;
                pot = newPot;
                HudSounds.play(HudSounds.BOUNTY_RISE);
            }
            return;
        }
        if (active) {
            active = false;
            endAt = now;
            endPot = pot;
            endShot = ended == null || !ended.equals("cancelled");
            endWaitsForRespawn = "died".equals(ended) || "claimed".equals(ended);
            HudSounds.play(endShot ? HudSounds.BOUNTY_SHOT : HudSounds.BOUNTY_GONE);
        }
    }

    // Test command: start a close call now.
    public void forceCall(boolean a, long now) {
        if (!active) return;
        callAt = now;
        callA = a;
    }

    // Rare and random (his call): about one close call a minute, and some minutes have none. The first comes 30-90 s
    // after the last; each further minute is skipped with a 40% chance, up to 4 minutes.
    private int gap() {
        int gap = GAP_MIN + rnd.nextInt(GAP_MAX - GAP_MIN + 1);
        for (int i = 0; i < 4 && rnd.nextFloat() < SKIP_MINUTE; i++) gap += 60000;
        return gap;
    }

    private float textTop(HudFrame f, long now) {
        float want = f.rightStackTop() - 11;
        if (Float.isNaN(yTo)) {
            yFrom = yTo = want;
        } else if (want != yTo) {
            yFrom = yFrom + (yTo - yFrom) * Anim.easeOutCubic(Anim.progress(now - yMoveAt, Y_EASE));
            yTo = want;
            yMoveAt = now;
        }
        return yFrom + (yTo - yFrom) * Anim.easeOutCubic(Anim.progress(now - yMoveAt, Y_EASE));
    }

    // Layout right to left: M at right_edge - 7, 3 px gap, digits, 3 px gap, the 11x11 target.
    private static float targetX(float right, String digits) {
        float x = right - 7 - 3 - width(digits) - 3 - 11;
        return x;
    }

    static int width(String s) {
        int w = 0;
        for (char c : s.toCharArray()) w += c == ',' ? COMMA_W : (c == ' ' ? 0 : DIGIT_W);
        return w;
    }

    public void render(HudCanvas c, HudFrame f, long now) {
        float top = Math.round(textTop(f, now));
        if (!f.hasStatusRows) return;
        float right = f.hotbarX + 181;
        if (endAt != Long.MIN_VALUE) {
            // A bounty ended by your death plays once you're back (the death screen would hide it).
            if (endWaitsForRespawn && !f.playerAlive) {
                endAt = now;
                return;
            }
            endWaitsForRespawn = false;
            long t = now - endAt;
            if (endShot) drawShot(c, f, right, top, t);
            else drawDissolve(c, right, top, t);
            if (t > SHOT_FRAMES * 50L + 100) endAt = Long.MIN_VALUE;
            return;
        }
        if (!active) return;
        long t = now - shownAt;

        // Pot
        String digits = Anim.num(pot);
        if (roll != null && now >= roll.end()) roll = null;
        String layoutDigits = roll != null ? rollLayout(roll) : digits;
        float tx = targetX(right, layoutDigits);
        float potX = tx + 11 + 3;
        float mX = right - 7;
        if (t >= POT_AT) {
            int frame = (int) ((t - POT_AT) / 50);
            float py = top + (frame < POT_POP_Y.length ? POT_POP_Y[frame] : 0);
            if (frame == 0) {
                drawPotWhite(c, potX, py, digits, mX);
            } else {
                drawPot(c, potX, py, now);
                c.sprite("bounty_digit_m", mX, py, 0, 0, M_W, DIGIT_H, M_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
            }
        }

        // Target
        float sx = tx - 5, sy = top - 7;
        if (t < LOCK_END) {
            String tex;
            float a = 1f;
            if (t < 4 * LOCK_TICK_MS) {
                tex = "bounty_target_ticks_out_" + (4 - (int) (t / LOCK_TICK_MS));
                a = 0.4f + 0.6f * Anim.progress(t, 4 * LOCK_TICK_MS);
            } else if (t >= LOCK_FLASH_AT && t < LOCK_FLASH_AT + LOCK_FLASH_MS) {
                tex = "bounty_target_flash";
            } else {
                tex = "bounty_target";
            }
            target(c, tex, sx, sy, a);
            return;
        }
        if (riseAt != Long.MIN_VALUE && now - riseAt < RISE_FLASH_MS) {
            target(c, "bounty_target_flash", sx, sy, 1f);
            return;
        }
        // Close calls
        if (callAt == Long.MIN_VALUE && now >= nextCall) {
            callAt = now;
            callA = rnd.nextBoolean();
            HudSounds.play(callA ? HudSounds.BOUNTY_WATCHED : HudSounds.BOUNTY_SEARCHED);
        }
        if (callAt != Long.MIN_VALUE) {
            long ct = now - callAt;
            boolean done = callA ? drawWatched(c, sx, sy, ct) : drawSearched(c, sx, sy, ct);
            if (!done) return;
            callAt = Long.MIN_VALUE;
            nextCall = now + gap();
        }
        target(c, "bounty_target", sx, sy, 1f);
    }

    private static void target(HudCanvas c, String tex, float x, float y, float a) {
        c.sprite(tex, x, y, 0, 0, TEX, TEX, TEX, TEX, 1f, a, 0xFFFFFF);
    }

    private static String beat(String base, long t) {
        return (t / BEAT_MS) % 2 == 1 ? base + "_beat" : base;
    }

    // A "watched": a faint reticle drifts in from the left, settles as its arms tighten, locks with a white flash,
    // holds with an uneven 1 px hand sway, then slides away up-left and fades. Returns true when finished.
    private boolean drawWatched(HudCanvas c, float sx, float sy, long t) {
        float cx = sx + 10 - 5, cy = sy + 10 - 5; // reticle top left when centred on the target (both centres at 5 / 10)
        long t1 = A_DRIFT, t2 = t1 + A_SETTLE, t3 = t2 + A_FLASH, t4 = t3 + A_HOLD, t5 = t4 + A_LEAVE;
        if (t >= t5) return true;
        String tgt;
        String ret;
        float rx, ry = cy, ra;
        if (t < t1) {
            tgt = "bounty_target";
            ret = "reticle_wide";
            rx = cx + Math.round(A_FROM_X + (A_DRIFT_TO_X - A_FROM_X) * Anim.easeOutCubic(Anim.progress(t, A_DRIFT)));
            ra = 150 / 255f * Anim.progress(t, 250);
        } else if (t < t2) {
            float p = Anim.progress(t - t1, A_SETTLE);
            tgt = p < 0.5f ? "bounty_target" : "bounty_target_tight";
            ret = p < 0.5f ? "reticle_wide" : "reticle_tight";
            rx = cx + Math.round(A_DRIFT_TO_X * (1 - Anim.easeOutCubic(p)));
            ra = (150 + 60 * p) / 255f;
        } else if (t < t3) {
            target(c, "bounty_target_flash_tight", sx, sy, 1f);
            PixelArt.draw(c, "reticle_tight", 11, 11, cx, cy, (px, py, a) -> 0xFFFFFFFF);
            return false;
        } else if (t < t4) {
            int k = (int) ((t - t3) / 50) % SWAY.length;
            tgt = beat("bounty_target_locked", t - t3);
            ret = "reticle_tight";
            rx = cx + SWAY[k][0];
            ry = cy + SWAY[k][1];
            ra = 210 / 255f;
        } else {
            int k = (int) ((t - t4) / 50) + 1;
            tgt = "bounty_target";
            ret = "reticle_tight";
            rx = cx - 3 * k;
            ry = cy - 2 * k;
            ra = 210 / 255f * (1 - Anim.progress(t - t4, A_LEAVE));
        }
        target(c, tgt, sx, sy, 1f);
        c.sprite(ret, rx, ry, 0, 0, 11, 11, 11, 11, 1f, ra, 0xFFFFFF);
        return false;
    }

    // B "searched": the target drifts as if searched for, the lock builds (ticks creep in, ring warms), flashes,
    // holds locked with a slow sway, then the ticks ease out. Returns true when finished.
    private boolean drawSearched(HudCanvas c, float sx, float sy, long t) {
        long t1 = B_SEARCH, t2 = t1 + B_BUILD, t3 = t2 + B_FLASH, t4 = t3 + B_HOLD, t5 = t4 + (long) B_OUT.length * B_OUT_MS;
        if (t >= t5) return true;
        if (t < t1) {
            target(c, "bounty_target", sx + SEARCH_X[(int) (t / 50)], sy, 1f);
        } else if (t < t2) {
            float p = Anim.progress(t - t1, B_BUILD);
            int k = (int) ((t - t1) / 50) % SWAY.length;
            float dx = SWAY[k][0] * (k % 3 == 0 ? 1 : 0), dy = 0; // small sway while the lock builds
            if (p < 0.5f) {
                target(c, "bounty_target", sx + dx, sy + dy, 1f);
            } else {
                // ticks in; the ring warms toward the locked colour
                target(c, "bounty_target_tight", sx + dx, sy + dy, 1f);
                target(c, "bounty_target_locked", sx + dx, sy + dy, (p - 0.5f) / 0.5f);
            }
        } else if (t < t3) {
            target(c, "bounty_target_flash_tight", sx, sy, 1f);
        } else if (t < t4) {
            int k = (int) ((t - t3) / 100) % SWAY.length; // slower sway, like a person aiming
            target(c, beat("bounty_target_locked", t - t3), sx + SWAY[k][0], sy + SWAY[k][1], 1f);
        } else {
            target(c, B_OUT[(int) ((t - t4) / B_OUT_MS)], sx, sy, 1f);
        }
        return false;
    }

    // Pot digits: plain, or reels while a rise rolls.
    private void drawPot(HudCanvas c, float x, float y, long now) {
        BalanceHud.Roll r = roll;
        if (r == null) {
            drawDigits(c, Anim.num(pot), x, y);
            return;
        }
        long rt = now - r.start;
        int dir = r.up ? -1 : 1;
        float cx = x;
        c.clip((int) x - 1, (int) y - 1, (int) x + width(rollLayout(r)) + 1, (int) y + DIGIT_H + 1);
        for (BalanceHud.Col col : r.cols) {
            if (col.reel == null) {
                digit(c, col.fixed, cx, y);
                cx += col.fixed == ',' ? COMMA_W : (col.fixed == ' ' ? 0 : DIGIT_W);
                continue;
            }
            if (rt < 0) digit(c, col.reel[0], cx, y);
            else if (rt >= col.dur) digit(c, col.finalSym, cx, y + (rt - col.dur < BalanceHud.BOUNCE_MS / 2 ? dir : 0));
            else {
                float pos = Anim.easeOutCubic(Anim.progress(rt, col.dur)) * (col.reel.length - 1);
                int k = Math.min((int) pos, col.reel.length - 2);
                float off = Math.round(dir * (pos - k) * STEP);
                digit(c, col.reel[k], cx, y + off);
                digit(c, col.reel[k + 1], cx, y + off - dir * STEP);
            }
            cx += DIGIT_W;
        }
        c.endClip();
    }

    // The layout string while rolling: every reel column takes a digit's width.
    private static String rollLayout(BalanceHud.Roll r) {
        StringBuilder b = new StringBuilder();
        for (BalanceHud.Col col : r.cols) b.append(col.reel == null ? col.fixed : '0');
        return b.toString();
    }

    private static void drawDigits(HudCanvas c, String s, float x, float y) {
        for (char ch : s.toCharArray()) {
            digit(c, ch, x, y);
            x += ch == ',' ? COMMA_W : DIGIT_W;
        }
    }

    private static void digit(HudCanvas c, char ch, float x, float y) {
        if (ch == ',') c.sprite("bounty_digit_comma", x, y, 0, 0, COMMA_W, DIGIT_H, COMMA_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
        else if (ch >= '0' && ch <= '9')
            c.sprite("bounty_digit_" + ch, x, y, 0, 0, DIGIT_W, DIGIT_H, DIGIT_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
    }

    private static String digitTex(char ch) {
        return ch == ',' ? "bounty_digit_comma" : "bounty_digit_" + ch;
    }

    private static void drawPotWhite(HudCanvas c, float x, float y, String s, float mX) {
        for (char ch : s.toCharArray()) {
            int w = ch == ',' ? COMMA_W : DIGIT_W;
            PixelArt.draw(c, digitTex(ch), w, DIGIT_H, x, y, (px, py, a) -> PixelArt.whiten(a));
            x += w;
        }
        PixelArt.draw(c, "bounty_digit_m", M_W, DIGIT_H, mX, y, (px, py, a) -> PixelArt.whiten(a));
    }

    // ---- end ----

    private void drawDissolve(HudCanvas c, float right, float top, long t) {
        int k = (int) (t / 50);
        String s = Anim.num(endPot);
        float tx = targetX(right, s);
        PixelArt.dissolve(c, "bounty_target", TEX, 0, 0, TEX, TEX, tx - 5, top - 7, k, 1f, 0, 0);
        float x = tx + 14;
        for (char ch : s.toCharArray()) {
            int w = ch == ',' ? COMMA_W : DIGIT_W;
            PixelArt.dissolve(c, digitTex(ch), w, 0, 0, w, DIGIT_H, x, top, k, 1f, (int) (x - tx), 0);
            x += w;
        }
        PixelArt.dissolve(c, "bounty_digit_m", M_W, 0, 0, M_W, DIGIT_H, right - 7, top, k, 1f, (int) (right - 7 - tx), 0);
    }

    // Tracer from the left screen edge, white hit flash, then every pixel of the target and the pot flies off with
    // gravity and fades over 14 frames (mod-notes formulas, in 50 ms frames; positions run on real time).
    private void drawShot(HudCanvas c, HudFrame f, float right, float top, long t) {
        String s = Anim.num(endPot);
        float tx = targetX(right, s);
        float sx = tx - 5, sy = top - 7;
        float cx = sx + 10, cy = sy + 10; // target centre pixel
        int frame = (int) (t / 50);
        if (frame < 2) {
            int a = frame == 0 ? 200 : 120;
            int argb = (a << 24) | TRACER_RGB;
            c.beginPixels(0, cy);
            int len = Math.round(cx);
            for (int x = 0; x < len; x++) c.pixel(x, 0, argb);
            c.endPixels();
            target(c, "bounty_target", sx, sy, 1f);
            drawDigits(c, s, tx + 14, top);
            c.sprite("bounty_digit_m", right - 7, top, 0, 0, M_W, DIGIT_H, M_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
            return;
        }
        if (frame < 4) {
            target(c, "bounty_target_flash", sx, sy, 1f);
            c.beginPixels(cx, cy);
            for (int i = 0; i < 8; i++) {
                double ang = i * Math.PI / 4 + 0.2;
                int r = 4 + (i * 5) % 3;
                c.pixel((int) Math.round(Math.cos(ang) * r), (int) Math.round(Math.sin(ang) * r), 0xFFFFFFFF);
            }
            c.endPixels();
            drawDigits(c, s, tx + 14, top);
            c.sprite("bounty_digit_m", right - 7, top, 0, 0, M_W, DIGIT_H, M_W, DIGIT_H, 1f, 1f, 0xFFFFFF);
            return;
        }
        float fr = (t - 200) / 50f;
        if (fr >= 14) return;
        float alpha = 1 - fr / 14f;
        // Target pieces
        int[] tp = c.pixels("bounty_target");
        if (tp != null) {
            for (int y = 0; y < TEX; y++)
                for (int x = 0; x < TEX; x++) {
                    int p = tp[y * TEX + x];
                    if ((p >>> 24) == 0) continue;
                    float vx = (x - 10) * 0.55f + 0.6f, vy = (y - 10) * 0.45f - 1.2f;
                    piece(c, sx + x + vx * fr, sy + y + vy * fr + 0.5f * 0.18f * fr * fr, p, alpha);
                }
        }
        // Pot pieces (digits and M)
        float x0 = tx + 14;
        StringBuilder all = new StringBuilder(s).append('M');
        float px = x0;
        for (int i = 0; i < all.length(); i++) {
            char ch = all.charAt(i);
            String tex = ch == 'M' ? "bounty_digit_m" : digitTex(ch);
            int w = ch == 'M' ? M_W : (ch == ',' ? COMMA_W : DIGIT_W);
            float bx = ch == 'M' ? right - 7 : px;
            int[] pp = c.pixels(tex);
            if (pp != null) {
                for (int y = 0; y < DIGIT_H; y++)
                    for (int x = 0; x < w; x++) {
                        int p = pp[y * w + x];
                        if ((p >>> 24) == 0) continue;
                        float spread = ((hash(i * 131 + y * 17 + x) & 255) / 255f - 0.5f) * 0.5f;
                        float vx = 0.35f + spread, vy = -0.6f + spread * 0.6f;
                        piece(c, bx + x + vx * fr, top + y + vy * fr + 0.5f * 0.16f * fr * fr, p, alpha);
                    }
            }
            if (ch != 'M') px += w;
        }
    }

    private static void piece(HudCanvas c, float x, float y, int argb, float alpha) {
        c.beginPixels(Math.round(x), Math.round(y));
        c.pixel(0, 0, PixelArt.alpha(argb, alpha));
        c.endPixels();
    }

    private static int hash(int v) {
        v ^= v >>> 16;
        v *= 0x7feb352d;
        v ^= v >>> 15;
        v *= 0x846ca68b;
        v ^= v >>> 16;
        return v;
    }
}
