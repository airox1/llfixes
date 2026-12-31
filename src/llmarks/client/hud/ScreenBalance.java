package llmarks.client.hud;

// The HUD balance's change animation (digit reels, green/red tint, the +/- that pops above and rises, the loss shake
// and the gain sparkles) for a balance drawn inside a Marks screen: Bank, Trading Post, Outfitter, Engraver. His test.13
// note: "any marks balance change should" use the same plus and minus animation and display as the HUD.
// No sounds here: the screens play their own trade sounds. The first value it sees is shown as is.
public final class ScreenBalance {
    private boolean known;
    private long target;
    private long flashStart = Long.MIN_VALUE, flashDelta, lastChange = Long.MIN_VALUE, shimmerStart = Long.MIN_VALUE;
    private BalanceHud.Roll roll;

    public void set(long bal, long now) {
        if (!known) { known = true; target = bal; return; }
        long delta = bal - target;
        if (delta == 0) return;
        boolean merge = now < flashStart + BalanceHud.FLASH_TOTAL && now - lastChange < BalanceHud.MERGE_WINDOW;
        flashDelta = merge ? flashDelta + delta : delta;
        flashStart = flashDelta == 0 ? Long.MIN_VALUE : now;
        if (flashDelta > 0 && !(merge && now < shimmerStart + BalanceHud.SHIMMER_FRAMES * BalanceHud.SHIMMER_MS)) shimmerStart = now;
        if (roll != null && now < roll.spinEnd() && Long.signum(bal - roll.fromValue) == (roll.up ? 1 : -1)) {
            roll = new BalanceHud.Roll(roll.fromValue, bal, roll.up, roll.start);
        } else {
            roll = new BalanceHud.Roll(target, bal, delta > 0, now);
        }
        target = bal;
        lastChange = now;
    }

    public long value() {
        return target;
    }

    // The coin's shimmer frame (0..15) after a gain, or -1.
    public int shimmerFrame(long now) {
        long t = now - shimmerStart;
        if (shimmerStart == Long.MIN_VALUE || t < 0 || t >= (long) BalanceHud.SHIMMER_FRAMES * BalanceHud.SHIMMER_MS) return -1;
        return (int) (t / BalanceHud.SHIMMER_MS);
    }

    public int width(HudCanvas c) {
        return c.width(Anim.num(target));
    }

    // Draws the number right-aligned at right (text top at y) in rgb with an optional shadow (-1 = none) and the
    // +/- flash above it. Returns the number's left end.
    public float draw(HudCanvas c, String suffix, float right, float y, int rgb, int shadowRgb, long now) {
        float numRight = right;
        if (suffix != null && !suffix.isEmpty()) {
            numRight = right - c.width(suffix);
            text(c, suffix, numRight, y, rgb, shadowRgb);
        }
        float left;
        if (roll == null || now >= roll.end()) {
            roll = null;
            String s = Anim.num(target);
            left = numRight - c.width(s);
            text(c, s, left, y, rgb, shadowRgb);
        } else {
            left = drawRoll(c, numRight, y, rgb, shadowRgb, now);
        }
        drawFlash(c, numRight, y, now);
        return left;
    }

    private static void text(HudCanvas c, String s, float x, float y, int rgb, int shadowRgb) {
        if (shadowRgb < 0) c.text(s, x, y, 0xFF000000 | rgb);
        else c.text(s, x, y, 0xFF000000 | rgb, 0xFF000000 | shadowRgb);
    }

