package llmarks.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

// Every Marks screen this client can draw, with the newest model version it understands.
// The list goes to the server in the hello. A screen added later only needs one register() line.
public final class ScreenRegistry {
    private record Entry(int modelVersion, Supplier<? extends MarksScreen> factory) {}

    private static final Map<String, Entry> SCREENS = new LinkedHashMap<>();

    private ScreenRegistry() {}

    public static void register(String id, int modelVersion, Supplier<? extends MarksScreen> factory) {
        SCREENS.put(id, new Entry(modelVersion, factory));
    }

    public static boolean has(String id) {
        return id != null && SCREENS.containsKey(id);
    }

    public static MarksScreen create(String id) {
        Entry e = id == null ? null : SCREENS.get(id);
        return e == null ? null : e.factory().get();
    }

    public static int modelVersion(String id) {
        Entry e = id == null ? null : SCREENS.get(id);
        return e == null ? 0 : e.modelVersion();
    }

    public static List<String> ids() {
        return new ArrayList<>(SCREENS.keySet());
    }

    public static List<Integer> versions() {
        List<Integer> out = new ArrayList<>();
        SCREENS.values().forEach(e -> out.add(e.modelVersion()));
        return out;
    }
}
