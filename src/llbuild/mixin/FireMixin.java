package llbuild.mixin;

import llbuild.BuildOnly;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Fire can't burn a build-only block away.
@Mixin(FireBlock.class)
public abstract class FireMixin {
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void llbuild$burn(Level l, BlockPos p, int chance, RandomSource r, int age, Direction face, CallbackInfo ci) {
        if (BuildOnly.isMarked(l, p)) ci.cancel();
    }
}
