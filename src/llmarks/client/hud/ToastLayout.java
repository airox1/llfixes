package llmarks.client.hud;

import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

// Where every toast goes and how it moves (his picks): 4 px from the top and right edges, 6 px between toasts, slide in
// 0.5 s ease-out and out 0.4 s ease-in, slide only (no fade), and the next toast waits until the one above has landed.
// Used for every toast in the game (vanilla, FTB Quests, ours) through the ToastComponent mixin. Plain Java.
public final class ToastLayout<T> {
    public static final int MARGIN = 4, GAP = 6, SLOT_H = 32, SLOTS = 5;
    public static final int IN_MS = 500, OUT_MS = 400;

    public interface Adapter<T> {
        int width(T toast);

        int slots(T toast);

        // Draws the toast with its top left at (x, y); sinceLanded counts from when it landed (0 while sliding in).
        // Returns true when the toast wants to leave.
        boolean render(T toast, float x, float y, long sinceLanded);

        void sound(T toast, boolean in);
    }

    public final class Entry {
        public final T toast;
        final int slot, slots;
        final long inAt;
        long outAt = Long.MIN_VALUE;

        Entry(T toast, int slot, int slots, long inAt) {
            this.toast = toast;
            this.slot = slot;
            this.slots = slots;
            this.inAt = inAt;
        }

        public boolean landed(long now) {
            return now >= inAt + IN_MS;
        }

        // 0 = in place, 1 = fully off the right edge
        float offset(long now) {
            if (outAt != Long.MIN_VALUE) return Anim.easeInCubic(Anim.progress(now - outAt, OUT_MS));
            return 1 - Anim.easeOutCubic(Anim.progress(now - inAt, IN_MS));
        }
    }

    private final List<Entry> visible = new ArrayList<>();

    public List<Entry> visible() {
        return visible;
    }

    public void clear() {
        visible.clear();
    }

    public Entry find(T toast) {
        for (Entry e : visible) if (e.toast == toast) return e;
        return null;
    }

    public static int slotY(int slot) {
        return MARGIN + slot * (SLOT_H + GAP);
    }

    public void render(int screenW, Deque<T> queued, Adapter<T> a, long now) {
        for (Iterator<Entry> it = visible.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            int w = a.width(e.toast);
            float x = screenW - MARGIN - w + e.offset(now) * (w + MARGIN);
            long since = e.landed(now) ? now - (e.inAt + IN_MS) : 0;
            boolean wantsOut = a.render(e.toast, x, slotY(e.slot), since);
            if (wantsOut && e.outAt == Long.MIN_VALUE) {
                // Leave from where it is now (it may not have landed yet).
                float off = e.offset(now);
                e.outAt = now - Math.round(Math.cbrt(off) * OUT_MS);
                a.sound(e.toast, false);
            }
            if (e.outAt != Long.MIN_VALUE && now - e.outAt >= OUT_MS) it.remove();
        }
        // The next toast waits until every toast above it has landed.
        for (Entry e : visible) if (!e.landed(now) && e.outAt == Long.MIN_VALUE) return;
        for (Iterator<T> it = queued.iterator(); it.hasNext(); ) {
            T t = it.next();
            int slots = Math.max(1, Math.min(SLOTS, a.slots(t)));
            int slot = freeSlot(slots);
            if (slot < 0) return; // full: wait (keeps the order)
            it.remove();
            visible.add(new Entry(t, slot, slots, now));
            a.sound(t, true);
            return; // one at a time
        }
    }

    private int freeSlot(int need) {
        boolean[] used = new boolean[SLOTS];
        for (Entry e : visible) for (int i = e.slot; i < e.slot + e.slots && i < SLOTS; i++) used[i] = true;
        int run = 0;
        for (int i = 0; i < SLOTS; i++) {
            run = used[i] ? 0 : run + 1;
            if (run == need) return i + 1 - need;
        }
        return -1;
    }
}
