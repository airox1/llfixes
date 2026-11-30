package llsoulfix.mixin;

import com.kyanite.deeperdarker.DeeperDarkerConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Elytra Slot 9.0.2 still reads soulElytraCooldown the Deeper Darker 1.3 way (static int).
// 1.4 moved it into DeeperDarkerConfig.CONFIG, so read it from there.
@Mixin(targets = "com.illusivesoulworks.elytraslot.common.integration.deeperdarker.SoulElytraBoostPayload", remap = false)
public abstract class PayloadMixin {
    @Redirect(method = "lambda$handle$0", remap = false,
        at = @At(value = "FIELD", opcode = 178, target = "Lcom/kyanite/deeperdarker/DeeperDarkerConfig;soulElytraCooldown:I"))
    private static int llsoulfix$cooldown() {
        return DeeperDarkerConfig.CONFIG.soulElytraCooldown.get();
    }
}
