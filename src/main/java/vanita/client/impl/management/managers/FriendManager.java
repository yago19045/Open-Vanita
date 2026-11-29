package vanita.client.impl.management.managers;

import net.minecraft.client.Minecraft;
import vanita.client.EntryPoint;
import vanita.client.impl.management.friends.FriendFile;
import vanita.client.impl.management.friends.FriendList;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** The friend list, kept in {@code <gameDir>/vanita/friends.json} and saved on every change. Client thread. */
public class FriendManager {
    private final Path file = Minecraft.getInstance().gameDirectory.toPath()
            .resolve(EntryPoint.MOD_ID).resolve("friends.json");
    private FriendList list = new FriendList();

    public void load() {
        try {
            FriendFile.Loaded loaded = FriendFile.load(file);
            list = loaded.list();
            if (loaded.recovered()) {
                Log.warn("friends.json was unreadable; moved to friends.json.broken and started empty");
            }
        } catch (IOException e) {
            Log.error("Could not read friends.json, starting with no friends", e);
            list = new FriendList();
        }
    }

    /** False when the name is invalid or already a friend; nothing is saved then. */
    public boolean add(String name) {
        if (!list.add(name)) return false;
        save();
        return true;
    }

    public boolean remove(String name) {
        if (!list.remove(name)) return false;
        save();
        return true;
    }

    public boolean contains(String name) {
        return list.contains(name);
    }

    public List<String> names() {
        return list.names();
    }

    /** A failed save keeps the change in memory until the game closes. */
    private void save() {
        try {
            FriendFile.save(file, list);
        } catch (IOException e) {
            Log.error("Could not save friends.json", e);
            ChatUtil.sendError("Could not save friends.json; the change lasts until you quit");
        }
    }
}
