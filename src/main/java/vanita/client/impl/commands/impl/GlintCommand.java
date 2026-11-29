package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.render.Glint;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.chat.ChatUtil;

/** Zio's .glint: .glint <never|always> <item> adds or removes an item from Glint's list; .glint <never|always> clear empties it. */
public class GlintCommand extends Command {

    public GlintCommand() {
        super("glint", "Items that never or always glint");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(mode("never", true))
                .then(mode("always", false)));
    }

    private static LiteralArgumentBuilder<SharedSuggestionProvider> mode(String mode, boolean never) {
        return LiteralArgumentBuilder.<SharedSuggestionProvider>literal(mode)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("clear").executes(c -> clear(mode, never)))
                .then(builder("item", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), b))
                        .executes(c -> toggle(mode, never, StringArgumentType.getString(c, "item").trim())));
    }

    private static RegistryListSetting list(boolean never) {
        Glint module = Manager.MODULE.get(Glint.class);
        return module == null ? null : never ? module.never : module.always;
    }

    private static int toggle(String mode, boolean never, String input) {
        RegistryListSetting list = list(never);
        if (list == null) return 0;
        Identifier id = Identifier.tryParse(input.toLowerCase(java.util.Locale.ROOT));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            ChatUtil.sendError("Unknown item " + input);
            return 0;
        }
        String key = id.toString();
        // An item is in one list at most: adding it to one takes it out of the other.
        boolean added = !list.contains(key);
        if (added) {
            list(!never).remove(key);
            list.add(key);
        } else {
            list.remove(key);
        }
        ChatUtil.sendInfo("glint", (added ? "Added " : "Removed ") + ChatFormatting.WHITE + key + ChatFormatting.GRAY + (added ? " to " : " from ") + mode);
        return 1;
    }

    private static int clear(String mode, boolean never) {
        RegistryListSetting list = list(never);
        if (list == null) return 0;
        list.clear();
        ChatUtil.sendInfo("glint", "Cleared " + mode);
        return 1;
    }
}
