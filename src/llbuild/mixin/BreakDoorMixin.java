package llbuild.mixin;

import llbuild.BuildOnly;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.ai.goal.DoorInteractGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Zombies can't break a build-only door.
@Mixin(BreakDoorGoal.class)
public abstract class BreakDoorMixin extends DoorInteractGoal {
    private BreakDoorMixin(Mob mob) {
        super(mob);
    }

    @Inject(method = "canUse", at = @At("RETURN"), cancellable = true)
    private void llbuild$canUse(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && BuildOnly.isMarked(this.mob.level(), this.doorPos)) cir.setReturnValue(false);
    }
}
