package vanita.client.impl.gui.games;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The games' best scores, as {@code {"snake": 42, ...}}; read on first use, written on every new best. */
public final class GameScores {

    private final Path file;
    private final Map<String, Integer> best = new LinkedHashMap<>();
    private boolean loaded;

    public GameScores(Path file) {
        this.file = file;
    }

    /** {@code <gameDir>/vanita/games.json}. */
    public static GameScores standard() {
        return new GameScores(MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("games.json"));
    }

    public boolean has(String key) {
        load();
        return best.containsKey(key);
    }

    /** The best for {@code key}, or 0 before there is one. */
    public int best(String key) {
        load();
        return best.getOrDefault(key, 0);
    }

    /** Keeps {@code value} if it beats the best (lower beats higher when {@code lowerIsBetter}); true if it did. */
    public boolean submit(String key, int value, boolean lowerIsBetter) {
        load();
        Integer old = best.get(key);
        boolean beats = old == null || (lowerIsBetter ? value < old : value > old);
        if (!beats) return false;
        best.put(key, value);
        save();
        return true;
    }

    /** Stores {@code value} as it is, for settings rather than records. */
    public void set(String key, int value) {
        load();
        best.put(key, value);
        save();
    }

    /** Adds one to a running count, such as games won. */
    public void increment(String key) {
        load();
        best.merge(key, 1, Integer::sum);
        save();
    }

    private void load() {
        if (loaded) return;
        loaded = true;
        if (!Files.isRegularFile(file)) return;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file));
            if (!root.isJsonObject()) return;
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject().entrySet()) {
                if (entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isNumber()) {
                    best.put(entry.getKey(), entry.getValue().getAsInt());
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.error("Could not read the game scores: {}", e.getClass().getSimpleName());
        }
    }

    private void save() {
        JsonObject root = new JsonObject();
        best.forEach(root::addProperty);
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, root.toString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Log.error("Could not save the game scores: {}", e.getClass().getSimpleName());
        }
    }
}
