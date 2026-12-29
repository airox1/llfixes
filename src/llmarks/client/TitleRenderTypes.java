package llmarks.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

// The earned nameplate's normal pass: vanilla's text render type (alpha blended, lit like a name tag) without depth write,
// so its see-through parts never hide what's behind them. A RenderType subclass only to reach the shard constants.
final class TitleRenderTypes extends RenderType {
    private TitleRenderTypes(String n, VertexFormat f, VertexFormat.Mode m, int b, boolean c, boolean s, Runnable a, Runnable z) {
        super(n, f, m, b, c, s, a, z);
    }

    private static final Function<ResourceLocation, RenderType> PLATE = Util.memoize(t -> create(
            "llfixes_title_plate", DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 1536, false, true,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_TEXT_SHADER)
                    .setTextureState(new TextureStateShard(t, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    static RenderType plate(ResourceLocation tex) {
        return PLATE.apply(tex);
    }
}
