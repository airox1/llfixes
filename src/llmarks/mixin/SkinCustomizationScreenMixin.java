package llmarks.mixin;

import llmarks.MarksConfig;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// His ask Dec 29: the titles switch in the game's own options too (Esc > Options > Skin Customization): Player Titles under Hat,
// and (Dec 30) My Title (F5) beside it, under Main Hand.
// It is the same setting as Mods > Live and Let Fixes > Config > "Show other players' titles", so the two always agree.
@Mixin(SkinCustomizationScreen.class)
public abstract class SkinCustomizationScreenMixin extends OptionsSubScreen {
    private SkinCustomizationScreenMixin(Screen last, Options options, Component title) {
        super(last, options, title);
    }

    @Inject(method = "addOptions", at = @At("TAIL"))
    private void llmarks$titlesSwitch(CallbackInfo ci) {
        CycleButton<Boolean> b = CycleButton.onOffBuilder(MarksConfig.otherTitles())
                .withTooltip(v -> Tooltip.create(Component.translatable("llfixes.options.playerTitles.tooltip")))
                .create(Component.translatable("llfixes.options.playerTitles"), (btn, on) -> MarksConfig.setOtherTitles(on));
        CycleButton<Boolean> f5 = CycleButton.onOffBuilder(MarksConfig.ownTitleF5())
                .withTooltip(v -> Tooltip.create(Component.translatable("llfixes.options.myTitleF5.tooltip")))
                .create(Component.translatable("llfixes.options.myTitleF5"), (btn, on) -> MarksConfig.setOwnTitleF5(on));
        this.list.addSmall(b, f5);
    }
}
