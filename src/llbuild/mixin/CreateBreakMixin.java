package llbuild.mixin;

import java.util.function.Consumer;
import llbuild.BuildOnly;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Create's drills, saws and other block breakers all end in BlockHelper.destroyBlockAs: they skip build-only blocks.
// (Optional: if Create is missing or this method changed, nothing happens; the drops are still the wrapper item.)
@Pseudo
@Mixin(targets = "com.simibubi.create.foundation.utility.BlockHelper", remap = false)
public abstract class CreateBreakMixin {
    @Inject(method = "destroyBlockAs(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;FLjava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void llbuild$destroy(Level l, BlockPos p, Player pl, ItemStack tool, float fx, Consumer<ItemStack> drop, CallbackInfo ci) {
        if (BuildOnly.isMarked(l, p)) ci.cancel();
    }
}
