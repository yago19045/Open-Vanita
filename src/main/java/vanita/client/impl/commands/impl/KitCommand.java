package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** AutoRegear's kits: save the inventory as a kit (it becomes the loaded one), load, rename, delete and list them. */
public class KitCommand extends Command {
    private static final SuggestionProvider<SharedSuggestionProvider> NAMES = (c, b) -> SharedSuggestionProvider.suggest(
            Manager.KIT.names().stream().map(StringArgumentType::escapeIfRequired), b);

    public KitCommand() {
        super("kit", "Save and load AutoRegear kits", "kits");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        LiteralArgumentBuilder<SharedSuggestionProvider> root = LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(literalOf("save").then(builder("name", StringArgumentType.string())
                        .executes(c -> save(StringArgumentType.getString(c, "name")))))
                .then(literalOf("load").then(kitArg().executes(c -> load(StringArgumentType.getString(c, "name")))))
                .then(literalOf("rename").then(kitArg().then(builder("target", StringArgumentType.string())
                        .executes(c -> rename(StringArgumentType.getString(c, "name"), StringArgumentType.getString(c, "target"))))))
                .then(literalOf("list").executes(c -> list()))
                .executes(c -> usage());
        for (String delete : List.of("delete", "remove", "del")) {
            root.then(literalOf(delete).then(kitArg().executes(c -> delete(StringArgumentType.getString(c, "name")))));
        }
        dispatcher.register(root);
    }

    private static LiteralArgumentBuilder<SharedSuggestionProvider> literalOf(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static RequiredArgumentBuilder<SharedSuggestionProvider, String> kitArg() {
        return builder("name", StringArgumentType.string()).suggests(NAMES);
    }

    private int usage() {
        String p = Manager.COMMAND.getPrefix();
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Loaded: " + ChatFormatting.AQUA + Manager.KIT.active().orElse("none"));
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + p + "kit <save|load|delete> <name>, "
                + p + "kit rename <name> <new>, " + p + "kit list");
        return 1;
    }

    private int save(String name) {
        if (MC.player == null) {
            ChatUtil.sendError("Join a world to save your inventory as a kit");
            return 0;
        }
        boolean existed = Manager.KIT.find(name).isPresent();
        if (!Manager.KIT.save(name, MC.player.getInventory())) {
            ChatUtil.sendError("Kit names can't be blank");
            return 0;
        }
        ChatUtil.sendInfo((existed ? "Overwrote and loaded kit " : "Saved and loaded kit ") + ChatFormatting.AQUA + name);
        return 1;
    }

    private int load(String name) {
        if (!Manager.KIT.load(name)) return missing(name);
        ChatUtil.sendInfo("Loaded kit " + ChatFormatting.AQUA + Manager.KIT.active().orElse(name));
        return 1;
    }

    private int rename(String name, String target) {
        if (Manager.KIT.find(name).isEmpty()) return missing(name);
        if (!Manager.KIT.rename(name, target)) {
            ChatUtil.sendError("There is already a kit named " + target);
            return 0;
        }
        ChatUtil.sendInfo("Renamed kit " + name + " to " + ChatFormatting.AQUA + target);
        return 1;
    }

    private int delete(String name) {
        String stored = Manager.KIT.find(name).orElse(null);
        if (stored == null || !Manager.KIT.delete(name)) return missing(name);
        ChatUtil.sendInfo(ChatFormatting.RED + "Deleted kit " + ChatFormatting.WHITE + stored);
        return 1;
    }

    private int list() {
        List<String> names = Manager.KIT.names();
        if (names.isEmpty()) {
            ChatUtil.sendMessage(ChatFormatting.GRAY + "No kits yet: " + Manager.COMMAND.getPrefix() + "kit save <name>");
            return 1;
        }
        String active = Manager.KIT.active().orElse(null);
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Kits: " + String.join(", ", names.stream()
                .map(n -> n.equals(active) ? ChatFormatting.AQUA + n + ChatFormatting.WHITE : ChatFormatting.WHITE + n).toList()));
        return 1;
    }

    private static int missing(String name) {
        ChatUtil.sendError("No kit named " + name);
        return 0;
    }
}
