package vanita.client.impl.management.managers;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import lombok.Getter;
import lombok.Setter;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import vanita.client.impl.commands.Command;
import vanita.client.impl.commands.impl.CityBreakCommand;
import vanita.client.impl.commands.impl.ConfigCommand;
import vanita.client.impl.commands.impl.DefaultsCommand;
import vanita.client.impl.commands.impl.DrawnCommand;
import vanita.client.impl.commands.impl.FakePlayerCommand;
import vanita.client.impl.commands.impl.FakeTickCommand;
import vanita.client.impl.commands.impl.FolderCommand;
import vanita.client.impl.commands.impl.FriendCommand;
import vanita.client.impl.commands.impl.GlintCommand;
import vanita.client.impl.commands.impl.IrcCommand;
import vanita.client.impl.commands.impl.KitCommand;
import vanita.client.impl.commands.impl.ModuleCommand;
import vanita.client.impl.commands.impl.PrefixCommand;
import vanita.client.impl.commands.impl.ServerCommand;
import vanita.client.impl.commands.impl.TeamCommand;
import vanita.client.impl.commands.impl.WaypointsCommand;
import vanita.client.impl.commands.impl.WebhookCommand;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@Setter
@Getter
public class CommandManager {

    public static final List<Command> commands = new ArrayList<>();
    private static final Set<String> moduleCommandNames = new HashSet<>();
    public static CommandDispatcher<SharedSuggestionProvider> dispatcher = new CommandDispatcher<>();
    /** Used until the GUI module, which holds the Prefix setting, exists. */
    private static final String DEFAULT_PREFIX = ".";

    /** The client command prefix, from GUI's Prefix setting. */
    public String getPrefix() {
        return GUI.INSTANCE != null ? GUI.INSTANCE.prefix.get() : DEFAULT_PREFIX;
    }

    /**
     * Null when {@code prefix} can be the command prefix, else why not: it is one character, and not a letter, a space,
     * or / (which belongs to the game's own commands).
     */
    public static String prefixProblem(String prefix) {
        if (prefix == null || prefix.length() != 1) return "The prefix must be a single character";
        char c = prefix.charAt(0);
        if (Character.isLetter(c)) return "The prefix cannot be a letter";
        if (Character.isWhitespace(c)) return "The prefix cannot be a space";
        if (c == '/') return "The prefix cannot be /, the game's own commands use it";
        return null;
    }

    public void initialize() {
        // One command per name of both AntiCheat sets; the command finds the shown module when it runs.
        for (String name : moduleNames(Manager.MODULE.all())) {
            moduleCommandNames.add(name.toLowerCase(java.util.Locale.ROOT));
            add(new ModuleCommand(name));
        }
        add(new CityBreakCommand());
        add(new ConfigCommand());
        add(new DefaultsCommand());
        add(new DrawnCommand());
        add(new FakePlayerCommand());
        add(new FakeTickCommand());
        add(new FolderCommand());
        add(new FriendCommand());
        add(new GlintCommand());
        add(new IrcCommand());
        add(new KitCommand());
        add(new PrefixCommand());
        add(new ServerCommand());
        add(new TeamCommand());
        add(new WaypointsCommand());
        add(new WebhookCommand());

        ClientSendMessageEvents.ALLOW_CHAT.register(this::handleChat);
    }

    /** One name per module command, in registration order: twins of the two AntiCheat sets share one. */
    static List<String> moduleNames(List<Module> modules) {
        Map<String, String> names = new LinkedHashMap<>();
        for (Module module : modules) names.putIfAbsent(module.getName().toLowerCase(java.util.Locale.ROOT), module.getName());
        return List.copyOf(names.values());
    }

    private boolean handleChat(String message) {
        String prefix = getPrefix();
        if (!message.startsWith(prefix)) return true;
        try {
            dispatch(message.substring(prefix.length()));
        } catch (CommandSyntaxException e) {
            ChatUtil.sendError(e.getMessage());
        } catch (Exception e) {
            Log.error("Command error", e);
        }
        return false;
    }

    public static void add(Command command) {
        commands.removeIf(existing -> existing.getName().equals(command.getName()));
        commands.add(command);
        command.registerTo(dispatcher);
    }

    public static void dispatch(String message) throws CommandSyntaxException {
        if (MC.getConnection() != null) {
            ClientSuggestionProvider provider = MC.getConnection().getSuggestionsProvider();
            dispatcher.execute(message, provider);
        }
    }

    public static Command get(String name) {
        for (Command command : commands) {
            if (command.getName().equals(name)) return command;
        }
        return null;
    }

    public static boolean isModuleCommand(String name) {
        return moduleCommandNames.contains(name.toLowerCase(java.util.Locale.ROOT));
    }
}