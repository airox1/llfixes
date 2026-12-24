package llmarks.client.hud;

// Cloud puffs (puff_0..3): each spot plays the four stages, 2 frames (100 ms) each, rising 1 px a stage and fading.
public final class Puffs {
    static final int STAGE_MS = 100;
    static final int[][] SIZE = {{1, 1}, {3, 3}, {5, 3}, {5, 3}};
    static final float[] ALPHA = {1f, 0.8f, 0.55f, 0.3f};

    private Puffs() {}

    // spots: {centreX, centreY, startMs} relative to (x, y) and the effect's start; t = ms since the effect started.
    public static void draw(HudCanvas c, float x, float y, int[][] spots, long t, int rgb, float alpha) {
        for (int[] s : spots) {
            long ts = t - s[2];
            if (ts < 0) continue;
            int stage = (int) (ts / STAGE_MS);
            if (stage >= 4) continue;
            int w = SIZE[stage][0], h = SIZE[stage][1];
            c.sprite("puff_" + stage, x + s[0] - w / 2, y + s[1] - h / 2 - stage, 0, 0, w, h, w, h, 1f, alpha * ALPHA[stage], rgb);
        }
    }

    public static long end(int[][] spots) {
        long e = 0;
        for (int[] s : spots) e = Math.max(e, s[2] + 4L * STAGE_MS);
        return e;
    }
}
