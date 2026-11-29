package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.ExpRules;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.PacketOrder;
import vanita.client.impl.util.player.Swings;
import vanita.client.mixin.LocalPlayerAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.util.Arrays;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Throws experience bottles at your feet while it is on, at the start of the tick, before the movement packet. The
 * use packet itself looks down, so a higher-priority aim (AutoCrystal, Speedmine) never holds a throw back; the
 * movement packet still asks to look down (AimArbiter) when nothing outranks it. With Grim the throw instead waits
 * until last tick's movement packet carried that aim and uses the rotation the server already has. Stop pauses it once
 * every worn Mending armor piece reaches Durability; Disable turns the module off there instead.
 * <p>
 * While it throws, its hold keeps the hand: KillAura and the other modules' non-urgent swaps (AutoTotem's non-totem
 * swaps and HotbarSlot, Replenish) wait; a totem never waits, and Speedmine and AutoCrystal take the hand back through
 * HotbarSwap.want.
 */
@AutoService(Module.class)
public class AutoExp extends Module {
    private static AutoExp INSTANCE;

    /** How long the bottles stay in hand after the last throw. */
    private static final long HOLD_MS = 150L;
    private static final int OFFHAND = -2;
    private static final int NONE = -1;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final EquipmentSlot[] WITH_HANDS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    public final EnumSetting<SwapMode> swap = enm("Swap", "Puts the bottles in hand; bottles in the offhand are used first", SwapMode.Silent);
    public final BooleanSetting inventory = bool("Inventory", "When the hotbar has none, takes the bottles from the main inventory, swapping with Alt", true);
    public final NumberSetting delay = num("Delay", "Ticks between throws", 0, 10, 0, 1, null, null);
    public final BooleanSetting stop = bool("Stop", "Stops throwing once every worn Mending armor piece reaches Durability", false);
    public final NumberSetting durability = num("Durability", "Share of durability every Mending piece needs", 1, 100, 80, 1, null, null).withSuffix("%").in(stop);
    public final BooleanSetting disable = bool("Disable", "Turns the module off once Stop is reached, instead of waiting", false).in(stop);
    public final BooleanSetting tools = bool("Tools", "Also waits for the Mending items in your hands", false).in(stop);

    /** Ticks left before the next throw. */
    private int wait;
    /** Last tick's movement packet carried our aim (noted in afterTick). */
    private boolean won;
    /** On with a Silent swap and not held back by Stop: its swaps would reset a Speedmine break (SwapReset). */
    public static boolean silentRunning() {
        AutoExp module = INSTANCE;
        LocalPlayer player = MC.player;
        if (module == null || !module.isEnabled() || player == null) return false;
        return module.swap.get() == SwapMode.Silent && !(module.stop.get() && module.repaired(player));
    }

    /** A bottle went out this tick (see threwThisTick). */
    private boolean threw;

    public AutoExp() {
        super("AutoExp", "Throws experience bottles at your feet", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        wait = 0;
        won = false;
        threw = false;
    }

    @Override
    public void onDisable() {
        threw = false;
        HotbarSwap.release(this);
    }

    /** A bottle went out this tick: an attack after it in the same tick is flagged and cancelled (Grim PacketOrderI). */
    public static boolean threwThisTick() {
        AutoExp module = INSTANCE;
        return module != null && module.isEnabled() && module.threw;
    }

    /** aiStep: while it will throw, the movement packet looks down. */
    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return;
        if (!player.isAlive() || player.isSpectator()) return;
        if (stop.get() && repaired(player)) return;
        if (ready(player) && !otherHold() && source(player) != NONE) {
            AimArbiter.request(this, AimArbiter.AUTO_EXP, player.getYRot(), 90f);
        }
    }

    /**
     * MixinLocalPlayer, LocalPlayer.tick TAIL: notes whether this tick's movement packet carried our aim. It sends
     * nothing: Grim's Post check flags a use or a slot change after the movement packet.
     */
    public static void afterTick() {
        AutoExp module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        module.won = AimArbiter.current() != null && !AimArbiter.outranked(module);
    }

