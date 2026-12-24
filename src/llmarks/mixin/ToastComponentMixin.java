package llmarks.mixin;

import llmarks.client.hud.ToastEngine;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Deque;

// Every toast (vanilla, FTB Quests, Marks) is placed and moved by llfixes' ToastEngine: 4 px from the top-right
// edges, 6 px apart, slide only, one at a time. Toasts still queue through vanilla's addToast (and NeoForge's hook).
@Mixin(ToastComponent.class)
public abstract class ToastComponentMixin {
    @Shadow @Final private Deque<Toast> queued;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void llmarks$render(GuiGraphics graphics, CallbackInfo ci) {
        ci.cancel();
        ToastEngine.render((ToastComponent) (Object) this, queued, graphics);
    }

    // Toasts showing on screen live in ToastEngine, so lookups (recipe and system toasts update themselves) check there too.
    @Inject(method = "getToast", at = @At("HEAD"), cancellable = true)
    private void llmarks$getToast(Class<?> type, Object token, CallbackInfoReturnable<Toast> cir) {
        Toast t = ToastEngine.find(type, token);
        if (t != null) cir.setReturnValue(t);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void llmarks$clear(CallbackInfo ci) {
        ToastEngine.clear();
    }
}
