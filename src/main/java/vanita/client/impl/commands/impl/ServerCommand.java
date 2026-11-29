package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import vanita.client.impl.commands.Command;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * .server shows what the server tells about itself: address, brand, version, MOTD, ping, players, the plugins its
 * command tree and channels give away and the anticheat among them. It also asks the server to tab-complete
 * "/version " (the plugin list on Bukkit servers that allow it). .server anticheat runs /version on the anticheat
 * found, a real command the server sees, and its answer with the version comes in the chat.
 */
public class ServerCommand extends Command {

    /** Names an anticheat shows in commands, namespaces, plugin names or channels, and the name to show for it. */
    private static final Map<String, String> ANTICHEATS = Map.ofEntries(
            Map.entry("grim", "Grim"), Map.entry("grimac", "Grim"),
            Map.entry("vulcan", "Vulcan"),
            Map.entry("spartan", "Spartan"),
            Map.entry("matrix", "Matrix"),
            Map.entry("nocheatplus", "NoCheatPlus"), Map.entry("ncp", "NoCheatPlus"),
            Map.entry("aac", "AAC"), Map.entry("aac5", "AAC"),
            Map.entry("intave", "Intave"),
            Map.entry("polar", "Polar"),
            Map.entry("karhu", "Karhu"),
            Map.entry("verus", "Verus"),
            Map.entry("themis", "Themis"),
            Map.entry("negativity", "Negativity"),
            Map.entry("godseye", "GodsEye"),
            Map.entry("horizon", "Horizon"),
            Map.entry("kauri", "Kauri"),
            Map.entry("anticheatreloaded", "AntiCheatReloaded"),
            Map.entry("wraith", "Wraith"),
            Map.entry("vulcanac", "Vulcan"),
            Map.entry("foxaddition", "FoxAddition"),
            Map.entry("lightanticheat", "LightAntiCheat"),
            Map.entry("anticheatlite", "AntiCheatLite"));

    /** The id of the tab-complete request for "/version ", to pick its answer out. */
    private static final int REQUEST_ID = 0x5E7;
    private static Events.Handler<PacketEvent.Receive> waiting;

