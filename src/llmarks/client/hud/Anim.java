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
