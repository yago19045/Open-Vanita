package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.ai.attributes.Attributes;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.configs.ConfigAliases;
import java.util.Map;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.util.player.PacketLimiter;
import vanita.client.impl.util.player.PacketOrder;
import vanita.client.impl.util.world.StrictFaces;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's AntiCheat: one place that says what the server's anticheat allows, read by every module, so a server is set up
 * once instead of module by module. Always on, like Mio's: it cannot be turned off.
 */
@AutoService(Module.class)
public class AntiCheat extends Module {

    public static AntiCheat INSTANCE;

    /** GrimV3 mode: Hachimi's Grim modules show, under the same names. */
    public static boolean grimV3() {
        AntiCheat module = INSTANCE;
        return module != null && module.isGrimV3();
    }

    private boolean isGrimV3() {
        return mode.get() == Mode.GrimV3;
    }

    private boolean notGrimV3() {
        return !isGrimV3();
    }

    public enum Inventory { Vanilla, Grim }

    public enum Mode { Vanilla, NCP, GrimV3 }

    // Mio's order: the server first, then what each part of the client does.
    public final EnumSetting<Mode> mode = enm("Mode",
            "Vanilla and NCP: the client's own modules. GrimV3: Hachimi's Grim modules, under the same names; switching turns those modules off",
            Mode.NCP);
    public final BooleanSetting twoBTwoT = bool("2b2t", "2b2t fixes: the server's stray inventory close is ignored", false);
    public final BooleanSetting limiter = bool("Limiter", "2b2t: holds back actions past 280 a second (90 hits and digs) so the server does not kick you", () -> this.twoBTwoT.get(), false);
    public final BooleanSetting noServerSlot = bool("NoServerSlot", "Ignores the server changing your hotbar slot and tells it your own slot back", true);
    public final EnumSetting<StrictFaces.Mode> strictDirection = enm("StrictDirection",
            "Which faces placing modules click: Off any, NCP the ones turned to you, Grim also checks the top and bottom against every height you can look from",
            this::notGrimV3, StrictFaces.Mode.Off);
    public final EnumSetting<Inventory> inventory = enm("Inventory",
            "Grim: inventory clicks hide the sprint and wait while you sneak (AutoTotem, AutoArmor, MainHand, Replenish, ChestSwap and the Alt swaps of AutoExp and AutoPot)",
            this::notGrimV3, Inventory.Vanilla);
    public final BooleanSetting movementSync = bool("MovementSync",
            "Grim: AutoCrystal, AutoExp and AutoPot act on the rotation of this tick's movement packet, with a clear line and vanilla reach",
            this::notGrimV3, false);

    public final BooleanSetting fullRotation = bool("FullRotation",
            "Hachimi's Grim rotation: an aim sent on its own (Rotate in placing modules, AutoCrystal) goes in a full position and rotation packet",
            this::notGrimV3, true);
    public final BooleanSetting sensFix = bool("SensFix",
            "Turns every sent aim in whole mouse steps of your sensitivity, as a real mouse would; Grim's aim checks flag turns that are not",
            this::notGrimV3, false);
    public final BooleanSetting snapBack = bool("SnapBack",
            "After a round of rotated placements, sends your real look back at once instead of with the next movement packet",
            this::notGrimV3, false);
    public final BooleanSetting grimAirPlace = bool("GrimAirPlace",
            "AirPlace on Grim: the block goes to the offhand and is placed from there, then swapped back",
            this::notGrimV3, false);

    private final PacketLimiter packetLimiter = new PacketLimiter();
    /** The server changed the slot and was not told ours back yet. */
    private volatile boolean resendSlot;

    public AntiCheat() {
        super("AntiCheat", "Sets how the client behaves for the server's anticheat", Category.CLIENT);
        INSTANCE = this;
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(PacketEvent.Send.class, this::onSend);
        // The shown set follows the mode: the GrimV3 versions of the modules in GrimV3, the normal ones otherwise.
        mode.onChange(value -> {
            if (Manager.MODULE != null) Manager.MODULE.setGrim(value == Mode.GrimV3);
        });
        this.enable();
    }

    /** Always on: a config, a bind or a click cannot turn it off. */
    @Override
    public void disable() {
    }

    /** The StrictDirection the placing modules follow. Always Grim in GrimV3. */
    public static StrictFaces.Mode strict() {
        AntiCheat module = INSTANCE;
        if (module == null) return StrictFaces.Mode.Off;
        return module.isGrimV3() ? StrictFaces.Mode.Grim : module.strictDirection.get();
    }

    /** Grim's movement-packet rotation for AutoCrystal, AutoExp and AutoPot. Always on in GrimV3. */
    public static boolean movementSync() {
        AntiCheat module = INSTANCE;
        return module != null && (module.isGrimV3() || module.movementSync.get());
    }

    /** Grim's inventory: clicks hide the sprint (MultiActionsC) and wait while you sneak. Always on in GrimV3. */
    public static boolean grimInventory() {
        AntiCheat module = INSTANCE;
        return module != null && (module.isGrimV3() || module.inventory.get() == Inventory.Grim);
    }

