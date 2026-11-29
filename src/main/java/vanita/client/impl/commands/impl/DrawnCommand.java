package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.chat.ChatUtil;

/** Hides a module from the ModuleList or shows it again (.drawn <module>), or all of them (.drawn all <on|off>). */
public class DrawnCommand extends Command {

    public DrawnCommand() {
        super("drawn", "Hide or show modules in the ModuleList");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("all")
                        .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("on").executes(c -> all(true)))
                        .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("off").executes(c -> all(false))))
                .then(builder("module", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                Manager.MODULE.getModules().stream().map(m -> StringArgumentType.escapeIfRequired(m.getName())), b))
                        .executes(c -> toggle(StringArgumentType.getString(c, "module"))))
                .executes(c -> {
                    String p = Manager.COMMAND.getPrefix();
                    ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + p + "drawn <module>, " + p + "drawn all <on|off>");
                    return 1;
                }));
    }

    private static int toggle(String name) {
        Module module = Manager.MODULE.getModuleByName(name);
        if (module == null) {
            ChatUtil.sendError("No module named " + name);
            return 0;
        }
        module.setDrawn(!module.getDrawn());
        ChatUtil.sendInfo("drawn", module.getName() + (module.getDrawn() ? ChatFormatting.GREEN + " is drawn" : ChatFormatting.RED + " is hidden"));
        return 1;
    }

    private static int all(boolean drawn) {
        for (Module module : Manager.MODULE.getModules()) module.setDrawn(drawn);
        ChatUtil.sendInfo("drawn", drawn ? ChatFormatting.GREEN + "Every module is drawn" : ChatFormatting.RED + "Every module is hidden");
        return 1;
    }
}