    public ServerCommand() {
        super("server", "Show the server's brand, version, plugins and anticheat");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("anticheat").executes(c -> anticheatVersion()))
                .executes(c -> info()));
    }

    private static int info() {
        ClientPacketListener connection = MC.getConnection();
        if (connection == null) return 0;
        if (MC.isLocalServer()) {
            ChatUtil.sendInfo("Singleplayer (integrated server), brand " + ChatFormatting.GRAY + connection.serverBrand());
            return 1;
        }
        ServerData data = MC.getCurrentServer();
        if (data != null) {
            ChatUtil.sendInfo("Address " + ChatFormatting.GRAY + data.ip);
            if (data.version != null) ChatUtil.sendInfo("Version " + ChatFormatting.GRAY + data.version.getString() + " (protocol " + data.protocol + ")");
            if (data.motd != null) ChatUtil.sendInfo("MOTD " + ChatFormatting.GRAY + data.motd.getString().replace('\n', ' '));
            if (data.ping > 0) ChatUtil.sendInfo("Ping " + ChatFormatting.GRAY + data.ping + "ms");
        }
        ChatUtil.sendInfo("Brand " + ChatFormatting.GRAY + connection.serverBrand());
        ChatUtil.sendInfo("Players " + ChatFormatting.GRAY + connection.getOnlinePlayers().size());

        List<String> commands = rootCommands(connection);
        Set<String> plugins = namespaces(commands);
        List<String> channels = channels();
        Set<String> channelNamespaces = namespaces(channels);
        ChatUtil.sendInfo("Plugins (commands) " + ChatFormatting.GRAY + (plugins.isEmpty() ? "none shown" : String.join(", ", plugins)));
        if (!channelNamespaces.isEmpty()) ChatUtil.sendInfo("Channels " + ChatFormatting.GRAY + String.join(", ", channelNamespaces));

        List<String> names = new ArrayList<>(commands);
        names.addAll(plugins);
        names.addAll(channelNamespaces);
        Set<String> found = anticheats(names);
        ChatUtil.sendInfo("Anticheat " + ChatFormatting.GRAY + (found.isEmpty() ? "none shown (it may be hidden)" : String.join(", ", found)));

        askVersionCompletion(connection);
        return 1;
    }

    /** /version on the anticheat found: the server answers in the chat with its version, if it lets you. */
    private static int anticheatVersion() {
        ClientPacketListener connection = MC.getConnection();
        if (connection == null) return 0;
        List<String> commands = rootCommands(connection);
        List<String> names = new ArrayList<>(commands);
        names.addAll(namespaces(commands));
        names.addAll(namespaces(channels()));
        Set<String> found = anticheats(names);
        if (found.isEmpty()) {
            ChatUtil.sendError("No anticheat shown by the server; .server lists what it gives away");
            return 0;
        }
        for (String anticheat : found) {
            ChatUtil.sendInfo("Sending /version " + anticheat + ", the answer comes in the chat");
            connection.sendCommand("version " + anticheat);
        }
        return 1;
    }

    /** Asks the server to tab-complete "/version ": Bukkit servers that allow it answer with the plugin names. */
    private static void askVersionCompletion(ClientPacketListener connection) {
        if (waiting != null) Events.off(waiting);
        waiting = Events.on(PacketEvent.Receive.class, event -> {
            if (!(event.packet() instanceof ClientboundCommandSuggestionsPacket answer) || answer.id() != REQUEST_ID) return;
            event.cancel();
            Events.off(waiting);
            waiting = null;
            List<String> plugins = answer.suggestions().stream().map(ClientboundCommandSuggestionsPacket.Entry::text).toList();
            MC.execute(() -> {
                if (plugins.isEmpty()) {
                    ChatUtil.sendInfo("Plugins (/version) " + ChatFormatting.GRAY + "hidden");
                    return;
                }
                ChatUtil.sendInfo("Plugins (/version) " + ChatFormatting.GRAY + String.join(", ", plugins));
                Set<String> found = anticheats(plugins);
                if (!found.isEmpty()) ChatUtil.sendInfo("Anticheat (/version) " + ChatFormatting.GRAY + String.join(", ", found));
            });
        });
        connection.send(new ServerboundCommandSuggestionPacket(REQUEST_ID, "/version "));
    }

    private static List<String> rootCommands(ClientPacketListener connection) {
        List<String> names = new ArrayList<>();
        for (CommandNode<?> node : connection.getCommands().getRoot().getChildren()) names.add(node.getName());
        return names;
    }

    /** The channels the server said it listens on (minecraft:register). */
    private static List<String> channels() {
        try {
            return ClientPlayNetworking.getSendable().stream().map(Object::toString).toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** The namespaces before ':' ("worldedit:/pos1" → worldedit), minecraft and the like left out. */
    static Set<String> namespaces(Collection<String> names) {
        Set<String> out = new TreeSet<>();
        for (String name : names) {
            int colon = name.indexOf(':');
            if (colon <= 0) continue;
            String namespace = name.substring(0, colon).toLowerCase(Locale.ROOT);
            if (namespace.equals("minecraft") || namespace.equals("bukkit") || namespace.equals("paper")
                    || namespace.equals("spigot") || namespace.equals("velocity") || namespace.equals("fabric")
                    || namespace.equals("c")) continue;
            out.add(namespace);
        }
        return out;
    }

    /** The anticheats among command, plugin and namespace names. */
    static Set<String> anticheats(Collection<String> names) {
        Set<String> out = new TreeSet<>();
        for (String name : names) {
            String key = name.toLowerCase(Locale.ROOT);
            int colon = key.indexOf(':');
            if (colon > 0) key = key.substring(0, colon);
            String anticheat = ANTICHEATS.get(key.replace("-", "").replace("_", "").replace(" ", ""));
            if (anticheat != null) out.add(anticheat);
        }
        return out;
    }
}
