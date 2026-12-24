package llmarks.bridge;

import java.util.List;

// What a client said in its hello: protocol, llfixes version, and the screens (with model versions) it can draw.
public record ClientInfo(int proto, String modVersion, List<String> screens, List<Integer> models, long at) {
    public boolean hasScreen(String id) {
        return screens.contains(id);
    }

    // The newest model version the client draws for that screen, or 0 if it doesn't have the screen.
    public int modelVersion(String id) {
        int i = screens.indexOf(id);
        return i < 0 || i >= models.size() ? 0 : models.get(i);
    }
}
