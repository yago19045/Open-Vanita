package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Puts an item in the hand for one action. Shared by the modules that swap (Speedmine, AutoCrystal, KillAura), so a
 * swap one of them holds is not undone by another. A module refused a swap because the hand is held calls want, and
 * the holder may read wantedByOther and give the hand up. Slots are inventory indexes: 0-8 the hotbar, 9-35 the main
 * inventory. Client thread only.
 */
public final class HotbarSwap {

    public enum SwapMode { None, Normal, Silent, Alt, SilentVisual }

    private static boolean automatedSwapping;

    public static boolean isAutomatedSwapping() {
        return automatedSwapping;
    }

    private static Object holder;
    private static LocalPlayer heldPlayer;
    private static SwapMode heldMode;
    /** Alt: the inventory slot whose item is in the hand. */
    private static int heldSlot = -1;
    /** The hotbar slot to go back to. */
    private static int heldOriginal = -1;
    private static long heldUntil;
    /** The hold's Alt swap-back waits for a Grim-safe click. */
    private static boolean heldGrim;
    /** A Silent hold: the item is only in the server's hand, the client keeps showing its own slot. */
    private static boolean heldServer;

    /** player.tickCount when a swap was refused because the hand was held, and who wanted it (see wantedByOther). */
    private static int wantedTick = Integer.MIN_VALUE;
    private static Object wantedBy;

    /** Two different modules wanted the hand in the same tick. */
    private static final Object MANY = new Object();

    private HotbarSwap() {}

    /** Selects the hotbar slot and tells the server at once, so the action after it is made with that item. */
    public static void select(int slot) {
        automatedSwapping = true;
        try {
            MC.player.getInventory().setSelectedSlot(slot);
            ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
        } finally {
            automatedSwapping = false;
        }
    }

    /**
     * Runs the action with the item in {@code slot} in the hand, then swaps back per mode; Normal keeps it. A slot of
     * -1, the selected slot, or mode None runs the action with the held item. Returns false, without running the
     * action, when the swap cannot happen now: a hotbar-only mode given a slot past the hotbar, another menu open
     * for Alt, or a held swap in the way.
     */
    public static boolean run(SwapMode mode, int slot, Runnable action) {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return false;
        int selected = player.getInventory().getSelectedSlot();
        if (mode == SwapMode.None || slot < 0 || slot == selected) {
            action.run();
            return true;
        }
        if (!canSwap(null, player, mode, slot)) return false;
        automatedSwapping = true;
        try {
            if (mode == SwapMode.Alt) {
                click(player, slot, selected);
                try {
                    action.run();
                } finally {
                    click(player, slot, selected);
                }
                return true;
            }
            select(slot);
            if (mode == SwapMode.Normal) {
                action.run();
                return true;
            }
            try {
                action.run();
            } finally {
                select(selected);
            }
            return true;
        } finally {
            automatedSwapping = false;
        }
    }

    /**
     * {@link #run}, but a Silent or Alt swap stays in the hand for {@code holdMs} before it goes back, so the server
     * still sees the item on its next ticks. Running again while {@code owner}'s hold keeps the item in hand extends
     * the hold.
     */
    public static boolean runHeld(Object owner, SwapMode mode, int slot, long holdMs, Runnable action) {
        return runHeld(owner, mode, slot, holdMs, false, action);
    }

    /**
     * {@link #run}, but a Silent or Alt swap stays in the hand for {@code holdMs} before it goes back, so the server
     * still sees the item on its next ticks. Running again while {@code owner}'s hold keeps the item in hand extends
     * the hold. With {@code grim}, an Alt swap-back waits until a click is Grim-safe (see tick).
     * <p>
     * Silent changes only the server's slot: the client keeps its own item in hand, so the action must send its
     * packets itself (vanilla's useItem or attack would send the client's slot back first).
     */
    public static boolean runHeld(Object owner, SwapMode mode, int slot, long holdMs, boolean grim, Runnable action) {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return false;
        long until = System.currentTimeMillis() + holdMs;
        int selected = player.getInventory().getSelectedSlot();
        if (mode == SwapMode.None || mode == SwapMode.Normal || slot < 0 || slot == selected) {
            boolean ran = run(mode, slot, action);
            if (ran && holder == owner && heldMode != SwapMode.None) heldUntil = Math.max(heldUntil, until);
            return ran;
        }
        if (holder == owner && heldServer && heldMode == mode && heldSlot == slot) {
            // The item is still in the server's hand from this hold.
            action.run();
            heldUntil = Math.max(heldUntil, until);
            return true;
        }
        if (!canSwap(owner, player, mode, slot)) return false;
        automatedSwapping = true;
        try {
            if (mode == SwapMode.Alt) click(player, slot, selected);
            else serverSelect(slot);
            try {
                action.run();
            } finally {
                holder = owner;
                heldPlayer = player;
                heldMode = mode;
                heldSlot = slot;
                heldOriginal = selected;
                heldUntil = until;
                heldGrim = grim;
                heldServer = mode == SwapMode.Silent;
            }
        } finally {
            automatedSwapping = false;
        }
        return true;
    }

