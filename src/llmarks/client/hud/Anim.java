package llmarks.client.hud;

// Small timing and colour helpers shared by the HUD pieces. All times are real milliseconds.
public final class Anim {
    private Anim() {}

    public static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    public static float progress(long t, long dur) {
        return dur <= 0 ? 1 : clamp01(t / (float) dur);
    }

    public static float easeOutCubic(float p) {
        float q = 1 - p;
        return 1 - q * q * q;
    }

    public static float easeInCubic(float p) {
        return p * p * p;
    }

    public static int rgb(int r, int g, int b) {
        return (r << 16) | (g << 8) | b;
    }

    public static int argb(float alpha, int rgb) {
        int a = Math.round(clamp01(alpha) * 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    public static int lerpRgb(int from, int to, float p) {
        p = clamp01(p);
        int r = Math.round(((from >> 16) & 255) + (((to >> 16) & 255) - ((from >> 16) & 255)) * p);
        int g = Math.round(((from >> 8) & 255) + (((to >> 8) & 255) - ((from >> 8) & 255)) * p);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * p);
        return rgb(r, g, b);
    }

    // Bayer 4x4 dither dissolve (mod-notes): on frame k (0-17, 50 ms) a pixel stays while matrix[y%4][x%4] >= k*16/14.
    // x, y are sprite-local, so the pattern doesn't crawl while the piece rises.
    static final int[][] BAYER = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
    public static final int DISSOLVE_FRAMES = 18;
    public static final int DISSOLVE_MS = DISSOLVE_FRAMES * 50;

    public static boolean ditherKeep(int x, int y, int k) {
        return BAYER[y & 3][x & 3] >= k * 16f / 14f;
    }

    // The piece rises 1 px every 5 frames and fades over the last 8 frames.
    public static int dissolveRise(int k) {
        return -(k / 5);
    }

    public static float dissolveAlpha(int k) {
        return k < 10 ? 1f : clamp01(1f - (k - 9) / 8f);
    }

    // Number format for the balance, flash and pot. Full numbers; SEPARATORS adds thousands commas.
    public static boolean SEPARATORS = true;

    public static String num(long n) {
        return SEPARATORS ? commas(n) : Long.toString(n);
    }

    // 12,480 style: full number with thousands commas (the bounty pot sprites have a comma glyph too).
    public static String commas(long n) {
        String s = Long.toString(Math.abs(n));
        StringBuilder b = new StringBuilder();
        int lead = s.length() % 3;
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (i - lead) % 3 == 0) b.append(',');
            b.append(s.charAt(i));
        }
        return (n < 0 ? "-" : "") + b;
    }
}
