package vanita.client.impl.management.friends;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** friends.json on disk. Pure: java.nio and Gson only, so it is tested without Minecraft. */
public final class FriendFile {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** {@code recovered}: the file was unreadable and has been moved to {@code <name>.broken}. */
    public record Loaded(FriendList list, boolean recovered) {
    }

    private FriendFile() {}

    public static Loaded load(Path file) throws IOException {
        if (!Files.exists(file)) return new Loaded(new FriendList(), false);
        String text = Files.readString(file, StandardCharsets.UTF_8);
        try {
            JsonElement root = JsonParser.parseString(text);
            if (root.isJsonObject()) return new Loaded(FriendList.fromJson(root.getAsJsonObject()), false);
        } catch (JsonParseException ignored) {
            // Handled below, the same way as a root that is not an object.
        }
        Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        return new Loaded(new FriendList(), true);
    }

    public static void save(Path file, FriendList list) throws IOException {
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(file, GSON.toJson(list.toJson()), StandardCharsets.UTF_8);
    }
}
