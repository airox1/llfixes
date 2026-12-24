package llmarks.client.ui;

import java.util.List;

// What the screens need to know about an item id, from the game (names in the player's language, mod, tooltip,
// tags). The preview tool has a stand-in. Results are cached by the screen.
public interface ItemInfo {
    boolean exists(String id);

    String name(String id);

    // The mod's display name for @ search ("Create", "Applied Energistics 2"); the namespace if unknown.
    String mod(String id);

    // The item's tooltip lines for # search (only asked for when a # search runs).
    List<String> tooltip(String id);

    // Whether any of the item's tags contains the text, for $ search.
    boolean tagMatches(String id, String text);

    int maxStack(String id);
}