    /**
     * Start of the tick (TickEvent, after AutoTotem), before the movement packet: one throw. With Grim, only when last
     * tick's packet carried our aim: a higher-priority aim (Speedmine, AutoCrystal) wins its tick and we wait.
     */
    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        // One noted aim buys one throw: while the player does not tick (singleplayer pause) nothing is noted.
        boolean aimed = won;
        won = false;
        threw = false;
        if (!player.isAlive() || player.isSpectator()) return;
        if (stop.get() && repaired(player)) {
            if (disable.get()) disable();
            return;
        }
        // Speedmine and AutoCrystal rank over us, but a Packet-rotate break or a crystal swap never asks for the aim:
        // give the hand back now (nothing went out yet this tick) so they swap this tick; we throw again after.
        boolean wanted = HotbarSwap.wantedByOther(this) || Speedmine.secondaryDueSoon();
        if (wanted) HotbarSwap.release(this);
        if (wait > 0) {
            wait--;
            return;
        }
        if (wanted) return;
        LocalPlayerAccessor sent = (LocalPlayerAccessor) player;
        if (!ready(player) || otherHold() || !ExpRules.aimReady(AntiCheat.movementSync(), aimed, sent.vanita$getXRotLast())) return;
        float yaw = sent.vanita$getYRotLast();
        float pitch = ExpRules.throwPitch(AntiCheat.movementSync(), sent.vanita$getXRotLast());
        int slot = source(player);
        if (slot == NONE) return;
        boolean[] used = {false};
        if (slot == OFFHAND) {
            used[0] = throwWith(player, InteractionHand.OFF_HAND, yaw, pitch);
        } else {
            // Not ready: the next tick tries again, Delay not started.
            if (!InventorySwap.ready(player, slot)) return;
            // Bottles in the main inventory always swap with Alt.
            SwapMode mode = InventorySwap.mode(slot, swap.get());
            // Grim flags a slot change after an attack or a use in the same tick (PacketOrderE): try next tick.
            if (mode != SwapMode.Alt && slot != player.getInventory().getSelectedSlot() && !PacketOrder.canChangeSlot()) return;
            // Silent puts the bottles only in the server's hand, so the client never shows them.
            boolean serverOnly = mode == SwapMode.Silent && slot != player.getInventory().getSelectedSlot();
            Runnable throwIt = () -> used[0] = serverOnly ? throwFromServerHand(yaw, pitch) : throwWith(player, InteractionHand.MAIN_HAND, yaw, pitch);
            // A main inventory slot on Grim: one Alt pair per throw, never a hold. A held Alt swap would go back only
            // once a click is allowed (not sneaking) and refuse every other module's swap until then. Off Grim the
            // hold goes back on its own, and saves a click pair per throw.
            if (InventorySwap.fromInventory(slot) && AntiCheat.grimInventory()) {
                if (!HotbarSwap.run(SwapMode.Alt, slot, throwIt)) return;
            } else if (!HotbarSwap.runHeld(this, mode, slot, HOLD_MS, AntiCheat.grimInventory(), throwIt)) return;
        }
        // The use packet went out even if an item cooldown made the throw fail: Grim's same-tick rules apply either way.
        threw = true;
        // Grim flags a slot change after a use in the same tick (PacketOrderE): no other module swaps until it ends.
        HotbarSwap.block(this);
        if (used[0]) wait = delay.getInt();
    }

    /** Not using an item, and no other menu open. */
    private static boolean ready(LocalPlayer player) {
        return !player.isUsingItem() && player.containerMenu == player.inventoryMenu;
    }

    /** Another module holds a swap: the hand is not ours to change, and its action should not fight our aim. */
    private boolean otherHold() {
        return HotbarSwap.pending() && !HotbarSwap.heldBy(this);
    }

    /**
     * Where the bottles are: OFFHAND, the selected slot when the main hand holds them (an Alt hold keeps extending
     * through it), a hotbar slot (Alt: any inventory slot; with Inventory, a main inventory slot when the hotbar has
     * none), or NONE.
     */
    private int source(LocalPlayer player) {
        if (player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE)) return OFFHAND;
        Inventory inventory = player.getInventory();
        if (player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)) return inventory.getSelectedSlot();
        SwapMode mode = swap.get();
        if (mode == SwapMode.None || (mode == SwapMode.Alt && !InventoryActions.canClick(player, AntiCheat.grimInventory()))) return NONE;
        // The hotbar comes first either way.
        int end = mode == SwapMode.Alt || fallsBackToInventory(mode) ? Inventory.INVENTORY_SIZE : Inventory.SELECTION_SIZE;
        for (int slot = 0; slot < end; slot++) {
            if (inventory.getItem(slot).is(Items.EXPERIENCE_BOTTLE)) return slot;
        }
        return NONE;
    }

    /**
     * Inventory: with a hotbar Swap mode (not Alt, which already searches the whole inventory, nor None, which only
     * uses what is held), the main inventory is searched when the hotbar has none.
     */
    boolean fallsBackToInventory(SwapMode mode) {
        return this.inventory.get() && mode != SwapMode.None && mode != SwapMode.Alt;
    }

    /**
     * useItem with the given rotation: the use packet carries the player's rotation and the server turns to it before
     * the throw, so the real (unturned) rotation would throw the bottle forward.
     */
    private static boolean throwWith(LocalPlayer player, InteractionHand hand, float throwYaw, float throwPitch) {
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        player.setYRot(throwYaw);
        player.setXRot(throwPitch);
        InteractionResult result;
        try {
            result = MC.gameMode.useItem(player, hand);
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
        if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            Swings.use(player, hand);
        }
        return result.consumesAction();
    }

    /**
     * Silent: the bottles are only in the server's hand, so the use packet goes out by itself, with the given rotation;
     * useItem would throw the client's own item and send its slot back first. No swing: a use sends none in 26.3 (a
     * punch would reset the attack charge), and the client's hand does not move.
     */
    private static boolean throwFromServerHand(float yaw, float pitch) {
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level,
                sequence -> new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, sequence, yaw, pitch));
        return true;
    }

    /** Stop: every worn, damageable armor piece with Mending (with Tools, also what you hold) is at or over Durability. */
    private boolean repaired(LocalPlayer player) {
        EquipmentSlot[] slots = tools.get() ? WITH_HANDS : ARMOR;
        float[] shares = new float[slots.length];
        int count = 0;
        for (EquipmentSlot slot : slots) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isDamageableItem() || !EnchantmentHelper.has(stack, EnchantmentEffectComponents.REPAIR_WITH_XP)) continue;
            shares[count++] = 1f - stack.getDamageValue() / (float) stack.getMaxDamage();
        }
        return ExpRules.repaired(Arrays.copyOf(shares, count), durability.getFloat() / 100f);
    }

    /** "Stopped" while Stop holds it back; otherwise the bottles left. */
    @Override
    public String getInfo() {
        LocalPlayer player = MC.player;
        if (player == null) return null;
        if (stop.get() && repaired(player)) return "Stopped";
        Inventory inventory = player.getInventory();
        int bottles = player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE) ? player.getOffhandItem().getCount() : 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(Items.EXPERIENCE_BOTTLE)) bottles += stack.getCount();
        }
        return String.valueOf(bottles);
    }
}
