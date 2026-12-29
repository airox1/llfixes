package llmarks.client;

import llmarks.client.hud.HudCanvas;
import llmarks.client.ui.Layout;
import llmarks.client.ui.OutfitterView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// The Outfitter (cosmetics wardrobe) in the game: a MarksScreen that hands drawing and input to OutfitterView and draws
// your own player in the mirror. The wardrobe is 381x347: at a GUI scale where it doesn't fit, it's drawn one scale step
// smaller (whole screen pixels per texture pixel, so the art stays crisp).
public final class OutfitterScreen extends MarksScreen {
    public static final String ID = "outfitter";
    public static final int MODEL_VERSION = 1;

    private static Layout layout;
    private final OutfitterView view;
    private float k = 1f;   // draw scale (1 = the GUI scale)

    public OutfitterScreen() {
        super(ID, Component.literal("Outfitter"));
        view = new OutfitterView(layout(), new OutfitterView.Host() {
            @Override
            public void act(String action, com.google.gson.JsonObject fields) {
                OutfitterScreen.this.act(action, fields);
            }

            @Override
            public void mirror(HudCanvas c, int x0, int y0, int x1, int y1, float cx, float feetY, float scale, float yawDeg, boolean walking) {
                drawPlayer(x0, y0, x1, y1, cx, feetY, scale, yawDeg, walking);
            }
        });
    }

    static Layout layout() {
        if (layout == null) layout = TradeScreen.load("outfitter");
        return layout;
    }

    @Override
    protected int modelVersion() {
        return MODEL_VERSION;
    }

    @Override
    protected void onModel() {
        view.setModel(model());
        if (noticeAge() < 1000 && notice() != null) view.setNotice(notice());
    }

    private GuiGraphics g;

    // WalkAnimationState's fields, so the mirror can play a walk on the spot and put yours back after
    private static java.lang.reflect.Field fSpeedOld, fSpeed, fPos;

    static {
        try {
            Class<?> w = net.minecraft.world.entity.WalkAnimationState.class;
            fSpeedOld = w.getDeclaredField("speedOld");
            fSpeed = w.getDeclaredField("speed");
            fPos = w.getDeclaredField("position");
            fSpeedOld.setAccessible(true);
            fSpeed.setAccessible(true);
            fPos.setAccessible(true);
        } catch (Throwable t) {
            fSpeedOld = fSpeed = fPos = null;
        }
    }

    void drawPlayer(int x0, int y0, int x1, int y1, float cx, float feetY, float scale, float yawDeg, boolean walking) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || g == null) return;
        g.enableScissor(Math.round(x0 * k), Math.round(y0 * k), Math.round(x1 * k), Math.round(y1 * k));
        float bodyRot = p.yBodyRot, yRot = p.getYRot(), xRot = p.getXRot(), headO = p.yHeadRotO, head = p.yHeadRot;
        // facing you, like a mirror; the slider turns you round
        p.yBodyRot = 180f + yawDeg;
        p.setYRot(180f + yawDeg);
        p.setXRot(0);
        p.yHeadRot = p.getYRot();
        p.yHeadRotO = p.getYRot();
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf().rotateX(0);
        pose.mul(cam);
        float s = scale / p.getScale();
        float[] walk = null;
        if (walking && fPos != null) {
            try {
                var wa = p.walkAnimation;
                walk = new float[]{fSpeedOld.getFloat(wa), fSpeed.getFloat(wa), fPos.getFloat(wa)};
                float t = net.minecraft.Util.getMillis() / 50f * 0.62f;   // a steady walking pace
                fSpeedOld.setFloat(wa, 0.85f);
                fSpeed.setFloat(wa, 0.85f);
                fPos.setFloat(wa, t);
            } catch (Throwable ignored) {
                walk = null;
            }
        }
        TitleTags.inScreen = true;
        try {
            InventoryScreen.renderEntityInInventory(g, cx, feetY, s, new Vector3f(0, 0, 0), pose, cam, p);
        } finally {
            TitleTags.inScreen = false;
            if (walk != null) {
                try {
                    var wa = p.walkAnimation;
                    fSpeedOld.setFloat(wa, walk[0]);
                    fSpeed.setFloat(wa, walk[1]);
                    fPos.setFloat(wa, walk[2]);
                } catch (Throwable ignored) {
                }
            }
        }
        p.yBodyRot = bodyRot;
        p.setYRot(yRot);
        p.setXRot(xRot);
        p.yHeadRotO = headO;
        p.yHeadRot = head;
        g.disableScissor();
    }

    int drawScale = 1;

    float fitScale() {
        int s = (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale());
        float w = width * s, h = height * s;   // screen pixels
        for (int t = s; t >= 1; t--) {
            if (381 * t <= w && 347 * t <= h) { drawScale = t; return t / (float) s; }
        }
        drawScale = 1;
        return 1f / Math.max(1, s);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        super.render(gg, mouseX, mouseY, partialTick);
        if (renderTooNew(gg)) return;
        k = fitScale();
        g = gg;
        gg.pose().pushPose();
        gg.pose().scale(k, k, 1);
        view.render(drawScale == (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()) ? UiCanvas.of(gg) : UiCanvas.of(gg, drawScale), Math.round(width / k), Math.round(height / k), Math.round(mouseX / k), Math.round(mouseY / k), net.minecraft.Util.getMillis());
        gg.pose().popPose();
        g = null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        return view.mouseClicked(mx / k, my / k, button) || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        return view.mouseReleased(mx / k, my / k, button) || super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return view.mouseDragged(mx / k, my / k) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        return view.mouseScrolled(mx / k, my / k, sy) || super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (view.keyPressed(key)) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
