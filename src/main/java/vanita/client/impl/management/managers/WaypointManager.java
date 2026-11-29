package vanita.client.impl.management.managers;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import vanita.client.EntryPoint;
import vanita.client.impl.management.waypoints.Waypoint;
import vanita.client.impl.management.waypoints.WaypointFile;
import vanita.client.impl.management.waypoints.WaypointList;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The waypoints, kept in {@code <gameDir>/vanita/waypoints.json} and saved on every change. Client thread. */
public class WaypointManager {
    private final Path file = Minecraft.getInstance().gameDirectory.toPath()
            .resolve(EntryPoint.MOD_ID).resolve("waypoints.json");
    private WaypointList list = new WaypointList();

    public void load() {
        try {
            WaypointFile.Loaded loaded = WaypointFile.load(file);
            list = loaded.list();
            if (loaded.recovered()) {
                Log.warn("waypoints.json was unreadable; moved to waypoints.json.broken and started empty");
            }
        } catch (IOException e) {
            Log.error("Could not read waypoints.json, starting with no waypoints", e);
            list = new WaypointList();
        }
    }

    /** False when the name is blank or this server already has it; nothing is saved then. */
    public boolean add(Waypoint waypoint) {
        if (!list.add(waypoint)) return false;
        save();
        return true;
    }

    public boolean remove(String name, String server) {
        if (!list.remove(name, server)) return false;
        save();
        return true;
    }

    public boolean rename(String name, String server, String to) {
        if (!list.rename(name, server, to)) return false;
        save();
        return true;
    }

    /** The new visibility, or empty when there is no such waypoint. */
    public Optional<Boolean> toggle(String name, String server) {
        Optional<Boolean> visible = list.toggle(name, server);
        if (visible.isPresent()) save();
        return visible;
    }

    public List<Waypoint> all() {
        return list.all();
    }

    /** The waypoints of the server being played on; none outside a world. */
    public List<Waypoint> here() {
        return MC.level == null ? List.of() : list.of(server());
    }

    public String nextName(String base) {
        return list.nextName(base, server());
    }

    /** The key of the server being played on: its address, or "singleplayer". */
    public static String server() {
        ServerData current = MC.getCurrentServer();
        return Waypoint.serverKey(MC.getSingleplayerServer() != null || current == null ? null : current.ip);
    }

    /** "overworld", "nether" or "end" for the player's dimension; null outside a world or in a modded one. */
    public static String dimension() {
        if (MC.level == null) return null;
        ResourceKey<Level> key = MC.level.dimension();
        if (key == Level.OVERWORLD) return "overworld";
        if (key == Level.NETHER) return "nether";
        if (key == Level.END) return "end";
        return null;
    }

    /** A failed save keeps the change in memory until the game closes. */
    private void save() {
        try {
            WaypointFile.save(file, list);
        } catch (IOException e) {
            Log.error("Could not save waypoints.json", e);
            ChatUtil.sendError("Could not save waypoints.json; the change lasts until you quit");
        }
    }
}
