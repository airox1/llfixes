package llmarks;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

// llfixes client options (config/llfixes-client.toml, and Mods > Live and Let Fixes > Config in game).
public final class MarksConfig {
    public enum BalanceMode implements TranslatableEnum {
        ALWAYS("Always"), ON_CHANGE("On change"), OFF("Off");

        private final String label;

        BalanceMode(String label) {
            this.label = label;
        }

        @Override
        public Component getTranslatedName() {
            return Component.literal(label);
        }
    }

    public enum ToastMode implements TranslatableEnum {
        ON("On"), CHAT_ONLY("Chat only");

        private final String label;

        ToastMode(String label) {
            this.label = label;
        }

        @Override
        public Component getTranslatedName() {
            return Component.literal(label);
        }
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<BalanceMode> BALANCE;
    public static final ModConfigSpec.EnumValue<ToastMode> TOASTS;
    public static final ModConfigSpec.BooleanValue OTHER_TITLES;
    public static final ModConfigSpec.BooleanValue OWN_TITLE_F5;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        BALANCE = b.comment("Show Marks balance next to the hotbar: ALWAYS, ON_CHANGE (shows for a few seconds when it changes) or OFF.")
                .defineEnum("showMarksBalance", BalanceMode.ON_CHANGE);
        TOASTS = b.comment("Marks messages as toasts (ON) or as chat lines (CHAT_ONLY).")
                .defineEnum("marksToasts", ToastMode.ON);
        OTHER_TITLES = b.comment("Show other players' titles above their name tags (his spec Dec 29). Chat and TAB titles always show.")
                .define("showOtherTitles", true);
        OWN_TITLE_F5 = b.comment("Show your own title above you in third person (F5), on your screen only (his ask Dec 30). Others still see it;"
                        + " the Outfitter's switch hides it for everyone.")
                .define("showOwnTitleF5", true);
        SPEC = b.build();
    }

    private MarksConfig() {}

    public static BalanceMode balance() {
        try {
            return BALANCE.get();
        } catch (Throwable t) {
            return BalanceMode.ON_CHANGE; // not loaded yet
        }
    }

    public static boolean otherTitles() {
        try {
            return OTHER_TITLES.get();
        } catch (Throwable t) {
            return true;
        }
    }

    // the switch in Skin Customization (SkinCustomizationScreenMixin) writes the same setting as the mod's Config screen
    public static void setOtherTitles(boolean on) {
        try {
            OTHER_TITLES.set(on);
            OTHER_TITLES.save();
        } catch (Throwable ignored) {
        }
    }

    public static boolean ownTitleF5() {
        try {
            return OWN_TITLE_F5.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static void setOwnTitleF5(boolean on) {
        try {
            OWN_TITLE_F5.set(on);
            OWN_TITLE_F5.save();
        } catch (Throwable ignored) {
        }
    }

    public static ToastMode toasts() {
        try {
            return TOASTS.get();
        } catch (Throwable t) {
            return ToastMode.ON;
        }
    }
}
