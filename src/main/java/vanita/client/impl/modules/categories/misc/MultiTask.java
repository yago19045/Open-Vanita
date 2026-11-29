package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.mixin.MinecraftAccessor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's MultiTask: eat or drink while you mine, hit and place. Mining no longer stops while an item is in use
 * (MixinMinecraft), using no longer waits for mining to end, and a click on attack while using still hits once.
 * <p>
 * It is also the one place that says which modules wait while you eat: with Mode other than Always, a module
 * unticked under Modules pauses while an item is in use (or was, in the last 75 ms). In Strict and None the eat is
 * started over once the server confirms a block placed, since Grim ends the eat on a block interaction.
 */
@AutoService(Module.class)
public class MultiTask extends Module {
    public enum Mode {None, Strict, Offhand, Always}

    /** The modules that ask {@link #shouldPause}, in alphabetical order. */
    static final String[] MODULES = {"AntiFeetPlace", "AutoDrop", "AutoMine", "AutoTrap", "Blocker", "CombatPlace", "HoleFill", "KillAura", "PearlCatch", "Speedmine", "Surround", "WebAura"};

    private static final long RECENT_USE_MS = 75;
    private static final long PLACE_TRACK_MS = 1000;

    public static MultiTask INSTANCE;

    public final EnumSetting<Mode> mode = enm("Mode", "Always: everything runs while you eat. Strict and None: the unticked modules wait and the eat restarts after a block is placed (None also stops KillAura). Offhand: they wait unless you eat with the offhand", Mode.Always);
    public final GroupSetting modules = group("Modules");
    private final Map<String, BooleanSetting> allowed = new LinkedHashMap<>();

    private final Map<BlockPos, Long> placements = new ConcurrentHashMap<>();
    private volatile boolean restartPending;
    private long lastUse;
    private boolean attacked;
    private boolean useLatched;

    public MultiTask() {
        super("MultiTask", "Lets you eat while mining, hitting and placing", Category.MISC);
        for (String name : MODULES) {
            allowed.put(name, bool(name, "Keeps running while you eat (off: waits, unless Mode is Always)", true).in(modules));
        }
        listen(PacketEvent.Receive.class, this::onReceive);
        INSTANCE = this;
    }

