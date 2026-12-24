package llmarks.client.hud;

import java.util.ArrayList;
import java.util.List;

// The Marks balance left of the hotbar, its +/- flash and the slot-reel digit roll (HUD handoff v1, parts 1 and 2).
// Plain Java: it only knows the time, the frame and a canvas, so the preview tool can run the same code as the game.
// The server decides the balance; this only shows what arrives.
public final class BalanceHud {
    // Colours from layout.json. MC's own text shadow (colour / 4) gives exactly the shadows in the spec.
    static final int WHITE = 0xFFFFFF;
    static final int GAIN = Anim.rgb(85, 255, 85);
    static final int LOSS = Anim.rgb(255, 85, 85);
    static final int GOLD = Anim.rgb(255, 170, 0); // the "M" at GUI scale 1 (MC gold)

    // Balance visibility
    static final int FADE_IN = 150;
    static final int FADE_OUT = 250;
    static final int SHOW_AFTER_CHANGE = 4000; // "fades after ~4 s"
    static final int SHOW_AFTER_FLASH = 500;
    static final int START_DELAY_WHEN_HIDDEN = 100; // the balance fades in first, then the flash pops (as in the GIF)
    static final int MOVE_MS = 120; // the row eases sideways when the off-hand slot comes or goes

    // Flash
    static final int MERGE_WINDOW = 1500; // changes this close to the last one add up into one flash
    static final int POP_FRAME = 50;
    static final int[] POP_Y = {3, 1, -1}; // one white frame low, then up with 1 px overshoot, then settles at 0
    static final int RISE_FROM = 150;
    static final int RISE_MS = 2000;
    static final float RISE_PX = 4;
    static final int FADE_FROM = 1900;
    static final int FLASH_TOTAL = 2300;
    static final int SHAKE_FROM = 150;
    static final int[] SHAKE_X = {1, -1, 1, -1, 1, 0}; // losses: 1 px shake, 50 ms steps
    static final int SPARKLE_FROM = 150;
    static final int SPARKLE_STAGGER = 150; // "each spot starts 3 frames after the previous"
    static final int[] SPARKLE_SEQ = {0, 1, 2, 2, 1, 0}; // sparkle_0..2, one per 50 ms
    static final int SHIMMER_FRAMES = 16;
    static final int SHIMMER_MS = 50;

    // Digit roll
    static final int ROLL_BASE = 650;
    static final int ROLL_STAGGER = 180; // changed digits stop left to right
    static final int BOUNCE_MS = 100;
    static final int TINT_HOLD = 250;
    static final int TINT_FADE = 300;
    static final int STEP = 9; // reel step = MC line height

    // llfixes option "Show Marks balance: always" (options come in a later step).
    public static boolean alwaysShow = false;
    // llfixes option "Show Marks balance: off": nothing is drawn (the balance still updates).
    public static boolean hidden = false;

    private boolean known;
    private long target;
    private long showFrom = Long.MIN_VALUE;
    private long showUntil = Long.MIN_VALUE;

    private long flashStart = Long.MIN_VALUE;
    private long flashDelta;
    private long lastChange = Long.MIN_VALUE;
    private long shimmerStart = Long.MIN_VALUE;
    private Roll roll;

    private float rightFrom = Float.NaN, rightTo = Float.NaN;
    private long rightMoveStart;

    public void reset() {
        known = false;
        target = 0;
        showFrom = showUntil = flashStart = lastChange = shimmerStart = Long.MIN_VALUE;
        flashDelta = 0;
        roll = null;
        rightFrom = rightTo = Float.NaN;
    }

    public boolean known() {
        return known;
    }

    public long balance() {
        return target;
    }

