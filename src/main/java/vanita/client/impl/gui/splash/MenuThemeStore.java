package vanita.client.impl.gui.splash;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vanita.client.impl.util.log.Log;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The menu theme in use, kept in {@code <game dir>/vanita/menu-theme.json}. Render thread. */
public final class MenuThemeStore {
    private static MenuTheme active;

    private MenuThemeStore() {}

    /** The theme in use; read from disk on the first call. */
    public static MenuTheme active() {
        if (active == null) active = load(file());
        return active;
    }

    /** Switches theme and saves the choice. */
    public static void set(MenuTheme theme) {
        if (theme == null) return;
        active = theme;
        save(file(), theme);
    }

    private static Path file() {
        return MC.gameDirectory.toPath().resolve("vanita/menu-theme.json");
    }

    /** The theme saved in {@code file}; Forest when it is missing, unreadable or names no theme. */
    static MenuTheme load(Path file) {
        if (!Files.isRegularFile(file)) return MenuTheme.FOREST;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file));
            if (!root.isJsonObject()) return MenuTheme.FOREST;
            JsonElement name = root.getAsJsonObject().get("theme");
            if (name == null || !name.isJsonPrimitive()) return MenuTheme.FOREST;
            return MenuTheme.valueOf(name.getAsString().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return MenuTheme.FOREST;
        }
    }

    /** Writes {@code {"theme":"NAME"}} through a temporary file, so a crash never leaves half a file. */
    static void save(Path file, MenuTheme theme) {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("theme", theme.name());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, root.toString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Log.error("Menu theme could not be saved: {}", e.toString());
        }
    }
}
