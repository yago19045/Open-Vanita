package vanita.client.impl.commands.impl;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.EntryPoint;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.chat.ChatUtil;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class FolderCommand extends Command {

    public FolderCommand() {
        super("folder", "Open client data folder in file explorer", "dir", "openfolder", "open");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(builder("target", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("root", "configs", "logs", "mods", "screenshots", "all", "visuals"), b))
                        .executes(context -> open(StringArgumentType.getString(context, "target"))))
                .executes(context -> open("root")));
    }

    private int open(String target) {
        Path gameDir = Minecraft.getInstance().gameDirectory.toPath();
        Path path = switch (target.toLowerCase(java.util.Locale.ROOT)) {
            case "configs" -> gameDir.resolve(EntryPoint.MOD_ID).resolve("configs");
            case "all" -> gameDir.resolve(EntryPoint.MOD_ID).resolve("configs").resolve("all");
            case "visuals" -> gameDir.resolve(EntryPoint.MOD_ID).resolve("configs").resolve("visuals");
            case "logs" -> gameDir.resolve("logs");
            case "mods" -> gameDir.resolve("mods");
            case "screenshots" -> gameDir.resolve("screenshots");
            default -> gameDir.resolve(EntryPoint.MOD_ID);
        };

        try {
            if (!Files.exists(path)) {
                Files.createDirectories(path);
            }
            Blaze3D.openPath(path);
            ChatUtil.sendMessage(ChatFormatting.GREEN + "[Vanita] Opened folder: " + ChatFormatting.WHITE + path.getFileName());
        } catch (IOException e) {
            ChatUtil.sendError("Failed to open folder: " + e.getMessage());
        }
        return 1;
    }
}

