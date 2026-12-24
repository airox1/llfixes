package llbuild.mixin;

import java.util.List;
import llbuild.BuildOnly;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Whatever breaks a build-only position (a player, a Create drill, any mod that asks for drops) gets the wrapper item back.
@Mixin(Block.class)
public abstract class BlockDropsMixin {
    @Inject(method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;)Ljava/util/List;", at = @At("RETURN"), cancellable = true)
    private static void llbuild$drops4(BlockState s, ServerLevel l, BlockPos p, BlockEntity be, CallbackInfoReturnable<List<ItemStack>> cir) {
        cir.setReturnValue(BuildOnly.convertDrops(s, l, p, cir.getReturnValue()));
    }

    @Inject(method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;", at = @At("RETURN"), cancellable = true)
    private static void llbuild$drops6(BlockState s, ServerLevel l, BlockPos p, BlockEntity be, Entity e, ItemStack tool, CallbackInfoReturnable<List<ItemStack>> cir) {
        cir.setReturnValue(BuildOnly.convertDrops(s, l, p, cir.getReturnValue()));
    }
}
