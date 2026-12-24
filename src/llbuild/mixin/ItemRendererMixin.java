package llbuild.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import llbuild.BuildOnlyItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// A build-only item draws as its real block everywhere (inventory, JEI, hand, ground, frames); the GUI badge is an item decorator.
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Shadow
    public abstract BakedModel getModel(ItemStack stack, Level level, LivingEntity entity, int seed);

    @Shadow
    public abstract void render(ItemStack stack, ItemDisplayContext ctx, boolean left, PoseStack pose, MultiBufferSource buf, int light, int overlay, BakedModel model);

    @Inject(method = "getModel", at = @At("HEAD"), cancellable = true)
    private void llbuild$model(ItemStack st, Level l, LivingEntity e, int seed, CallbackInfoReturnable<BakedModel> cir) {
        ItemStack in = BuildOnlyItem.shown(st);
        if (in != null) cir.setReturnValue(getModel(in, l, e, seed));
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void llbuild$render(ItemStack st, ItemDisplayContext ctx, boolean left, PoseStack pose, MultiBufferSource buf, int light, int overlay, BakedModel model, CallbackInfo ci) {
        ItemStack in = BuildOnlyItem.shown(st);
        if (in == null) return;
        render(in, ctx, left, pose, buf, light, overlay, model);
        ci.cancel();
    }
}
