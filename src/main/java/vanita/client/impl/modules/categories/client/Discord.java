package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import com.google.gson.JsonObject;
import net.minecraft.client.multiplayer.ServerData;
import vanita.client.impl.discord.DiscordIpc;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.log.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Shows Vanita as the Discord activity, with the animated moon as its picture. Discord animates a large image only when
 * it is a link straight to a GIF; an asset uploaded on the developer portal never moves.
 * <p>
 * The lines on (Text, Nick, Server, UUID, in that order) fill the activity: the first is its top line, the others share
 * the second.
 */
@AutoService(Module.class)
public class Discord extends Module {
    static final long APP_ID = 1545993814186000525L;
    static final String DEFAULT_IMAGE = "https://i.imgur.com/3vaLwv5.gif";
    static final int MAX_LINE = 128;
    private static final long UPDATE_SECONDS = 5;
    private static final long RETRY_MS = 15_000;

    public enum Since { Game, Server }

    public final StringSetting image = str("Image", "Link straight to a .gif/.png, or the name of an asset of the app (vanita)", DEFAULT_IMAGE);
    public final StringSetting text = str("Text", "A line of your own; empty shows none", "");
    public final BooleanSetting nick = bool("Nick", "Shows your Minecraft name", false);
    public final BooleanSetting server = bool("Server", "Shows the server you play on", false);
    public final BooleanSetting uuid = bool("UUID", "Shows your Minecraft UUID", false);
    public final BooleanSetting head = bool("Head", "Your skin's head in the corner of the picture (from mc-heads.net); hover shows your nick", false);
    public final BooleanSetting playtime = bool("Playtime", "Shows the time played", true);
    public final EnumSetting<Since> since = enm("Since", "Game: since the game opened. Server: since you joined the world you are in",
            () -> playtime.get(), Since.Game);

    private final long gameStartMs = System.currentTimeMillis();
    private ScheduledExecutorService worker;
    // only the worker thread touches these
    private DiscordIpc ipc;
    private JsonObject shown;
    private long nextTryMs;
    private String placeKey;
    private long placeSinceMs;

    /** What the game shows now, read on the game thread. */
    private record Snapshot(String name, UUID uuid, String place, String placeKey) {}

    public Discord() {
        super("Discord", "Shows Vanita as your Discord activity, with the animated moon", Category.CLIENT);
        image.onChange(val -> triggerUpdate());
        text.onChange(val -> triggerUpdate());
        nick.onChange(val -> triggerUpdate());
        server.onChange(val -> triggerUpdate());
        uuid.onChange(val -> triggerUpdate());
        head.onChange(val -> triggerUpdate());
        playtime.onChange(val -> triggerUpdate());
    }

    public void triggerUpdate() {
        if (!isEnabled()) return;
        ScheduledExecutorService w = worker;
        if (w != null && !w.isShutdown()) {
            w.execute(this::update);
        }
    }

    @Override
    public void onEnable() {
        if (worker != null) return;
        worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "Vanita Discord RPC");
            thread.setDaemon(true);
            return thread;
        });
        worker.scheduleWithFixedDelay(this::update, 0, UPDATE_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void onDisable() {
        ScheduledExecutorService old = worker;
        worker = null;
        if (old == null) return;
        old.execute(this::disconnect);
        old.shutdown();
    }

    private void update() {
        try {
            JsonObject activity = build(snapshot(), System.currentTimeMillis());
            if (ipc == null) {
                long now = System.currentTimeMillis();
                if (now < nextTryMs) return;
                nextTryMs = now + RETRY_MS;
                ipc = DiscordIpc.connect(APP_ID);
                shown = null;
            }
            if (activity.equals(shown)) return;
            ipc.setActivity(activity);
            shown = activity;
        } catch (Exception e) {
            Log.debug("Discord RPC: {}", e.toString());
            if (ipc != null) ipc.close();
            ipc = null;
        }
    }

    private JsonObject build(Snapshot now, long nowMs) {
        String key = now == null ? null : now.placeKey();
        if (!Objects.equals(key, placeKey) || placeSinceMs == 0) {
            placeKey = key;
            placeSinceMs = nowMs;
        }
        List<String> lines = new ArrayList<>();
        lines.add(text.get());
        if (now != null) {
            if (nick.get()) lines.add(now.name());
            if (server.get()) lines.add(now.place());
            if (uuid.get() && now.uuid() != null) lines.add("UUID " + now.uuid());
        }
        long start = !playtime.get() ? 0 : since.get() == Since.Server ? placeSinceMs : gameStartMs;
        String headUrl = head.get() && now != null && now.uuid() != null ? "https://mc-heads.net/avatar/" + now.uuid() + "/64" : null;
        return activity(image.get(), lines, start, headUrl, now == null ? null : now.name());
    }

    private void disconnect() {
        if (ipc == null) return;
        try {
            ipc.setActivity(null);
        } catch (Exception ignored) {
        }
        ipc.close();
        ipc = null;
        shown = null;
    }

    private static Snapshot snapshot() {
        try {
            return MC.submit(() -> {
                String name = MC.getUser().getName();
                UUID id = MC.getUser().getProfileId();
                if (MC.level == null) return new Snapshot(name, id, "In the menus", null);
                ServerData data = MC.getCurrentServer();
                if (MC.getSingleplayerServer() != null || data == null) return new Snapshot(name, id, "Singleplayer", "singleplayer");
                return new Snapshot(name, id, "Playing on " + data.ip, "server:" + data.ip);
            }).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The activity Discord shows. The lines that are not blank fill it: the first on top, the rest joined below. A start
     * of 0 hides the timer; a null small image shows none.
     */
    static JsonObject activity(String image, List<String> lines, long startMs, String smallImage, String smallText) {
        JsonObject activity = new JsonObject();
        activity.addProperty("type", 0);
        activity.addProperty("status_display_type", 0);
        List<String> shown = new ArrayList<>();
        for (String line : lines) {
            if (line != null && line.trim().length() >= 2) shown.add(line.trim());
        }
        if (!shown.isEmpty()) activity.addProperty("details", clip(shown.getFirst()));
        if (shown.size() > 1) activity.addProperty("state", clip(String.join(" • ", shown.subList(1, shown.size()))));
        if (startMs > 0) {
            JsonObject timestamps = new JsonObject();
            timestamps.addProperty("start", startMs);
            activity.add("timestamps", timestamps);
        }
        String picture = Objects.requireNonNullElse(image, "").trim();
        if (!picture.isEmpty() || smallImage != null) {
            JsonObject assets = new JsonObject();
            if (!picture.isEmpty()) {
                assets.addProperty("large_image", picture);
                assets.addProperty("large_text", "Vanita");
            }
            if (smallImage != null) {
                assets.addProperty("small_image", smallImage);
                if (smallText != null && smallText.length() >= 2) assets.addProperty("small_text", clip(smallText));
            }
            activity.add("assets", assets);
        }
        activity.addProperty("instance", false);
        return activity;
    }

    private static String clip(String line) {
        return line.length() <= MAX_LINE ? line : line.substring(0, MAX_LINE - 1) + "…";
    }
}
