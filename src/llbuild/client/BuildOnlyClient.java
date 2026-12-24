package llbuild.client;

import llbuild.BuildOnly;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;

// The build-only badge: the approved brick badge in the slot's bottom-left corner (item x+0, y+11), drawn at half size from
// the 2x art at even GUI scales and with the 1x art at odd ones, like the Trade screen's Builder badge.
public final class BuildOnlyClient {
    private BuildOnlyClient() {}

    private static final ResourceLocation BRICK_2X = ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/trade/icon_brick_2x.png");
    private static final ResourceLocation BRICK_1X = ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/trade/icon_brick_small.png");

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterItemDecorationsEvent e) -> e.register(BuildOnly.ITEM.get(), (g, font, st, x, y) -> {
            int scale = (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale());
            RenderSystem.enableBlend();
            g.pose().pushPose();
            g.pose().translate(x, y + 11, 200);
            if (scale % 2 == 0) {
                g.pose().scale(0.5f, 0.5f, 1f);
                g.blit(BRICK_2X, 0, 0, 0, 0, 14, 10, 14, 10);
            } else {
                g.blit(BRICK_1X, 0, 0, 0, 0, 7, 5, 7, 5);
            }
            g.pose().popPose();
            RenderSystem.disableBlend();
            return false;
        }));
    }
}