    // A new balance from the server. quiet = set it without a flash (first sync, changes a Marks screen already showed).
    public void set(long bal, boolean quiet, long now) {
        if (!known) {
            known = true;
            target = bal;
            return;
        }
        long delta = bal - target;
        if (delta == 0) return;
        if (quiet) {
            target = bal;
            roll = null;
            return;
        }
        boolean hidden = alpha(now) <= 0;
        long start = hidden ? now + START_DELAY_WHEN_HIDDEN : now;
        boolean merge = now < flashStart + FLASH_TOTAL && now - lastChange < MERGE_WINDOW;
        flashDelta = merge ? flashDelta + delta : delta;
        flashStart = flashDelta == 0 ? Long.MIN_VALUE : start;
        if (flashDelta > 0 && !(merge && now < shimmerStart + SHIMMER_FRAMES * SHIMMER_MS)) shimmerStart = start;
        // A change that lands while the reels still spin re-plans them from the same start value and start time,
        // so they keep turning toward the new number instead of jumping.
        if (roll != null && now < roll.spinEnd() && Long.signum(bal - roll.fromValue) == (roll.up ? 1 : -1)) {
            roll = new Roll(roll.fromValue, bal, roll.up, roll.start);
        } else {
            roll = new Roll(target, bal, delta > 0, start);
        }
        HudSounds.play(delta > 0 ? HudSounds.BALANCE_GAIN : HudSounds.BALANCE_LOSS);
        target = bal;
        lastChange = now;
        if (hidden) showFrom = now;
        else if (now > showUntil) showFrom = now - (long) (FADE_IN * alpha(now)); // was fading out: come back from there
        long flashEnd = flashStart == Long.MIN_VALUE ? now : flashStart + FLASH_TOTAL;
        showUntil = Math.max(now + SHOW_AFTER_CHANGE, Math.max(flashEnd, roll.end()) + SHOW_AFTER_FLASH);
    }

    // Shows the balance for a few seconds without a change (used by the test command).
    public void poke(long now) {
        if (alpha(now) <= 0) showFrom = now;
        showUntil = Math.max(showUntil, now + SHOW_AFTER_CHANGE);
    }

    float alpha(long now) {
        if (!known) return 0;
        if (alwaysShow) return 1;
        if (showFrom == Long.MIN_VALUE || now < showFrom) return 0;
        if (now > showUntil) return 1 - Anim.progress(now - showUntil, FADE_OUT);
        return Anim.progress(now - showFrom, FADE_IN);
    }

    private float right(HudFrame f, long now) {
        float want = f.balanceRight();
        if (Float.isNaN(rightTo)) {
            rightFrom = rightTo = want;
        } else if (want != rightTo) {
            rightFrom = currentRight(now);
            rightTo = want;
            rightMoveStart = now;
        }
        return currentRight(now);
    }

    private float currentRight(long now) {
        float p = Anim.easeOutCubic(Anim.progress(now - rightMoveStart, MOVE_MS));
        return rightFrom + (rightTo - rightFrom) * p;
    }

    public void render(HudCanvas c, HudFrame f, long now) {
        if (hidden) return;
        float a = alpha(now);
        float right = right(f, now);
        if (a <= 0) return;
        int scale = c.guiScale();
        int rowTop = f.hotbarY + 7;

        // Number (+ gold M at GUI scale 1)
        float numRight = right;
        if (scale < 2) {
            numRight = right - c.width("M");
            c.text("M", numRight, rowTop, Anim.argb(a, GOLD));
        }
        float numLeft = drawNumber(c, numRight, rowTop, a, now);

        // Coin at half size, kept on whole screen pixels per texel: 1:1 at scales 2-3, 2:1 at 4-5, 3:1 at 6-7...
        if (scale >= 2) {
            int perTexel = Math.max(1, scale / 2);
            float size = 17f * perTexel / scale;
            float coinX = numLeft - 2 - size;
            float coinY = rowTop + 3.5f - size / 2f;
            long ts = now - shimmerStart;
            if (shimmerStart != Long.MIN_VALUE && ts >= 0 && ts < (long) SHIMMER_FRAMES * SHIMMER_MS) {
                int frame = (int) (ts / SHIMMER_MS);
                c.sprite("marks_coin_shimmer", coinX, coinY, 0, frame * 17, 17, 17, 17, 272, size / 17f, a, WHITE);
            } else {
                c.sprite("marks_coin_static", coinX, coinY, 0, 0, 17, 17, 17, 17, size / 17f, a, WHITE);
            }
        }

        drawFlash(c, numRight, rowTop, a, now);
    }

