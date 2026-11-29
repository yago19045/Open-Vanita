package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.WaypointManager;
import vanita.client.impl.management.waypoints.Waypoint;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's ;waypoints: add, remove, rename, toggle and list the waypoints the Waypoints module draws. */
public class WaypointsCommand extends Command {
    private static final List<String> DIMENSIONS = List.of("overworld", "nether", "end");

    private static final SuggestionProvider<SharedSuggestionProvider> SERVERS = (c, b) -> SharedSuggestionProvider.suggest(
            Manager.WAYPOINT.all().stream().map(Waypoint::server).distinct().map(StringArgumentType::escapeIfRequired), b);
    private static final SuggestionProvider<SharedSuggestionProvider> NAMES = (c, b) -> {
        String server = StringArgumentType.getString(c, "server");
        return SharedSuggestionProvider.suggest(Manager.WAYPOINT.all().stream().filter(w -> w.server().equalsIgnoreCase(server))
                .map(w -> StringArgumentType.escapeIfRequired(w.name())), b);
    };

    public WaypointsCommand() {
        super("waypoints", "Manage waypoints", "wp");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        LiteralArgumentBuilder<SharedSuggestionProvider> root = LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("add")
                        .then(builder("name", StringArgumentType.string())
                                .executes(c -> addHere(StringArgumentType.getString(c, "name")))
                                .then(builder("x", DoubleArgumentType.doubleArg())
                                        .then(builder("y", DoubleArgumentType.doubleArg())
                                                .then(builder("z", DoubleArgumentType.doubleArg())
                                                        .executes(c -> addAt(c, WaypointManager.dimension()))
                                                        .then(builder("dimension", StringArgumentType.word())
                                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(DIMENSIONS, b))
                                                                .executes(c -> addAt(c, StringArgumentType.getString(c, "dimension"))))))))
                        .executes(c -> usage()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("rename")
                        .then(serverAnd(nameArg()
                                .then(builder("target", StringArgumentType.string())
                                        .executes(c -> rename(server(c), name(c), StringArgumentType.getString(c, "target")))))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("toggle")
                        .then(serverAnd(nameArg().executes(c -> toggle(server(c), name(c))))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("list").executes(c -> list()))
                .executes(c -> usage());
        for (String remove : List.of("remove", "delete", "del")) {
            root.then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(remove)
                    .then(serverAnd(nameArg().executes(c -> remove(server(c), name(c))))));
        }
        dispatcher.register(root);
    }

    /** {@code <server> <name>}, both suggested from the saved waypoints; {@code name} is the finished name node. */
    private static RequiredArgumentBuilder<SharedSuggestionProvider, String> serverAnd(
            RequiredArgumentBuilder<SharedSuggestionProvider, String> name) {
        return builder("server", StringArgumentType.string()).suggests(SERVERS).then(name);
    }

    private static RequiredArgumentBuilder<SharedSuggestionProvider, String> nameArg() {
        return builder("name", StringArgumentType.string()).suggests(NAMES);
    }

    private static String server(CommandContext<SharedSuggestionProvider> c) {
        return StringArgumentType.getString(c, "server");
    }

    private static String name(CommandContext<SharedSuggestionProvider> c) {
        return StringArgumentType.getString(c, "name");
    }

    private int usage() {
        String p = Manager.COMMAND.getPrefix();
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + p + "waypoints add <name> [x y z] [dimension]");
        ChatUtil.sendMessage(ChatFormatting.WHITE + "  " + p + "waypoints <remove|toggle> <server> <name>, rename <server> <name> <new>, list");
        return 1;
    }

    private int addHere(String name) {
        if (MC.player == null) return notInWorld();
        return add(new Waypoint(name, MC.player.getX(), MC.player.getY(), MC.player.getZ(), WaypointManager.dimension(), WaypointManager.server()));
    }

    private int addAt(CommandContext<SharedSuggestionProvider> c, String dimension) {
        if (MC.player == null) return notInWorld();
        String dim = dimension == null ? null : dimension.toLowerCase(Locale.ROOT);
        if (!DIMENSIONS.contains(dim)) {
            ChatUtil.sendError("Unknown dimension: " + dimension + " (overworld, nether or end)");
            return 0;
        }
        return add(new Waypoint(StringArgumentType.getString(c, "name"), DoubleArgumentType.getDouble(c, "x"),
                DoubleArgumentType.getDouble(c, "y"), DoubleArgumentType.getDouble(c, "z"), dim, WaypointManager.server()));
    }

    private int add(Waypoint waypoint) {
        if (waypoint.dimension() == null) {
            ChatUtil.sendError("This dimension can't hold waypoints; give one: overworld, nether or end");
            return 0;
        }
        if (!Manager.WAYPOINT.add(waypoint)) {
            ChatUtil.sendError("Waypoint " + waypoint.name() + " already exists on " + waypoint.server());
            return 0;
        }
        ChatUtil.sendSilentMessage(Component.literal("Waypoint ").append(text(waypoint)).append(" has been created"));
        return 1;
    }

    private int remove(String server, String name) {
        if (!Manager.WAYPOINT.remove(name, server)) return notFound();
        ChatUtil.sendMessage("Waypoint " + name + " has been removed");
        return 1;
    }

    private int rename(String server, String name, String to) {
        if (Manager.WAYPOINT.all().stream().noneMatch(w -> w.is(name, server))) return notFound();
        if (!Manager.WAYPOINT.rename(name, server, to)) {
            ChatUtil.sendError("Waypoint " + to + " already exists on " + server);
            return 0;
        }
        ChatUtil.sendMessage("Waypoint " + name + " has been renamed to " + to);
        return 1;
    }

    private int toggle(String server, String name) {
        Optional<Boolean> visible = Manager.WAYPOINT.toggle(name, server);
        if (visible.isEmpty()) return notFound();
        ChatUtil.sendMessage("Made the waypoint " + name + " " + (visible.get() ? "visible" : "invisible") + ".");
        return 1;
    }

    private int list() {
        List<Waypoint> all = Manager.WAYPOINT.all();
        if (all.isEmpty()) {
            ChatUtil.sendInfo("No waypoints yet");
            return 1;
        }
        MutableComponent line = Component.literal("Waypoints list: ");
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) line.append(", ");
            line.append(text(all.get(i)));
        }
        ChatUtil.sendSilentMessage(line);
        return 1;
    }

    /** The name, with the coordinates, dimension and server on hover. */
    private static Component text(Waypoint w) {
        String info = String.format(Locale.US, "%s's info:\nx: %.1f\ny: %.1f\nz: %.1f\ndimension: %s\nserver: %s",
                w.name(), w.x(), w.y(), w.z(), w.dimension(), w.server());
        return Component.literal(w.name()).withStyle(style -> style.withHoverEvent(
                new HoverEvent.ShowText(Component.literal(info).withStyle(ChatFormatting.GRAY))));
    }

    private static int notFound() {
        ChatUtil.sendMessage("Waypoint not found");
        return 0;
    }

    private static int notInWorld() {
        ChatUtil.sendError("Join a world first");
        return 0;
    }
}
