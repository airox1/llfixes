package llmapfix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.stream.Stream;

/**
 * Copies Xaero map + waypoint data over from the old server address after we moved.
 * Xaero saves map data per server address, so after the move everyone's map looked empty.
 *
 * Runs once (leaves a .llmapfix_done file), never deletes anything, and never crashes the game.
 * World map: backs up the existing folder first, then copies over files that are missing
 * or bigger in the old folder (bigger = more explored).
 * Minimap: copies missing files and adds old waypoints that aren't already there.
 */
public final class MapMigration {
    static final String OLD = "Multiplayer_13.140.38.165";
    static final String NEW_DEFAULT = "Multiplayer_play.liveandletsmp.com";
    static final String MARKER = ".llmapfix_done";

    private MapMigration() {}

    public static void run(Path gameDir, java.util.function.Consumer<String> log) {
        for (String module : new String[] {"world-map", "minimap"}) {
            try {
                migrateModule(gameDir.resolve("xaero").resolve(module), module.equals("world-map"), log);
            } catch (Throwable t) {
                log.accept("map fix: " + module + " skipped after an error: " + t);
            }
        }
    }

    static void migrateModule(Path base, boolean worldMap, java.util.function.Consumer<String> log) throws IOException {
        Path old = base.resolve(OLD);
        Path marker = base.resolve(MARKER);
        if (!Files.isDirectory(old)) return;            // never played on the old address, nothing to do
        if (Files.exists(marker)) return;               // already done
        List<Path> targets = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(base)) {
            for (Path p : ds) {
                String n = p.getFileName().toString();
                if (!Files.isDirectory(p) || n.contains("_before_")) continue;
                if (n.startsWith("Multiplayer_") && (n.toLowerCase(Locale.ROOT).contains("liveandletsmp")
                        || n.startsWith("Multiplayer_170.205.27.136"))) targets.add(p);
            }
        }
        if (targets.isEmpty()) targets.add(base.resolve(NEW_DEFAULT));
        for (Path target : targets) {
            if (worldMap && Files.isDirectory(target)) {
                Path backup = base.resolve(target.getFileName() + "_before_mapfix");
                if (!Files.exists(backup)) copyTree(target, backup, false);
            }
            int[] n = mergeTree(old, target, worldMap);
            log.accept("map fix: " + (worldMap ? "world map" : "waypoints") + " -> " + target.getFileName()
                    + ": " + n[0] + " files copied, " + n[1] + " waypoint files merged");
        }
        Files.writeString(marker, "Live and Let map fix ran " + new Date() + "\n", StandardCharsets.UTF_8);
    }

    // plain copy, used for the backup
    static void copyTree(Path from, Path to, boolean overwrite) throws IOException {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path src : (Iterable<Path>) s::iterator) {
                Path dst = to.resolve(from.relativize(src).toString());
                if (Files.isDirectory(src)) Files.createDirectories(dst);
                else if (overwrite || !Files.exists(dst)) Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
    }

    // returns {files copied, waypoint files merged}
    static int[] mergeTree(Path from, Path to, boolean worldMap) throws IOException {
        int[] n = new int[2];
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path src, BasicFileAttributes a) throws IOException {
                Path dst = to.resolve(from.relativize(src).toString());
                if (!Files.exists(dst)) {
                    Files.copy(src, dst, StandardCopyOption.COPY_ATTRIBUTES); n[0]++;
                } else if (worldMap) {
                    if (a.size() > Files.size(dst)) {
                        Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES); n[0]++;
                    }
                } else if (src.getFileName().toString().endsWith(".txt")) {
                    if (mergeWaypoints(src, dst)) n[1]++;
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return n;
    }

    static boolean mergeWaypoints(Path oldFile, Path newFile) throws IOException {
        List<String> cur = Files.readAllLines(newFile, StandardCharsets.UTF_8);
        Set<String> have = new HashSet<>(cur);
        List<String> add = new ArrayList<>();
        for (String line : Files.readAllLines(oldFile, StandardCharsets.UTF_8)) {
            if (line.startsWith("waypoint:") && !have.contains(line)) { add.add(line); have.add(line); }
        }
        if (add.isEmpty()) return false;
        List<String> out = new ArrayList<>(cur);
        out.addAll(add);
        Files.write(newFile, out, StandardCharsets.UTF_8);
        return true;
    }

    // for testing: java llmapfix.MapMigration <instance folder>
    public static void main(String[] args) {
        run(Paths.get(args[0]), System.out::println);
    }
}