    /** The modules that had their own Grim toggle before this module, by what that toggle turns on here. */
    private static final String[] SYNC_MODULES = {"AutoCrystal", "PistonAura", "AutoExp", "AutoPot"};
    private static final String[] INVENTORY_MODULES = {"AutoTotem", "AutoArmor", "MainHand", "Replenish", "ChestSwap", "AutoExp", "AutoPot"};

    /**
     * A config saved before this module existed: its modules' own Grim toggles become the settings here. Any module
     * with Grim on turns the matching setting on for all of them. Does nothing for a config that has AntiCheat.
     */
    public void migrate(JsonObject root) {
        if (root.has(getName())) return;
        if (anyGrim(root, SYNC_MODULES, "Grim")) movementSync.set(true);
        if (anyGrim(root, INVENTORY_MODULES, "Grim")) inventory.set(Inventory.Grim);
    }

    private static boolean anyGrim(JsonObject root, String[] modules, String setting) {
        for (String name : modules) {
            JsonObject module = ConfigAliases.findModuleObject(root, name);
            if (module == null || !module.has("settings") || !module.get("settings").isJsonObject()) continue;
            JsonObject modSettings = module.getAsJsonObject("settings");
            for (Map.Entry<String, JsonElement> sEntry : modSettings.entrySet()) {
                if (sEntry.getKey().equalsIgnoreCase(setting)) {
                    JsonElement value = sEntry.getValue();
                    if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean()) return true;
                }
            }
        }
        return false;
    }

    /** An aim sent on its own goes in a full position and rotation packet. Always on in GrimV3. */
    public static boolean fullRotation() {
        AntiCheat module = INSTANCE;
        return module != null && (module.isGrimV3() || module.fullRotation.get());
    }

    /** Sent aims turn in whole mouse steps. Always off in GrimV3. */
    public static boolean sensFix() {
        AntiCheat module = INSTANCE;
        return module != null && !module.isGrimV3() && module.sensFix.get();
    }

    /** The real look goes back right after a round of rotated placements. Always off in GrimV3. */
    public static boolean snapBack() {
        AntiCheat module = INSTANCE;
        return module != null && !module.isGrimV3() && module.snapBack.get();
    }

    /** AirPlace clicks are made from the offhand. Always off in GrimV3. */
    public static boolean grimAirPlace() {
        AntiCheat module = INSTANCE;
        return module != null && !module.isGrimV3() && module.grimAirPlace.get();
    }

    /** 2b2t is on. */
    public static boolean twoBTwoT() {
        AntiCheat module = INSTANCE;
        return module != null && module.twoBTwoT.get();
    }

    /** Whether {@code player} may click that face under the StrictDirection chosen here. */
    public static boolean faceAllowed(LocalPlayer player, net.minecraft.core.BlockPos clicked, net.minecraft.core.Direction face) {
        StrictFaces.Mode mode = strict();
        if (mode == StrictFaces.Mode.Off) return true;
        return StrictFaces.allowed(mode, player.getEyePosition(), player.getY(), player.getAttributeValue(Attributes.SCALE), clicked, face);
    }

    @Override
    public void onTick() {
        if (!resendSlot) return;
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null || MC.getConnection() == null) {
            resendSlot = false;
            return;
        }
        // Grim flags a slot change after a hit or a use in the same tick: wait for a tick that allows it.
        if (!PacketOrder.canChangeSlot()) return;
        resendSlot = false;
        MC.getConnection().send(new ServerboundSetCarriedItemPacket(((MultiPlayerGameModeAccessor) MC.gameMode).vanita$carriedIndex()));
    }

    // Network thread: only flags, the client thread does the rest.
    private void onReceive(PacketEvent.Receive event) {
        Packet<?> packet = event.packet();
        if (packet instanceof ClientboundSetHeldSlotPacket && noServerSlot.get()) {
            LocalPlayer player = MC.player;
            // Right after joining or respawning the server sets the slot for real; Mio lets those through.
            if (player == null || MC.hasSingleplayerServer() || player.tickCount < 5) return;
            event.cancel();
            resendSlot = true;
        }
        if (twoBTwoT.get() && packet instanceof ClientboundContainerClosePacket close && close.getContainerId() == 0) event.cancel();
    }

    private void onSend(PacketEvent.Send event) {
        if (!twoBTwoT.get() || !limiter.get()) return;
        Packet<?> packet = event.packet();
        boolean interact = packet instanceof ServerboundInteractPacket || packet instanceof ServerboundAttackPacket
                || packet instanceof ServerboundPlayerActionPacket;
        boolean global = interact || packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundUseItemOnPacket
                || packet instanceof ServerboundPongPacket;
        boolean swing = packet instanceof ServerboundPunchPacket;
        if (!global && !swing) return;
        if (!packetLimiter.admit(System.currentTimeMillis(), global, interact, swing, important(packet))) event.cancel();
    }

    /** Mio's important packets: the start or abort of a dig, the offhand swap and the pong. */
    private static boolean important(Packet<?> packet) {
        if (packet instanceof ServerboundPongPacket) return true;
        if (!(packet instanceof ServerboundPlayerActionPacket action)) return false;
        return switch (action.getAction()) {
            case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, SWAP_ITEM_WITH_OFFHAND -> true;
            default -> false;
        };
    }
}
