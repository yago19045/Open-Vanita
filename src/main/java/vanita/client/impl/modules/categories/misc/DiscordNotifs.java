package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.client.multiplayer.ServerData;
import vanita.client.EntryPoint;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's DiscordNotifs: sends chat to your Discord webhook (set with .webhook set &lt;url&gt;, kept in
 * vanita/webhook.json): private messages, your queue position, being disconnected and, with ChatMessages, all chat.
 * Lines are gathered and sent at most once per Timeout, in one code block.
 */
@AutoService(Module.class)
public class DiscordNotifs extends Module {
    public final NumberSetting timeout = num("Timeout", "Time between webhook messages", 1, 10, 1, 0.5, null, null).withSuffix("s");
    public final BooleanSetting timestamp = bool("Timestamp", "Puts the time before each line", false);
    public final BooleanSetting queue = bool("Queue", "Your position in the queue", true);
    public final BooleanSetting disconnect = bool("Disconnect", "When you get disconnected", true);
    public final BooleanSetting dm = bool("DM", "Private messages", true);
    public final BooleanSetting chatMessages = bool("ChatMessages", "All chat", false);
    public final BooleanSetting ignoreVanita = bool("IgnoreVanita", "Not the client's own messages", true);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Path FILE = MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("webhook.json");

    private static String webhook;
    private final List<String> pending = new ArrayList<>();
    private long lastSend;
    private String lastQueue;
    private ServerData server;

    public DiscordNotifs() {
        super("DiscordNotifs", "Sends chat messages to your Discord webhook", Category.MISC);
        listen(DisconnectEvent.class, e -> {
            if (disconnect.get() && server != null) add("You have been disconnected from " + server.ip + "!");
            server = null;
        });
    }

    @Override
    public void onEnable() {
        lastSend = System.currentTimeMillis();
        if (webhook().isEmpty()) {
            ChatUtil.sendError("You don't have a webhook URL set. Set one with " + Manager.COMMAND.getPrefix() + "webhook set <url>");
        }
    }

    @Override
    public void onDisable() {
        pending.clear();
    }

    /** The webhook URL, read from vanita/webhook.json the first time; empty when none is set. */
    public static String webhook() {
        if (webhook == null) {
            webhook = "";
            try {
                if (Files.exists(FILE)) {
                    JsonObject json = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (json.has("url")) webhook = json.get("url").getAsString();
                }
            } catch (IOException | RuntimeException e) {
                Log.error("Could not read webhook.json", e);
            }
        }
        return webhook;
    }

    /** WebhookCommand: saves the URL ("" to clear it); false when it could not be written. */
    public static boolean setWebhook(String url) {
        webhook = url;
        JsonObject json = new JsonObject();
        json.addProperty("url", url);
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, json.toString(), StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            Log.error("Could not save webhook.json", e);
            return false;
        }
    }

    @Override
    public void onTick() {
        if (MC.level != null && MC.getCurrentServer() != null) server = MC.getCurrentServer();
        if (pending.isEmpty() || webhook().isEmpty() || System.currentTimeMillis() - lastSend < timeout.getDouble() * 1000) return;
        lastSend = System.currentTimeMillis();
        StringBuilder text = new StringBuilder();
        String time = "[" + TIME.format(LocalTime.now()) + "] ";
        int sent = 0;
        for (String line : pending) {
            if (text.length() > 1900) break;
            if (timestamp.get()) text.append(time);
            text.append(line).append('\n');
            sent++;
        }
        pending.subList(0, sent).clear();
        text.setLength(text.length() - 1);
        post("```" + text.toString().replace("```", "'''") + "```");
    }

    private static void post(String content) {
        String url = webhook();
        JsonObject json = new JsonObject();
        json.addProperty("content", content);
        Util.ioPool().execute(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder(new URI(url))
                        .header("Content-Type", "application/json")
                        .header("User-Agent", "Vanita")
                        .timeout(Duration.ofSeconds(10))
                        .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                        .build();
                HTTP.send(request, HttpResponse.BodyHandlers.discarding());
            } catch (Exception e) {
                Log.warn("DiscordNotifs could not reach the webhook: " + e.getMessage());
            }
        });
    }

    /** MixinChatComponent: a new chat line; {@code ours} when the client itself wrote it. */
    public static void onMessage(String text, boolean ours) {
        DiscordNotifs module = Manager.MODULE.get(DiscordNotifs.class);
        if (module == null || !module.isEnabled() || text == null || webhook().isEmpty()) return;
        if (ours && module.ignoreVanita.get()) return;
        if (PMSound.isIncomingWhisper(text)) {
            if (module.dm.get()) module.add(text);
        } else if (text.contains("Position in queue:")) {
            if (module.queue.get() && !text.equals(module.lastQueue)) module.add(text);
            module.lastQueue = text;
        } else if (module.chatMessages.get()) {
            module.add(text);
        }
    }

    private void add(String text) {
        StringBuilder lines = new StringBuilder();
        for (String line : text.split("\n")) {
            if (line.isEmpty()) continue;
            lines.append(ChatFormatting.stripFormatting(line)).append('\n');
        }
        if (lines.length() < 2) return;
        lines.setLength(lines.length() - 1);
        pending.add(lines.toString());
    }
}
