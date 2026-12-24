package llbuild.mixin;

import llbuild.BuildOnly;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Flowing water and lava can't wash a build-only block away.
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
    @Inject(method = "canHoldFluid", at = @At("HEAD"), cancellable = true)
    private void llbuild$hold(BlockGetter g, BlockPos p, BlockState s, Fluid f, CallbackInfoReturnable<Boolean> cir) {
        if (g instanceof Level l && !s.isAir() && BuildOnly.isMarked(l, p, s)) cir.setReturnValue(false);
    }
}