    public static boolean active() {
        MultiTask module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** Whether the item in use stops the unticked modules now: MultiTask on, an item in use or just used, Mode not Always. */
    public static boolean itemUseRestricted() {
        MultiTask module = INSTANCE;
        LocalPlayer player = MC == null ? null : MC.player;
        if (module == null || !module.isEnabled() || player == null) return false;
        return restricted(module.mode.get(), module.usingOrRecent(player), player.isPassenger(),
                player.isUsingItem() ? player.getUsedItemHand() : null);
    }

    static boolean restricted(Mode mode, boolean usingOrRecent, boolean passenger, InteractionHand usedHand) {
        if (!usingOrRecent || passenger || mode == Mode.Always) return false;
        return mode != Mode.Offhand || usedHand != InteractionHand.OFF_HAND;
    }

    /** Whether {@code module} waits now: unticked under Modules and the item in use restricts. */
    public static boolean shouldPause(Module module) {
        MultiTask multiTask = INSTANCE;
        return multiTask != null && !multiTask.allows(module.getName()) && itemUseRestricted();
    }

    /**
     * Whether a hotbar swap must wait because you eat with the main hand: the swap ends the eat on the server
     * (handleSetCarriedItem), so it waits unless MultiTask is on in Always, where the eat is started over after it.
     */
    public static boolean eatBlocksSwap(LocalPlayer player) {
        MultiTask module = INSTANCE;
        boolean mainEating = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
        return eatBlocksSwap(mainEating, module != null && module.isEnabled(), module == null ? null : module.mode.get());
    }

    static boolean eatBlocksSwap(boolean mainEating, boolean enabled, Mode mode) {
        return mainEating && !(enabled && mode == Mode.Always);
    }

    /**
     * The swap a module should make while you eat with the main hand. The 26.3 server stops the eat at any slot packet
     * that changes the slot (handleSetCarriedItem), but an inventory click only when the food is not back in hand by
     * the player's tick (updatingUsingItem). So a Silent swap goes through the inventory and back instead, and the eat
     * goes on; fight log 17-40-33 lost every eat to a Silent place and its restart each tick. Not with AntiCheat
     * Inventory Grim, which undoes a click made while eating.
     */
    public static SwapMode eatSafe(LocalPlayer player, SwapMode mode) {
        boolean mainEating = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
        return eatSafe(mode, mainEating, AntiCheat.grimInventory());
    }

    static SwapMode eatSafe(SwapMode mode, boolean mainEating, boolean grimInventory) {
        return mainEating && !grimInventory && mode == SwapMode.Silent ? SwapMode.Alt : mode;
    }

    /**
     * A swap was made while eating with the main hand: the server stopped the eat, so it is released and used again
     * once the hand is back. An Alt swap that went straight back changed nothing the server ticks on, so it is left.
     */
    public static void swappedWhileEating(LocalPlayer player, SwapMode mode, boolean held) {
        MultiTask module = INSTANCE;
        if (module == null || !module.isEnabled() || mode == SwapMode.None) return;
        if (mode == SwapMode.Alt && !held) return;
        if (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.MAIN_HAND) return;
        module.restartPending = true;
    }

    /** KillAura also stops hitting altogether in None. */
    public static boolean pausesAttacks(Module module) {
        MultiTask multiTask = INSTANCE;
        return multiTask != null && multiTask.mode.get() == Mode.None && shouldPause(module);
    }

    boolean allows(String name) {
        BooleanSetting setting = allowed.get(name);
        return setting == null || setting.get();
    }

    BooleanSetting allowedSetting(String name) {
        return allowed.get(name);
    }

    /** A block a module just placed: when the server confirms it, Strict and None start the eat over. */
    public static void notePlaced(BlockPos pos) {
        MultiTask module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        module.placements.put(pos.immutable(), System.currentTimeMillis() + PLACE_TRACK_MS);
    }

    /** Whether an item is in use now or was within {@code ms}, while MultiTask is on. */
    public static boolean usingOrRecent(long ms) {
        MultiTask module = INSTANCE;
        LocalPlayer player = MC == null ? null : MC.player;
        if (module == null || !module.isEnabled() || player == null) return false;
        return player.isUsingItem() || System.currentTimeMillis() - module.lastUse < ms;
    }

    private boolean usingOrRecent(LocalPlayer player) {
        return player.isUsingItem() || System.currentTimeMillis() - lastUse < RECENT_USE_MS;
    }

    @Override
    public void onDisable() {
        placements.clear();
        restartPending = false;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return;
        long now = System.currentTimeMillis();
        placements.values().removeIf(expires -> now > expires);
        trackUse(player, now);
        restartUse(player);
        if (canClearUseDelay(player)) ((MinecraftAccessor) MC).vanita$setRightClickDelay(0);
        attackWhileUsing(player);
    }

    /** Remembers when an item was last in use, or a consumable was clicked with nothing to use it on. */
    private void trackUse(LocalPlayer player, long now) {
        if (player.isUsingItem()) lastUse = now;
        if (!MC.options.keyUse.isDown()) {
            useLatched = false;
            return;
        }
        if (useLatched) return;
        useLatched = true;
        boolean mainConsumable = player.getMainHandItem().has(DataComponents.CONSUMABLE);
        if (!mainConsumable && !player.getOffhandItem().has(DataComponents.CONSUMABLE)) return;
        boolean aiming = MC.hitResult != null && MC.hitResult.getType() != HitResult.Type.MISS;
        if (aiming && !mainConsumable) return;
        lastUse = now;
    }

    /**
     * Strict and None: Grim ended the eat on our block. Always: a swap ended it. Either way it is released and used
     * again, after any held swap went back (a use with the tool still in the server's hand would use the tool).
     */
    private void restartUse(LocalPlayer player) {
        if (!restartPending || HotbarSwap.pending()) return;
        restartPending = false;
        if (!player.isUsingItem()) return;
        InteractionHand hand = player.getUsedItemHand();
        MC.gameMode.releaseUsingItem(player);
        MC.gameMode.useItem(player, hand);
    }

    /** No right-click delay with a consumable in the main hand, unless it would hit an item frame or a block entity. */
    private static boolean canClearUseDelay(LocalPlayer player) {
        if (!player.getMainHandItem().has(DataComponents.CONSUMABLE)) return false;
        if (MC.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof ItemFrame) return false;
        if (MC.hitResult instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS) {
            return MC.level == null || MC.level.getBlockEntity(hit.getBlockPos()) == null;
        }
        return true;
    }

    private void attackWhileUsing(LocalPlayer player) {
        if (MC.gui.screen() != null || !MC.options.keyAttack.isDown() || !player.isUsingItem()) {
            attacked = false;
            return;
        }
        if (attacked) return;
        ((MinecraftAccessor) MC).vanita$startAttack();
        attacked = true;
    }

    /** Network thread: only flags. */
    private void onReceive(PacketEvent.Receive event) {
        if (placements.isEmpty()) return;
        switch (event.packet()) {
            case ClientboundBlockUpdatePacket update -> acknowledged(update.getPos());
            case ClientboundSectionBlocksUpdatePacket section -> section.runUpdates((pos, state) -> acknowledged(pos));
            default -> {
            }
        }
    }

    void acknowledged(BlockPos pos) {
        Long expires = placements.remove(pos);
        if (expires == null || System.currentTimeMillis() >= expires) return;
        Mode current = mode.get();
        if (current == Mode.Strict || current == Mode.None) restartPending = true;
    }

    boolean restartPending() {
        return restartPending;
    }

    /**
     * A config from before the central MultiTask: a module whose own eating toggle was off is unticked here, and
     * Mode becomes Strict so it keeps waiting (Mode Always would let it run).
     */
    public void migrate(JsonObject root) {
        JsonObject own = root.has(getName()) && root.get(getName()).isJsonObject() ? root.getAsJsonObject(getName()) : null;
        if (own != null && own.has("settings") && own.get("settings").isJsonObject() && own.getAsJsonObject("settings").has(mode.getPath())) return;
        boolean any = untickIfOff(root, "HoleFill", "MultiTask");
        any |= untickIfOff(root, "PearlCatch", "MultiTask");
        any |= untickIfOff(root, "WebAura", "MultiTask");
        any |= untickIfOff(root, "Speedmine", "WhileEating");
        if (any) mode.set(Mode.Strict);
    }

    private boolean untickIfOff(JsonObject root, String module, String setting) {
        if (!root.has(module) || !root.get(module).isJsonObject()) return false;
        JsonObject moduleObj = root.getAsJsonObject(module);
        if (!moduleObj.has("settings") || !moduleObj.get("settings").isJsonObject()) return false;
        JsonElement value = moduleObj.getAsJsonObject("settings").get(setting);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean() || value.getAsBoolean()) return false;
        allowed.get(module).set(false);
        return true;
    }
}
