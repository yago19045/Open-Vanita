package vanita.client.impl.commands.impl;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.*;
import vanita.client.impl.util.chat.ChatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.stream.Collectors;

/**
 * The command of one module name. The module is looked up at each use in the set the AntiCheat mode shows: two
 * versions of a name (NCP and GrimV3) share one command, and a name the shown set lacks answers that it is not there.
 */
public class ModuleCommand extends Command {

    private final String moduleName;

    public ModuleCommand(String moduleName) {
        super(moduleName, "");
        this.moduleName = moduleName;
    }

    /** The module of this name in the shown set, or null. */
    Module module() {
        return Manager.MODULE == null ? null : Manager.MODULE.getModuleByName(moduleName);
    }

    /** {@link #module()}, telling the player when the shown set has no module of this name. */
    private Module moduleOrError() {
        Module module = module();
        if (module == null) ChatUtil.sendError(moduleName + " is not in this AntiCheat mode");
        return module;
    }

    @Override
    public void register(com.mojang.brigadier.CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(builder("setting", StringArgumentType.string())
                        .suggests((context, builder) -> {
                            Module module = module();
                            if (module == null) return builder.buildFuture();
                            return SharedSuggestionProvider.suggest(
                                    module.getSettings().stream().map(s -> StringArgumentType.escapeIfRequired(s.getPath())),
                                    builder);
                        })
                        .executes(context -> {
                            Module module = moduleOrError();
                            if (module == null) return 0;
                            String settingName = StringArgumentType.getString(context, "setting");
                            Setting<?> setting = findSetting(module, settingName);
                            if (setting == null) {
                                ChatUtil.sendError("Setting not found");
                                return 0;
                            }
                            return displaySettingInfo(module, setting);
                        })
                        .then(builder("value", StringArgumentType.greedyString()).executes(context -> {
                                    Module module = moduleOrError();
                                    if (module == null) return 0;
                                    String settingName = StringArgumentType.getString(context, "setting");
                                    Setting<?> setting = findSetting(module, settingName);
                                    if (setting == null) {
                                        ChatUtil.sendError("Setting not found");
                                        return 0;
                                    }
                                    String value = StringArgumentType.getString(context, "value");
                                    return setSetting(module, setting, value);
                                })
                        )
                )
        );
    }

    /** The full path wins, so two children named "Range" stay reachable; a bare name still finds the first match. */
    private static Setting<?> findSetting(Module module, String settingName) {
        for (Setting<?> s : module.getSettings()) {
            if (s.getPath().equalsIgnoreCase(settingName)) return s;
        }
        return module.getSettings().stream()
                .filter(s -> s.getName().equalsIgnoreCase(settingName))
                .findFirst()
                .orElse(null);
    }

    private int displaySettingInfo(Module module, Setting<?> setting) {
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Module: " + ChatFormatting.WHITE + module.getName());
        // The path, not the name: this module ships both Targets/Crystals/Range and Targets/Items/Range.
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Setting: " + ChatFormatting.WHITE + setting.getPath());
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Description: " + ChatFormatting.WHITE + setting.getDescription());
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Current value: " + ChatFormatting.GREEN + getSettingValue(setting));

        if (setting instanceof GroupSetting group) {
            ChatUtil.sendMessage(ChatFormatting.GRAY + "Settings: " + ChatFormatting.WHITE + childPaths(module, group));
        } else if (setting instanceof NumberSetting numSetting) {
            ChatUtil.sendMessage(ChatFormatting.GRAY + "Range: " + ChatFormatting.WHITE + numSetting.getMin() + " - " + numSetting.getMax());
            ChatUtil.sendMessage(ChatFormatting.GRAY + "Step: " + ChatFormatting.WHITE + numSetting.getStep());
        } else if (setting instanceof EnumSetting<?> enumSetting) {
            StringBuilder values = new StringBuilder();
            for (Enum<?> value : enumSetting.getValues()) {
                values.append(value.name()).append(", ");
            }
            ChatUtil.sendMessage(ChatFormatting.GRAY + "Values: " + ChatFormatting.WHITE + values.substring(0, values.length() - 2));
        }
        return 1;
    }

    /** The settings directly under {@code group}, by path. */
    private static String childPaths(Module module, GroupSetting group) {
        String children = module.getSettings().stream()
                .filter(s -> s.getParent() == group)
                .map(Setting::getPath)
                .collect(Collectors.joining(", "));
        return children.isEmpty() ? "none" : children;
    }

    private int setSetting(Module module, Setting<?> setting, String value) {
        try {
            switch (setting) {
                case BooleanSetting boolSetting -> {
                    boolean newValue = Boolean.parseBoolean(value);
                    boolSetting.setValue(newValue);
                    ChatUtil.sendInfo(ChatFormatting.GREEN + "Set " + ChatFormatting.WHITE + setting.getPath() + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + newValue);
                }
                case NumberSetting numSetting -> {
                    Number newValue = switch (numSetting.get()) {
                        case Integer ignored -> Integer.parseInt(value);
                        case Double ignored -> Double.parseDouble(value);
                        case Float ignored -> Float.parseFloat(value);
                        case null, default -> Long.parseLong(value);
                    };
                    numSetting.set(newValue);
                    ChatUtil.sendInfo(ChatFormatting.GREEN + "Set " + ChatFormatting.WHITE + setting.getPath() + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + numSetting.get());
                }
                case StringSetting strSetting -> {
                    strSetting.set(value);
                    ChatUtil.sendInfo(ChatFormatting.GREEN + "Set " + ChatFormatting.WHITE + setting.getPath() + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + value);
                }
                case EnumSetting<?> enumSetting -> {
                    if (!applyEnum(enumSetting, value)) return 0;
                }
                case BindSetting bindSetting -> {
                    try {
                        int keyCode = Integer.parseInt(value);
                        bindSetting.setKey(keyCode);
                        ChatUtil.sendInfo(ChatFormatting.GREEN + "Set " + ChatFormatting.WHITE + setting.getPath() + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + bindSetting.get().displayName());
                    } catch (NumberFormatException e) {
                        ChatUtil.sendError("Invalid key code. Please provide an integer.");
                        return 0;
                    }
                }
                case SetSetting<?> setSetting -> {
                    return applySet(setSetting, value);
                }
                case GroupSetting group -> {
                    ChatUtil.sendInfo(ChatFormatting.WHITE + group.getPath() + ChatFormatting.GRAY
                            + " is a group and holds no value. Its settings: " + ChatFormatting.WHITE + childPaths(module, group));
                    return 0;
                }
                default -> {
                    ChatUtil.sendError("Unsupported setting type: " + setting.getClass().getSimpleName());
                    return 0;
                }
            }
            return 1;
        } catch (Exception e) {
            ChatUtil.sendError("Error setting value: " + e.getMessage());
            return 0;
        }
    }

    private <E extends Enum<E>> boolean applyEnum(EnumSetting<E> setting, String value) {
        E enumValue = matchEnum(setting.getValues(), value);
        if (enumValue == null) {
            ChatUtil.sendError("Invalid enum value. Valid values: ");
            for (Enum<?> v : setting.getValues()) {
                ChatUtil.sendMessage("  " + ChatFormatting.WHITE + v.name());
            }
            return false;
        }
        setting.set(enumValue);
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Set " + ChatFormatting.WHITE + setting.getPath() + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + enumValue.name());
        return true;
    }

    private static <E extends Enum<?>> E matchEnum(E[] constants, String value) {
        for (E constant : constants) {
            if (constant.name().equalsIgnoreCase(value)) return constant;
        }
        return null;
    }

    private <T> int applySet(SetSetting<T> setting, String value) {
        String[] parts = value.split(" ", 2);
        String action = parts[0].toLowerCase(java.util.Locale.ROOT);

        if (action.equals("clear")) {
            setting.clear();
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Cleared " + ChatFormatting.WHITE + setting.getPath());
            return 1;
        }

        if (parts.length != 2 || !(action.equals("add") || action.equals("remove") || action.equals("toggle"))) {
            ChatUtil.sendInfo("Usage: add <value>, remove <value>, toggle <value>, or clear");
            return 0;
        }

        T item = parseValue(setting.getType(), parts[1]);
        if (item == null) {
            ChatUtil.sendError("Failed to parse value");
            return 0;
        }

        switch (action) {
            case "add" -> {
                setting.add(item);
                ChatUtil.sendInfo(ChatFormatting.GREEN + "Added " + ChatFormatting.WHITE + parts[1] + ChatFormatting.GREEN + " to " + ChatFormatting.WHITE + setting.getPath());
            }
            case "remove" -> {
                setting.remove(item);
                ChatUtil.sendInfo(ChatFormatting.GREEN + "Removed " + ChatFormatting.WHITE + parts[1] + ChatFormatting.GREEN + " from " + ChatFormatting.WHITE + setting.getPath());
            }
            case "toggle" -> {
                setting.toggle(item);
                ChatUtil.sendInfo(ChatFormatting.GREEN + "Toggled " + ChatFormatting.WHITE + parts[1] + ChatFormatting.GREEN + " in " + ChatFormatting.WHITE + setting.getPath());
            }
        }
        return 1;
    }

    @SuppressWarnings("unchecked")
    private <T> T parseValue(Class<T> type, String value) {
        try {
            if (type == String.class) return (T) value;
            if (type == Integer.class) return (T) Integer.valueOf(value);
            if (type == Double.class) return (T) Double.valueOf(value);
            if (type == Float.class) return (T) Float.valueOf(value);
            if (type == Long.class) return (T) Long.valueOf(value);
            if (type == Boolean.class) return (T) Boolean.valueOf(value);
            if (type.isEnum()) return (T) matchEnum((Enum<?>[]) type.getEnumConstants(), value);
        } catch (Exception ignored) {
        }
        return null;
    }

    private String getSettingValue(Setting<?> setting) {
        return switch (setting) {
            case BooleanSetting boolSetting -> String.valueOf(boolSetting.get());
            case NumberSetting numSetting -> numSetting.getRenderText();
            case StringSetting strSetting -> strSetting.get();
            case EnumSetting<?> enumSetting -> enumSetting.get().name();
            case BindSetting bindSetting -> bindSetting.get().displayName();
            case SetSetting<?> setSetting -> setSetting.get().toString();
            case GroupSetting ignored -> "(a group holds no value)";
            default -> "unknown";
        };
    }
}