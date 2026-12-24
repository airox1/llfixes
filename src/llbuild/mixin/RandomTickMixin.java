package llbuild.mixin;

import llbuild.BuildOnly;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Build-only blocks skip random ticks: copper doesn't oxidize, grass doesn't spread, leaves don't decay, ice doesn't melt.
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class RandomTickMixin {
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void llbuild$tick(ServerLevel l, BlockPos p, RandomSource r, CallbackInfo ci) {
        if (BuildOnly.isMarked(l, p, (BlockState) (Object) this)) ci.cancel();
    }
}
