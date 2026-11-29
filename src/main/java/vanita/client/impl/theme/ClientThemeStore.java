package vanita.client.impl.theme;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vanita.client.impl.util.log.Log;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The client theme in use, kept in {@code <game dir>/vanita/client-theme.json}. CUSTOM until {@link #init}. */
public final class ClientThemeStore {
    private static volatile ClientTheme active = ClientTheme.CUSTOM;

    private ClientThemeStore() {}

    public static ClientTheme active() {
        return active;
    }

    /** Switches for this session only, without saving. */
    public static void use(ClientTheme theme) {
        if (theme != null) active = theme;
    }

    /** Switches and saves the choice. */
    public static void set(ClientTheme theme) {
        if (theme == null) return;
        active = theme;
        save(file(), theme);
    }

    /** Reads the saved theme; called once at startup. */
    public static void init() {
        active = load(file());
    }

    private static Path file() {
        return MC.gameDirectory.toPath().resolve("vanita/client-theme.json");
    }

    /** The theme saved in {@code file}; CUSTOM when it is missing, unreadable or names no theme. */
    static ClientTheme load(Path file) {
        if (!Files.isRegularFile(file)) return ClientTheme.CUSTOM;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file));
            if (!root.isJsonObject()) return ClientTheme.CUSTOM;
            JsonElement name = root.getAsJsonObject().get("theme");
            if (name == null || !name.isJsonPrimitive()) return ClientTheme.CUSTOM;
            return ClientTheme.valueOf(name.getAsString().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            Log.warn("Client theme could not be loaded, using Custom: {}", e.toString());
            return ClientTheme.CUSTOM;
        }
    }

    /** Writes {@code {"theme":"NAME"}} through a temporary file, so a crash never leaves half a file. */
    static void save(Path file, ClientTheme theme) {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("theme", theme.name());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, root.toString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Log.error("Client theme could not be saved: {}", e.toString());
        }
    }
}
