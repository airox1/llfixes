package llmarks.client.hud;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;

import java.util.Deque;

// Runs every toast in the game through ToastLayout (called from the ToastComponent mixin), so vanilla, FTB Quests and
// Marks toasts all get the 4 px margin, 6 px gap, wait-for-landing and the slide-only motion. Toasts still decide their
// own look and how long they stay; vanilla's in/out sounds still play.
public final class ToastEngine {
    static final ToastLayout<Toast> LAYOUT = new ToastLayout<>();
    private static final McCanvas CANVAS = new McCanvas();
    private static ToastComponent component;
    private static GuiGraphics graphics;

    private static final ToastLayout.Adapter<Toast> ADAPTER = new ToastLayout.Adapter<>() {
        @Override
        public int width(Toast t) {
            return t.width();
        }

        @Override
        public int slots(Toast t) {
            return t.slotCount();
        }

        @Override
        public boolean render(Toast t, float x, float y, long sinceLanded) {
            GuiGraphics g = graphics;
            g.pose().pushPose();
            int scale = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()));
            g.pose().translate(Math.round(x * scale) / (float) scale, y, 800.0F);
            Toast.Visibility v = t.render(g, component, sinceLanded);
            g.pose().popPose();
            return v == Toast.Visibility.HIDE;
        }

        @Override
        public void sound(Toast t, boolean in) {
            (in ? Toast.Visibility.SHOW : Toast.Visibility.HIDE).playSound(Minecraft.getInstance().getSoundManager());
        }
    };

    private ToastEngine() {}

    public static void render(ToastComponent c, Deque<Toast> queued, GuiGraphics g) {
        if (Minecraft.getInstance().options.hideGui) return;
        component = c;
        graphics = g;
        try {
            LAYOUT.render(g.guiWidth(), queued, ADAPTER, Util.getMillis());
        } finally {
            graphics = null;
        }
    }

    public static Toast find(Class<?> type, Object token) {
        for (ToastLayout<Toast>.Entry e : LAYOUT.visible())
            if (type.isAssignableFrom(e.toast.getClass()) && e.toast.getToken().equals(token)) return e.toast;
        return null;
    }

    public static void clear() {
        LAYOUT.clear();
    }

    // If the mixin didn't apply (another mod took over toasts), vanilla times the toast: count it as landed.
    static boolean landed(Toast t) {
        ToastLayout<Toast>.Entry e = LAYOUT.find(t);
        return e == null || e.landed(Util.getMillis());
    }

    public static McCanvas canvas(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        CANVAS.g = g;
        CANVAS.font = mc.font;
        CANVAS.scale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
        return CANVAS;
    }
}