    /**
     * {@code owner} just used the held item without a swap: other modules must not swap for the rest of this Grim tick
     * (PacketOrderE flags a slot change after a use). Nothing goes back; the block ends at the first {@link #tick} that
     * allows a slot change. Does nothing while anyone holds a swap (the hold already blocks).
     */
    public static void block(Object owner) {
        LocalPlayer player = MC.player;
        if (holder != null || player == null) return;
        holder = owner;
        heldPlayer = player;
        heldMode = SwapMode.None;
    }

    /** A Silent hold has the item only in the server's hand: vanilla's per-tick slot sync waits for it. */
    public static boolean serverHeld() {
        return holder != null && heldServer;
    }

    /** A swap is held, or a block is on; other modules must not swap until it ends. */
    public static boolean pending() {
        return holder != null;
    }

    /** The current hold belongs to owner. */
    public static boolean heldBy(Object owner) {
        return owner != null && holder == owner;
    }

    /** A module needed a swap while the hand was held: the holder may give it up (AutoExp does). */
    public static void want(Object wanter) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        // A second, different wanter in the same tick must not hide the first one.
        wantedBy = wantedTick == player.tickCount && wantedBy != wanter ? MANY : wanter;
        wantedTick = player.tickCount;
    }

    /**
     * During the last player tick someone other than {@code owner} wanted a swap the hold refused. Read at TickEvent,
     * where player.tickCount has not moved on yet.
     */
    public static boolean wantedByOther(Object owner) {
        LocalPlayer player = MC.player;
        return player != null && wantedTick == player.tickCount && wantedBy != owner;
    }

    /**
     * Puts {@code owner}'s held swap back now (on disable), or on the first tick Grim allows a slot change
     * (PacketOrder). An Alt swap still waits for another menu to close, and a Grim hold's Alt swap-back also waits
     * until you stand still.
     */
    public static void release(Object owner) {
        if (holder != owner) return;
        heldUntil = 0L;
        tick();
    }

    /**
     * MixinMinecraft, start of every tick: a held swap goes back once its time is up and the tick allows it. A Grim
     * hold's Alt swap-back also waits until you stand still.
     */
    public static void tick() {
        if (holder == null) return;
        LocalPlayer player = MC.player;
        if (player == null || player != heldPlayer || MC.gameMode == null) {
            // A new player (respawn, dimension or server change): the swap is not ours to undo any more.
            clear();
            return;
        }
        if (System.currentTimeMillis() < heldUntil) return;
        if (heldMode == SwapMode.None) {
            // A block: nothing to put back, it ends once this tick allows a slot change.
            if (PacketOrder.canChangeSlot()) clear();
            return;
        }
        if (heldMode == SwapMode.Alt) {
            // The swap back is a click in the inventory menu; it waits for any other menu to close.
            if (player.containerMenu != player.inventoryMenu) return;
            // With Grim: a click while moving is flagged (MultiActionsC); wait until you stand still.
            if (heldGrim && !InventoryActions.canClick(player, true)) return;
            click(player, heldSlot, heldOriginal);
        } else {
            // Grim flags a slot change after an attack or a use in the same tick (PacketOrderE): try next tick.
            if (!PacketOrder.canChangeSlot()) return;
            // A Silent hold goes back to whatever the client holds now, even a slot scrolled to meanwhile.
            if (heldServer) ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
            else select(heldOriginal);
        }
        clear();
    }

    private static void clear() {
        holder = null;
        heldPlayer = null;
        heldMode = null;
        heldSlot = -1;
        heldOriginal = -1;
        heldUntil = 0L;
        heldGrim = false;
        heldServer = false;
    }

    /** Puts the slot in the server's hand only; the client keeps its own selected slot. */
    private static void serverSelect(int slot) {
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$setCarriedIndex(slot);
        MC.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
    }

    /** Whether {@code slot}'s item can go in the hand now; a held swap in the way notes that {@code owner} wanted it. */
    private static boolean canSwap(Object owner, LocalPlayer player, SwapMode mode, int slot) {
        if (pending()) {
            want(owner);
            return false;
        }
        if (mode == SwapMode.Alt) return player.containerMenu == player.inventoryMenu && slot < Inventory.INVENTORY_SIZE;
        return slot < Inventory.getSelectionSize();
    }

    /** The vanilla number-key swap: inventory {@code slot} trades places with hotbar slot {@code hotbar}. */
    private static void click(LocalPlayer player, int slot, int hotbar) {
        int menuSlot = slot < Inventory.getSelectionSize() ? InventoryMenu.USE_ROW_SLOT_START + slot : slot;
        MC.gameMode.handleContainerInput(player.inventoryMenu.containerId, menuSlot, hotbar, ContainerInput.SWAP, player);
    }
}