    private float drawRoll(HudCanvas c, float numRight, float y, int rgb, int shadowRgb, long now) {
        long t = now - roll.start;
        int digitW = c.width("0");
        int n = roll.cols.size();
        float[] xs = new float[n];
        float x = numRight;
        for (int i = n - 1; i >= 0; i--) {
            BalanceHud.Col col = roll.cols.get(i);
            int w;
            if (col.reel == null) w = col.fixed == ' ' ? 0 : c.width(String.valueOf(col.fixed));
            else w = col.finalSym == ' ' && t >= col.dur ? 0 : digitW;
            x -= w;
            xs[i] = x;
        }
        float left = x;
        int color = roll.up ? BalanceHud.GAIN : BalanceHud.LOSS;
        c.clip((int) Math.floor(left) - 1, (int) Math.floor(y) - 1, (int) Math.ceil(numRight) + 2, (int) Math.ceil(y) + 9);
        for (int i = 0; i < n; i++) {
            BalanceHud.Col col = roll.cols.get(i);
            if (col.reel == null) {
                if (col.fixed != ' ') text(c, String.valueOf(col.fixed), xs[i], y, rgb, shadowRgb);
                continue;
            }
            int tint = color;
            if (t >= col.dur + BalanceHud.TINT_HOLD) tint = Anim.lerpRgb(color, rgb, Anim.progress(t - col.dur - BalanceHud.TINT_HOLD, BalanceHud.TINT_FADE));
            int sh = shadowRgb < 0 ? -1 : ((tint & 0xFCFCFC) >> 2);
            int dir = roll.up ? -1 : 1;
            if (t < 0) {
                sym(c, col.reel[0], xs[i], y, tint, sh);
            } else if (t >= col.dur) {
                int bounce = t - col.dur < BalanceHud.BOUNCE_MS / 2 ? dir : 0;
                sym(c, col.finalSym, xs[i], y + bounce, tint, sh);
            } else {
                float pos = Anim.easeOutCubic(Anim.progress(t, col.dur)) * (col.reel.length - 1);
                int k = Math.min((int) pos, col.reel.length - 2);
                float fr = pos - k;
                sym(c, col.reel[k], xs[i], y + dir * fr * BalanceHud.STEP, tint, sh);
                sym(c, col.reel[k + 1], xs[i], y + dir * fr * BalanceHud.STEP - dir * BalanceHud.STEP, tint, sh);
            }
        }
        c.endClip();
        return left;
    }

    private static void sym(HudCanvas c, char s, float x, float y, int rgb, int sh) {
        if (s != ' ') text(c, String.valueOf(s), x, y, rgb, sh);
    }

    private void drawFlash(HudCanvas c, float numRight, float rowTop, long now) {
        if (flashStart == Long.MIN_VALUE) return;
        long t = now - flashStart;
        if (t < 0 || t >= BalanceHud.FLASH_TOTAL) return;
        boolean gain = flashDelta > 0;
        String s = (gain ? "+" : "-") + Anim.num(Math.abs(flashDelta));
        int w = c.width(s);
        float dy;
        int frame = (int) (t / BalanceHud.POP_FRAME);
        if (frame < BalanceHud.POP_Y.length) dy = BalanceHud.POP_Y[frame];
        else dy = -BalanceHud.RISE_PX * Anim.progress(t - BalanceHud.RISE_FROM, BalanceHud.RISE_MS);
        float x = numRight - w;
        if (!gain && t >= BalanceHud.SHAKE_FROM) {
            int k = (int) ((t - BalanceHud.SHAKE_FROM) / 50);
            if (k < BalanceHud.SHAKE_X.length) x += BalanceHud.SHAKE_X[k];
        }
        float a = t < BalanceHud.FADE_FROM ? 1 : 1 - Anim.progress(t - BalanceHud.FADE_FROM, BalanceHud.FLASH_TOTAL - BalanceHud.FADE_FROM);
        int rgb = t < BalanceHud.POP_FRAME ? BalanceHud.WHITE : (gain ? BalanceHud.GAIN : BalanceHud.LOSS);
        float fy = rowTop - 9 + dy;
        c.layer(400);   // above the screen's frame art
        c.text(s, x, fy, Anim.argb(a, rgb), Anim.argb(a, (rgb & 0xFCFCFC) >> 2));
        if (gain) {
            float[][] spots = {{-3, 1}, {w + 2, -1}, {w / 2f, -4}, {-1, 7}};
            for (int j = 0; j < spots.length; j++) {
                long ts = t - (BalanceHud.SPARKLE_FROM + (long) j * BalanceHud.SPARKLE_STAGGER);
                if (ts < 0 || ts >= BalanceHud.SPARKLE_SEQ.length * 50L) continue;
                int size = BalanceHud.SPARKLE_SEQ[(int) (ts / 50)];
                c.sprite("sparkle_" + size, x + spots[j][0] - 2, fy + spots[j][1] - 2, 0, 0, 5, 5, 5, 5, 1f, a, BalanceHud.WHITE);
            }
        }
        c.endLayer();
    }
}
