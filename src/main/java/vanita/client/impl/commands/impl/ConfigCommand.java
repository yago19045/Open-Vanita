package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import vanita.client.impl.commands.Command;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.configs.ConfigFiles;
import vanita.client.impl.management.configs.ConfigType;
import vanita.client.impl.management.configs.CommunityConfigs;
import vanita.client.impl.management.configs.MioConfigImporter;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.keyboard.KeyCodes;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's preset command: {@code .config <type> <save|load|delete|rename|specific|list>}, {@code export}, {@code import}
 * and {@code undo}. Alone it opens the configs page.
 */
public class ConfigCommand extends Command {
    public ConfigCommand() {
        super("config", "Manage configs", "cfg", "preset");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        LiteralArgumentBuilder<SharedSuggestionProvider> root = literalOf(name).executes(context -> open());
        for (ConfigType type : ConfigType.values()) root.then(typeTree(type));
        root.then(literalOf("current").executes(context -> current()));
        root.then(literalOf("export").then(builder("module", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(Manager.MODULE.stream().map(Module::getName), b))
                .executes(context -> export(StringArgumentType.getString(context, "module")))));
        root.then(literalOf("import")
                .executes(context -> importClipboard())
                .then(builder("client", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                Stream.concat(
                                        MioConfigImporter.supportedClients().stream(),
                                        MioConfigImporter.listAvailablePresets().stream()
                                ), b))
                        .executes(context -> listOrImportPreset(StringArgumentType.getString(context, "client")))
                        .then(builder("preset", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        MioConfigImporter.suggestPresets(StringArgumentType.getString(c, "client")), b))
                                .executes(context -> importClient(
                                        StringArgumentType.getString(context, "client"),
                                        StringArgumentType.getString(context, "preset"),
                                        null
                                ))
                                .then(builder("asName", StringArgumentType.string())
                                        .executes(context -> importClient(
                                                StringArgumentType.getString(context, "client"),
                                                StringArgumentType.getString(context, "preset"),
                                                StringArgumentType.getString(context, "asName")
                                        ))
                                )
                        )
                )
        );
        root.then(literalOf("undo").executes(context -> undo()));
        root.then(literalOf("restore").executes(context -> undo()));
        root.then(literalOf("community").executes(context -> open()));
        root.then(literalOf("publish").then(builder("preset", StringArgumentType.string())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(quoted(ConfigType.ALL), b))
                .executes(context -> publishConfig(StringArgumentType.getString(context, "preset"), "Community shared preset"))
                .then(builder("description", StringArgumentType.greedyString())
                        .executes(context -> publishConfig(
                                StringArgumentType.getString(context, "preset"),
                                StringArgumentType.getString(context, "description")
                        )))));
        dispatcher.register(root);
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> typeTree(ConfigType type) {
        return literalOf(type.folder())
                .then(literalOf("list").executes(context -> list(type)))
                .then(literalOf("save").then(builder("preset", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(quoted(type), b))
                        .executes(context -> save(type, StringArgumentType.getString(context, "preset")))))
                .then(literalOf("load").then(builder("preset", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(quoted(type), b))
                        .executes(context -> load(type, StringArgumentType.getString(context, "preset")))))
                .then(literalOf("delete").then(builder("preset", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(quoted(type), b))
                        .executes(context -> delete(type, StringArgumentType.getString(context, "preset")))))
                .then(literalOf("rename").then(builder("preset", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(quoted(type), b))
                        .then(builder("name", StringArgumentType.string())
                                .executes(context -> rename(type, StringArgumentType.getString(context, "preset"), StringArgumentType.getString(context, "name"))))))
                .then(literalOf("specific").then(builder("preset", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(quoted(type), b))
                        .then(builder("targets", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(targets(), b))
                                .executes(context -> specific(type, StringArgumentType.getString(context, "preset"), StringArgumentType.getString(context, "targets"))))));
    }

    private static LiteralArgumentBuilder<SharedSuggestionProvider> literalOf(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static Stream<String> targets() {
        return Stream.concat(Arrays.stream(Module.Category.values()).filter(category -> category != Module.Category.FARM).map(category -> category.name().toLowerCase(Locale.ROOT)),
                Manager.MODULE.stream().map(Module::getName));
    }

    /**
     * Names as the string() argument reads them back: one with a space, an accent or any other character an unquoted
     * string stops at is quoted, so it completes as one argument. Config names never hold '"' or '\'.
     */
    private static Stream<String> quoted(ConfigType type) {
        return Manager.CONFIG.list(type).stream()
                .map(name -> name.chars().allMatch(c -> StringReader.isAllowedInUnquotedString((char) c)) ? name : "\"" + name + "\"");
    }

    /** Replies with an error when {@code name} cannot be a config file name. */
    private static boolean invalidName(String name) {
        if (ConfigFiles.validName(name)) return false;
        ChatUtil.sendError("Invalid config name: " + name);
        return true;
    }

    /** After the chat closes: it would close the GUI too. */
    private int open() {
        MC.schedule(() -> {
            GUIScreen screen = GUIScreen.getInstance();
            screen.showConfigs();
            MC.gui.setScreen(screen);
        });
        return 1;
    }

    private int list(ConfigType type) {
        List<String> configs = Manager.CONFIG.list(type);
        if (configs.isEmpty()) {
            ChatUtil.sendInfo("No " + type.label() + " configs found");
            return 1;
        }
        ChatUtil.sendMessage(ChatFormatting.GRAY + type.label() + " configs (" + configs.size() + "):");
        String current = Manager.CONFIG.getCurrentConfig();
        for (String name : configs) {
            boolean active = type == ConfigType.ALL && name.equalsIgnoreCase(current);
            ChatUtil.sendMessage("  " + (active ? ChatFormatting.GREEN : ChatFormatting.WHITE) + name + (active ? ChatFormatting.GRAY + " (active)" : ""));
        }
        return 1;
    }

    private int current() {
        String current = Manager.CONFIG.getCurrentConfig();
        ChatUtil.sendInfo(ChatFormatting.GRAY + "Current config: " + ChatFormatting.WHITE + (current == null ? "none" : current));
        return 1;
    }

    private int save(ConfigType type, String name) {
        if (invalidName(name)) return 0;
        Manager.CONFIG.save(type, name);
        if (type == ConfigType.ALL) Manager.CONFIG.setCurrentConfig(name);
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Saved " + type.label() + " config " + ChatFormatting.WHITE + name);
        return 1;
    }

    /** False, after telling the user, when the config cannot be used. */
    private static boolean found(ConfigType type, String name) {
        if (invalidName(name)) return false;
        if (Manager.CONFIG.exists(type, name)) return true;
        ChatUtil.sendError("Config not found: " + type.folder() + "/" + name);
        return false;
    }

    private int load(ConfigType type, String name) {
        if (!found(type, name)) return 0;
        if (!Manager.CONFIG.load(type, name)) {
            ChatUtil.sendError("Failed to load config: " + name);
            return 0;
        }
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Loaded " + type.label() + " config " + ChatFormatting.WHITE + name);
        if (type == ConfigType.ALL) reportBinds();
        return 1;
    }

    /** As Mio: after a whole config, which binds it brought. */
    private static void reportBinds() {
        List<String> binds = new ArrayList<>();
        for (Module module : Manager.MODULE.getModules()) {
            int key = module.bind.getKey();
            if (key != -1) binds.add(module.getName() + " - " + KeyCodes.name(key) + " [" + module.bindMode.get() + "]");
        }
        if (!binds.isEmpty()) ChatUtil.sendMessage(ChatFormatting.GRAY + "Binds: " + ChatFormatting.WHITE + String.join(", ", binds));
    }

    /** {@code targets}: categories and/or module names, separated by spaces. */
    private int specific(ConfigType type, String name, String targets) {
        if (!found(type, name)) return 0;
        Set<String> wanted = new HashSet<>();
        for (String t : targets.trim().split("\\s+")) wanted.add(t.toLowerCase(Locale.ROOT));
        int applied = Manager.CONFIG.loadSpecific(type, name, module -> wanted.contains(module.getName().toLowerCase(Locale.ROOT))
                || wanted.contains(module.getCategory().name().toLowerCase(Locale.ROOT)));
        if (applied == 0) {
            ChatUtil.sendError("Nothing in " + name + " matched: " + targets.trim());
            return 0;
        }
        if (applied > 0) {
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Loaded " + ChatFormatting.WHITE + targets.trim() + ChatFormatting.GREEN + " from " + ChatFormatting.WHITE + name);
            return 1;
        }
        ChatUtil.sendError("Failed to load config: " + name);
        return 0;
    }

    private int delete(ConfigType type, String name) {
        if (!found(type, name)) return 0;
        if (Manager.CONFIG.delete(type, name)) {
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Deleted config " + ChatFormatting.WHITE + name);
            return 1;
        }
        ChatUtil.sendError("Failed to delete config: " + name);
        return 0;
    }

    private int rename(ConfigType type, String name, String to) {
        if (!found(type, name) || invalidName(to)) return 0;
        if (Manager.CONFIG.rename(type, name, to)) {
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Renamed " + ChatFormatting.WHITE + name + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + to);
            return 1;
        }
        ChatUtil.sendError("Failed to rename config: " + name);
        return 0;
    }

    private int export(String moduleName) {
        Module module = Manager.MODULE.getModuleByName(moduleName);
        if (module == null) {
            ChatUtil.sendError("Module not found: " + moduleName);
            return 0;
        }
        MC.keyboardHandler.setClipboard(Manager.CONFIG.exportModule(module));
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Copied " + ChatFormatting.WHITE + module.getName() + ChatFormatting.GREEN + " config to your clipboard");
        return 1;
    }

    private int importClipboard() {
        try {
            Module module = Manager.CONFIG.importModule(MC.keyboardHandler.getClipboard());
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Loaded " + ChatFormatting.WHITE + module.getName() + ChatFormatting.GREEN + " config from your clipboard");
            return 1;
        } catch (Exception e) {
            ChatUtil.sendError("Failed to load module config: invalid clipboard");
            return 0;
        }
    }

    private int listOrImportPreset(String clientOrPreset) {
        if ("mio".equalsIgnoreCase(clientOrPreset) || "zio".equalsIgnoreCase(clientOrPreset)) {
            List<String> presets = MioConfigImporter.listAvailablePresets();
            if (presets.isEmpty()) {
                ChatUtil.sendError("No " + clientOrPreset + " presets found in instances or local directories.");
                return 0;
            }
            ChatUtil.sendMessage(ChatFormatting.GRAY + "Found " + ChatFormatting.WHITE + presets.size() + ChatFormatting.GRAY + " " + clientOrPreset + " presets:");
            ChatUtil.sendMessage("  " + ChatFormatting.YELLOW + String.join(ChatFormatting.GRAY + ", " + ChatFormatting.YELLOW, presets));
            ChatUtil.sendInfo("Usage: .config import " + clientOrPreset + " <preset> [newName]");
            return 1;
        }

        // Direct import if user ran: .config import <presetName>
        if (MioConfigImporter.resolvePresetFile(clientOrPreset) != null) {
            return importClient("mio", clientOrPreset, null);
        }

        ChatUtil.sendError("Unknown client or preset: " + clientOrPreset + ". Supported clients: " + String.join(", ", MioConfigImporter.supportedClients()));
        return 0;
    }

    private int importClient(String client, String preset, String asName) {
        if ("mio".equalsIgnoreCase(client) || "zio".equalsIgnoreCase(client)) {
            boolean ok = MioConfigImporter.importPreset(preset, asName);
            return ok ? 1 : 0;
        }
        if (MioConfigImporter.resolvePresetFile(client) != null && asName == null) {
            boolean ok = MioConfigImporter.importPreset(client, preset);
            return ok ? 1 : 0;
        }
        ChatUtil.sendError("Unknown client: " + client);
        return 0;
    }

    private int undo() {
        String done = Manager.CONFIG.undo();
        if (done == null) ChatUtil.sendInfo("Nothing to undo");
        else ChatUtil.sendInfo(done);
        return 1;
    }

    private int publishConfig(String name, String description) {
        Path file = Manager.CONFIG.files().file(ConfigType.ALL, name);
        if (!Files.exists(file)) {
            ChatUtil.sendError("Config not found in all: " + name);
            return 0;
        }
        try {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            ChatUtil.sendInfo("Publishing " + name + " to Community...");
            CommunityConfigs.publish(name, description, "ALL", content).thenAccept(res -> {
                if (MC != null) {
                    MC.execute(() -> {
                        if (res.success()) {
                            ChatUtil.sendMessage(ChatFormatting.GREEN + "[Community] " + ChatFormatting.WHITE + "Published "
                                    + ChatFormatting.YELLOW + name + ChatFormatting.WHITE + " by "
                                    + ChatFormatting.AQUA + CommunityConfigs.getAuthorNick() + "!");
                        } else {
                            ChatUtil.sendError("Failed to publish config: " + res.message());
                        }
                    });
                }
            });
            return 1;
        } catch (Exception e) {
            ChatUtil.sendError("Could not read config file: " + name);
            return 0;
        }
    }
}
