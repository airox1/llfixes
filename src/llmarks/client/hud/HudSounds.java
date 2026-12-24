package llmarks.client.hud;

import java.util.function.Consumer;

// Sound hooks for the Marks HUD. Aidan adds the sounds; until then nothing plays.
// Set HudSounds.player to play a cue (for example from a resource pack sound event of the same name).
public final class HudSounds {
    public static final String BALANCE_GAIN = "balance_gain";
    public static final String BALANCE_LOSS = "balance_loss";
    public static final String AFK_ON = "afk_on";
    public static final String AFK_WAKE = "afk_wake";
    public static final String STREAK_IGNITE = "streak_ignite";
    public static final String BOUNTY_LOCK = "bounty_lock";
    public static final String BOUNTY_RISE = "bounty_rise";
    public static final String BOUNTY_WATCHED = "bounty_watched";
    public static final String BOUNTY_SEARCHED = "bounty_searched";
    public static final String BOUNTY_SHOT = "bounty_shot";
    public static final String BOUNTY_GONE = "bounty_gone";

    public static volatile Consumer<String> player = cue -> {};

    private HudSounds() {}

    public static void play(String cue) {
        try {
            player.accept(cue);
        } catch (Throwable ignored) {
            // a sound never breaks the HUD
        }
    }
}