    // Draws the number right-aligned at numRight and returns its left end.
    private float drawNumber(HudCanvas c, float numRight, int rowTop, float a, long now) {
        if (roll == null || now >= roll.end()) {
            roll = null;
            String s = Anim.num(target);
            float x = numRight - c.width(s);
            c.text(s, x, rowTop, Anim.argb(a, WHITE));
            return x;
        }
        long t = now - roll.start;
        int digitW = c.width("0");
        // Lay the columns out from the right.
        int n = roll.cols.size();
        float[] xs = new float[n];
        float x = numRight;
        for (int i = n - 1; i >= 0; i--) {
            Col col = roll.cols.get(i);
            int w;
            if (col.reel == null) w = col.fixed == ' ' ? 0 : c.width(String.valueOf(col.fixed));
            else w = col.finalSym == ' ' && t >= col.dur ? 0 : digitW;
            x -= w;
            xs[i] = x;
        }
        float left = x;
        int color = roll.up ? GAIN : LOSS;
        c.clip((int) Math.floor(left) - 1, rowTop - 1, (int) Math.ceil(numRight) + 2, rowTop + 9);
        for (int i = 0; i < n; i++) {
            Col col = roll.cols.get(i);
            if (col.reel == null) {
                if (col.fixed != ' ') c.text(String.valueOf(col.fixed), xs[i], rowTop, Anim.argb(a, WHITE));
                continue;
            }
            int tint = color;
            if (t >= col.dur + TINT_HOLD) tint = Anim.lerpRgb(color, WHITE, Anim.progress(t - col.dur - TINT_HOLD, TINT_FADE));
            int argb = Anim.argb(a, tint);
            int dir = roll.up ? -1 : 1; // reels move up for gains, down for losses
            if (t < 0) {
                drawSym(c, col.reel[0], xs[i], rowTop, argb);
            } else if (t >= col.dur) {
                int bounce = t - col.dur < BOUNCE_MS / 2 ? dir : 0;
                drawSym(c, col.finalSym, xs[i], rowTop + bounce, argb);
            } else {
                float pos = Anim.easeOutCubic(Anim.progress(t, col.dur)) * (col.reel.length - 1);
                int k = Math.min((int) pos, col.reel.length - 2);
                float fr = pos - k;
                drawSym(c, col.reel[k], xs[i], rowTop + dir * fr * STEP, argb);
                drawSym(c, col.reel[k + 1], xs[i], rowTop + dir * fr * STEP - dir * STEP, argb);
            }
        }
        c.endClip();
        return left;
    }

    private static void drawSym(HudCanvas c, char s, float x, float y, int argb) {
        if (s != ' ') c.text(String.valueOf(s), x, y, argb);
    }

