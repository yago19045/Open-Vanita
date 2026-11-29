package vanita.client.impl.management.configs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * The configs folder: one folder per {@link ConfigType}, each holding {@code <name>.json} files. This is the
 * filesystem boundary: callers check names with {@link #validName(String)} before saving or renaming.
 */
public final class ConfigFiles {

    public record Entry(ConfigType type, String name, Path path, long modified) {}

    private static final String EXTENSION = ".json";
    /** Characters Windows does not allow in a file name; '/' and '\' would also leave the folder. */
    private static final String FORBIDDEN = "/\\:*?\"<>|";

    private final Path root;

    public ConfigFiles(Path root) {
        this.root = root;
    }

    /**
     * Any name that stays one file in its folder on every OS: not blank, none of {@code / \ : * ? " < > |} or control
     * characters, no "..", and no trailing dot or space (Windows drops those). Accents, '+', '!', '(' and '#' are fine,
     * as configs from before the type folders may use them.
     */
    public static boolean validName(String name) {
        if (name == null || name.isBlank()) return false;
        if (name.contains("..") || name.endsWith(".") || name.endsWith(" ")) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || FORBIDDEN.indexOf(c) >= 0) return false;
        }
        return true;
    }

    public void createDirectories() throws IOException {
        for (ConfigType type : ConfigType.values()) Files.createDirectories(dir(type));
    }

    public Path root() {
        return root;
    }

    public Path dir(ConfigType type) {
        return root.resolve(type.folder());
    }

    public Path file(ConfigType type, String name) {
        return dir(type).resolve(name + EXTENSION);
    }

    public boolean exists(ConfigType type, String name) {
        return Files.isRegularFile(file(type, name));
    }

    public List<String> names(ConfigType type) {
        return entries(type).stream().map(Entry::name).toList();
    }

    /**
     * {@code type}'s configs, or every type's (in type order) when null; by name within a type. Lenient, as it feeds
     * the GUI: a folder that cannot be listed counts as empty instead of throwing.
     */
    public List<Entry> entries(ConfigType type) {
        List<Entry> out = new ArrayList<>();
        for (ConfigType t : ConfigType.values()) {
            if (type != null && t != type) continue;
            List<Path> paths;
            try {
                paths = jsonFiles(dir(t));
            } catch (IOException e) {
                continue;
            }
            for (Path path : paths) {
                long modified;
                try {
                    modified = Files.getLastModifiedTime(path).toMillis();
                } catch (IOException e) {
                    modified = 0;
                }
                out.add(new Entry(t, baseName(path), path, modified));
            }
        }
        out.sort(Comparator.comparing((Entry e) -> e.type().ordinal()).thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /**
     * Configs from before the type folders ({@code configs/<name>.json}) move into all/. One whose name all/ already
     * has stays where it is; those names are returned. Failing to list configs/ throws instead of moving nothing.
     */
    public List<String> migrate() throws IOException {
        List<String> left = new ArrayList<>();
        for (Path loose : jsonFiles(root)) {
            String name = baseName(loose);
            Path target = file(ConfigType.ALL, name);
            if (Files.exists(target)) {
                left.add(name);
                continue;
            }
            Files.move(loose, target);
        }
        return left;
    }

    public boolean delete(ConfigType type, String name) throws IOException {
        return Files.deleteIfExists(file(type, name));
    }

    /**
     * False when {@code from} is missing or {@code to} is taken. A rename that only changes case goes through a
     * temporary name: on a case-insensitive file system {@code to} is the same file as {@code from}, so it "exists".
     */
    public boolean rename(ConfigType type, String from, String to) throws IOException {
        if (!exists(type, from)) return false;
        Path source = file(type, from);
        Path target = file(type, to);
        if (exists(type, to)) {
            if (from.equals(to) || !from.equalsIgnoreCase(to) || !Files.isSameFile(source, target)) return false;
            Path temp = file(type, from + ".renaming");
            Files.move(source, temp);
            Files.move(temp, target);
            return true;
        }
        Files.move(source, target);
        return true;
    }

    private static List<Path> jsonFiles(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(EXTENSION)).toList();
        }
    }

    public static String baseName(Path path) {
        String file = path.getFileName().toString();
        return file.substring(0, file.length() - EXTENSION.length());
    }
}
