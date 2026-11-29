package vanita.client.impl.seedmap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * {@code <gameDir>/vanita/seedmap.json}: the seed typed for each server and the structure types hidden on the map.
 * Seeds are never logged; errors name only the exception class.
 */
public final class SeedStore {

    private final Path file;
    private final Map<String, Long> seeds = new HashMap<>();
    private final EnumSet<StructureType> hidden = EnumSet.noneOf(StructureType.class);

    public SeedStore(Path file) {
        this.file = file;
        load();
    }

    public static SeedStore standard() {
        return new SeedStore(MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("seedmap.json"));
    }

    /** The seed typed for {@code server} (its address), or null. */
    public Long seed(String server) {
        return seeds.get(key(server));
    }

    /** Remembers {@code seed} for {@code server}; null forgets it. */
    public void seed(String server, Long seed) {
        if (seed == null) seeds.remove(key(server));
        else seeds.put(key(server), seed);
        save();
    }

    public boolean shown(StructureType type) {
        return !hidden.contains(type);
    }

    public void shown(StructureType type, boolean on) {
        if (on) hidden.remove(type);
        else hidden.add(type);
        save();
    }

    public void showAll(boolean on) {
        hidden.clear();
        if (!on) hidden.addAll(EnumSet.allOf(StructureType.class));
        save();
    }

    private static String key(String server) {
        return server.trim().toLowerCase(Locale.ROOT);
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (root.get("seeds") instanceof JsonObject saved) {
                for (Map.Entry<String, JsonElement> e : saved.entrySet()) seeds.put(e.getKey(), Long.parseLong(e.getValue().getAsString()));
            }
            if (root.get("hidden") instanceof JsonArray types) {
                for (JsonElement type : types) {
                    try {
                        hidden.add(StructureType.valueOf(type.getAsString()));
                    } catch (IllegalArgumentException ignored) {
                        // A type from another version: drop it.
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.error("Could not read the SeedMap file: {}", e.getClass().getSimpleName());
            seeds.clear();
            hidden.clear();
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            JsonObject saved = new JsonObject();
            seeds.forEach((server, seed) -> saved.addProperty(server, Long.toString(seed)));
            root.add("seeds", saved);
            JsonArray types = new JsonArray();
            for (StructureType type : hidden) types.add(type.name());
            root.add("hidden", types);
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, root.toString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Log.error("Could not save the SeedMap file: {}", e.getClass().getSimpleName());
        }
    }
}