    private void drawFlash(HudCanvas c, float numRight, int rowTop, float balAlpha, long now) {
        if (flashStart == Long.MIN_VALUE) return;
        long t = now - flashStart;
        if (t < 0 || t >= FLASH_TOTAL) return;
        boolean gain = flashDelta > 0;
        String s = (gain ? "+" : "-") + Anim.num(Math.abs(flashDelta));
        int w = c.width(s);
        float y;
        int frame = (int) (t / POP_FRAME);
        if (frame < POP_Y.length) y = POP_Y[frame];
        else y = -RISE_PX * Anim.progress(t - RISE_FROM, RISE_MS);
        float x = numRight - w;
        if (!gain && t >= SHAKE_FROM) {
            int k = (int) ((t - SHAKE_FROM) / 50);
            if (k < SHAKE_X.length) x += SHAKE_X[k];
        }
        float a = balAlpha * (t < FADE_FROM ? 1 : 1 - Anim.progress(t - FADE_FROM, FLASH_TOTAL - FADE_FROM));
        int rgb = t < POP_FRAME ? WHITE : (gain ? GAIN : LOSS);
        float fy = rowTop - 9 + y;
        c.text(s, x, fy, Anim.argb(a, rgb));
        if (!gain) return;
        // Sparkle spots are the sparkles' centre pixels, relative to the flash text's top left.
        float[][] spots = {{-3, 1}, {w + 2, -1}, {w / 2f, -4}, {-1, 7}};
        for (int j = 0; j < spots.length; j++) {
            long ts = t - (SPARKLE_FROM + (long) j * SPARKLE_STAGGER);
            if (ts < 0 || ts >= SPARKLE_SEQ.length * 50L) continue;
            int size = SPARKLE_SEQ[(int) (ts / 50)];
            c.sprite("sparkle_" + size, x + spots[j][0] - 2, fy + spots[j][1] - 2, 0, 0, 5, 5, 5, 5, 1f, a, WHITE);
        }
    }

    // One balance change as slot reels. Columns are the characters of the old and new number, right-aligned.
    static final class Roll {
        final long start;
        final boolean up;
        final long fromValue;
        final List<Col> cols = new ArrayList<>();
        private long end;
        private long spin;

        Roll(long fromValue, long toValue, boolean up, long start) {
            this(Anim.num(fromValue), Anim.num(toValue), fromValue, up, start, ROLL_BASE, ROLL_STAGGER);
        }

        Roll(String from, String to, long fromValue, boolean up, long start, int base, int stagger) {
            this.start = start;
            this.up = up;
            this.fromValue = fromValue;
            int n = Math.max(from.length(), to.length());
            String a = " ".repeat(n - from.length()) + from;
            String b = " ".repeat(n - to.length()) + to;
            int changed = 0;
            for (int i = 0; i < n; i++) {
                char o = a.charAt(i), nw = b.charAt(i);
                Col col = new Col();
                boolean digitish = (o == ' ' || Character.isDigit(o)) && (nw == ' ' || Character.isDigit(nw));
                if (o == nw || !digitish) {
                    col.fixed = nw; // commas just appear or go with the number's length
                } else {
                    col.reel = reel(o, nw, up);
                    col.finalSym = nw;
                    col.dur = base + stagger * changed++;
                    spin = Math.max(spin, col.dur);
                    end = Math.max(end, col.dur + BOUNCE_MS + TINT_HOLD + TINT_FADE);
                }
                cols.add(col);
            }
        }

        long end() {
            return start + end;
        }

        long spinEnd() {
            return start + spin;
        }

        // One full turn plus the distance to the new digit; a blank counts as the step before 0 (going up)
        // or after 0 (going down), so new leading digits roll in from blank and dropped ones roll out to blank.
        static char[] reel(char from, char to, boolean up) {
            int cur = from == ' ' ? -1 : from - '0';
            int tgt = to == ' ' ? -1 : to - '0';
            StringBuilder s = new StringBuilder().append(from);
            int steps = 0;
            while (steps < 40) {
                if (steps >= 10 && cur == tgt) break;
                if (tgt == -1 && steps >= 10 && cur == (up ? 9 : 0)) {
                    s.append(' ');
                    break;
                }
                cur = up ? (cur == -1 ? 0 : (cur + 1) % 10) : (cur == -1 ? 9 : (cur + 9) % 10);
                s.append((char) ('0' + cur));
                steps++;
            }
            return s.toString().toCharArray();
        }
    }

    static final class Col {
        char fixed = ' ';
        char[] reel;
        char finalSym;
        int dur;
    }
}
