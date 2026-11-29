package vanita.client.impl.util.player;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.mixin.LocalPlayerAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.util.function.BooleanSupplier;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Inventory moves Grim accepts, shared by AutoTotem, AutoExp and Replenish. Grim flags a container click while the
 * server has you sprinting (MultiActionsC): on Grim every click goes between a STOP_SPRINTING and a START_SPRINTING,
 * as Hachimi's Disabler does, so walking and sprinting no longer hold clicks back; sneaking still does; a slot change or an offhand swap needs a tick free of the actions PacketOrder
 * tracks. One action per tick across the modules. Slots are inventory indexes: 0-8 the hotbar, 9-35 the main
 * inventory. Client thread only.
 */
public final class InventoryActions {
    /** The player and tickCount of the last action: one action per tick. */
    private static LocalPlayer actedPlayer;
    private static int actedTick;
    /** Clicks inside the click being wrapped (an Alt swap and its way back): only the outermost one is wrapped. */
    private static int clickDepth;
    private static boolean stoppedSprint;
    /** Inside {@link #forTotem}: the action may use the totem part of the {@link ClickBudget}. */
    private static boolean totemMove;
    /** When a stack was first seen on the cursor with no screen open (nanoTime), and the last tick it was seen. */
    private static long carriedSince;
    private static int carriedTick = Integer.MIN_VALUE;

    private InventoryActions() {}

    /** The inventory menu slot of inventory slot {@code invSlot}: the hotbar is the use row (36-44). */
    public static int menuSlot(int invSlot) {
        return invSlot < Inventory.SELECTION_SIZE ? InventoryMenu.USE_ROW_SLOT_START + invSlot : invSlot;
    }

    /** The input the server last got has no movement key, and the player neither sprints nor sneaks. */
    public static boolean still(LocalPlayer player) {
        Input input = player.getLastSentInput();
        return !input.forward() && !input.backward() && !input.left() && !input.right()
                && !input.shift() && !player.isSprinting();
    }

    /** No inventory action went out this tick. */
    public static boolean free(LocalPlayer player) {
        return player != actedPlayer || player.tickCount != actedTick;
    }

    /**
     * A container click can go now: the player's own inventory is the open menu, the cursor is empty, the tick is
     * free, and with {@code grim} the server does not have you sneaking (the sprint is hidden by {@link #beforeClick}).
     */
    public static boolean canClick(LocalPlayer player, boolean grim) {
        return canClick(player, grim, 1);
    }

    /** {@link #canClick} for an action of {@code clicks} clicks, within the {@link ClickBudget}. */
    private static boolean canClick(LocalPlayer player, boolean grim, int clicks) {
        if (MC.gameMode == null || player.containerMenu != player.inventoryMenu) return false;
        if (!player.containerMenu.getCarried().isEmpty()) {
            returnCarried(player);
            return false;
        }
        carriedTick = Integer.MIN_VALUE;
        return free(player) && room(clicks) && (!grim || grimClickOk(player.getLastSentInput().shift()));
    }

    /** Grim: a click may go unless the server has you sneaking. */
    static boolean grimClickOk(boolean serverSneaking) {
        return !serverSneaking;
    }

    /** Grim MultiActionsC: the click must not reach the server while it has you sprinting. */
    static boolean sprintWrap(boolean grim, boolean serverSprinting) {
        return grim && serverSprinting;
    }

    /** MixinMultiPlayerGameMode, before every container click: on Grim, the server stops sprinting first. */
    public static void beforeClick(LocalPlayer player) {
        if (clickDepth++ > 0 || player == null) return;
        stoppedSprint = sprintWrap(AntiCheat.grimInventory(), ((LocalPlayerAccessor) player).vanita$getWasSprinting());
        if (stoppedSprint) player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
    }

    /** MixinMultiPlayerGameMode, after every container click: the sprint {@link #beforeClick} hid comes back. */
    public static void afterClick(LocalPlayer player) {
        if (--clickDepth > 0) return;
        clickDepth = 0;
        if (stoppedSprint && player != null) player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        stoppedSprint = false;
    }

    /**
     * Puts hotbar {@code hotbarSlot}'s item in the offhand with the F-key action, no click, so it works while moving.
     * The swap acts on the slot the server holds, which can differ from the client's selection (the tick sends it
     * later, and a slot the server set itself is not noted as sent), so it first sends the client's selected slot when
     * the server holds another, then selects {@code hotbarSlot} if it differs, swaps, and selects back.
     * False, sending nothing, when the tick is taken, Grim would flag it, or the server would ignore the swap (the
     * client still loading, dead or spectating) and so never correct the local one.
     */
    public static boolean offhandSwap(LocalPlayer player, int hotbarSlot) {
        if (MC.getConnection() == null || MC.gameMode == null) return false;
        if (hotbarSlot < 0 || hotbarSlot >= Inventory.SELECTION_SIZE) return false;
        // The server drops the swap without a slot update while the client loads, is dead or spectates.
        if (player.isSpectator() || !player.isAlive() || !MC.getConnection().hasClientLoaded()) return false;
        int selected = player.getInventory().getSelectedSlot();
        MultiPlayerGameModeAccessor gameMode = (MultiPlayerGameModeAccessor) MC.gameMode;
        // The server's slot lags a slot the server itself set (pick block, plugins) until gameMode.tick: send it first.
        boolean sync = gameMode.vanita$carriedIndex() != selected;
        boolean change = hotbarSlot != selected;
        if (!free(player) || !room(1) || !PacketOrder.canSwapOffhand() || ((sync || change) && !PacketOrder.canChangeSlot())) return false;
        if (sync) gameMode.vanita$syncSlot();
        if (change) HotbarSwap.select(hotbarSlot);
        MC.getConnection().send(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
        // The server swaps without telling the client at once; swap here too so the next tick sees it.
        ItemStack hand = player.getInventory().getItem(hotbarSlot);
        player.getInventory().setItem(hotbarSlot, player.getOffhandItem());
        player.setItemInHand(InteractionHand.OFF_HAND, hand);
        if (change) HotbarSwap.select(selected);
        acted(player);
        return true;
    }

    /** A SWAP click: inventory {@code invSlot} trades with hotbar slot {@code button} (0-8) or the offhand (40). */
    public static boolean clickSwap(LocalPlayer player, int invSlot, int button, boolean grim) {
        if (!canClick(player, grim)) return false;
        MC.gameMode.handleContainerInput(player.inventoryMenu.containerId, menuSlot(invSlot), button, ContainerInput.SWAP, player);
        acted(player);
        return true;
    }

    /**
     * Moves {@code fromSlot}'s stack onto {@code toSlot}'s: pick it up, drop it on the target (it fills up to the max),
     * and put back what is left on the cursor.
     */
    public static boolean merge(LocalPlayer player, int fromSlot, int toSlot, boolean grim) {
        if (!canClick(player, grim, 3)) return false;
        int id = player.inventoryMenu.containerId;
        MC.gameMode.handleContainerInput(id, menuSlot(fromSlot), 0, ContainerInput.PICKUP, player);
        MC.gameMode.handleContainerInput(id, menuSlot(toSlot), 0, ContainerInput.PICKUP, player);
        if (!player.containerMenu.getCarried().isEmpty()) {
            MC.gameMode.handleContainerInput(id, menuSlot(fromSlot), 0, ContainerInput.PICKUP, player);
        }
        acted(player);
        return true;
    }

    /** Trades the stacks of two inventory menu slots (armor is 5-8, the hotbar 36-44) with up to three clicks. */
    public static boolean swapMenu(LocalPlayer player, int menuA, int menuB, boolean grim) {
        if (!canClick(player, grim, 3)) return false;
        int id = player.inventoryMenu.containerId;
        MC.gameMode.handleContainerInput(id, menuA, 0, ContainerInput.PICKUP, player);
        MC.gameMode.handleContainerInput(id, menuB, 0, ContainerInput.PICKUP, player);
        if (!player.containerMenu.getCarried().isEmpty()) {
            MC.gameMode.handleContainerInput(id, menuA, 0, ContainerInput.PICKUP, player);
        }
        acted(player);
        return true;
    }

    /** A shift click on inventory menu slot {@code menuSlot}. */
    public static boolean quickMove(LocalPlayer player, int menuSlot, boolean grim) {
        if (!canClick(player, grim)) return false;
        MC.gameMode.handleContainerInput(player.inventoryMenu.containerId, menuSlot, 0, ContainerInput.QUICK_MOVE, player);
        acted(player);
        return true;
    }

    /**
     * AutoTotem and MainHand: {@code action} may use the totem part of the {@link ClickBudget}, so a burst of
     * placements or other clicks never keeps a totem out.
     */
    public static boolean forTotem(BooleanSupplier action) {
        boolean outer = totemMove;
        totemMove = true;
        try {
            return action.getAsBoolean();
        } finally {
            totemMove = outer;
        }
    }

    private static boolean room(int clicks) {
        return totemMove && clicks <= 1 ? ClickBudget.roomForTotem() : ClickBudget.roomFor(clicks);
    }

    /**
     * A stack left on the cursor with no screen open (a click the server answered differently, an elytra swap cut
     * short) blocks every inventory action until it is put down. The server fixes its own cursor after a closed
     * screen one round trip later, so it waits that long (ping plus a margin); then it goes back: on the empty chest
     * slot for an elytra or chestplate, onto a stack it joins, or into an empty main inventory or hotbar slot.
     */
    private static void returnCarried(LocalPlayer player) {
        if (MC.gui.screen() != null) {
            carriedTick = Integer.MIN_VALUE;
            return;
        }
        long now = System.nanoTime();
        // Not seen last tick: a new stack, its wait starts now.
        if (player.tickCount - carriedTick > 1 || player.tickCount < carriedTick) carriedSince = now;
        carriedTick = player.tickCount;
        if (!stuck(carriedSince, now, ping(player)) || !free(player) || !ClickBudget.roomFor(1)) return;
        if (AntiCheat.grimInventory() && !grimClickOk(player.getLastSentInput().shift())) return;
        InventoryMenu menu = player.inventoryMenu;
        ItemStack carried = menu.getCarried();
        boolean[] empty = new boolean[menu.slots.size()];
        boolean[] merges = new boolean[menu.slots.size()];
        for (int i = 0; i < menu.slots.size(); i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            empty[i] = stack.isEmpty();
            merges[i] = !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, carried) && stack.getCount() < stack.getMaxStackSize();
        }
        Equippable equippable = carried.get(DataComponents.EQUIPPABLE);
        int armor = equippable != null && equippable.slot() == EquipmentSlot.CHEST ? CHEST_MENU_SLOT : -1;
        int slot = returnSlot(empty, merges, armor);
        if (slot < 0) return;
        MC.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, player);
        carriedTick = Integer.MIN_VALUE;
        acted(player);
    }

    private static int ping(LocalPlayer player) {
        ClientPacketListener connection = MC.getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(player.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    private static final int CHEST_MENU_SLOT = 6;

    /** The cursor has held its stack since {@code sinceNanos} longer than a round trip ({@code pingMs}) plus 150 ms. */
    static boolean stuck(long sinceNanos, long nowNanos, int pingMs) {
        return nowNanos - sinceNanos >= (Math.max(0, pingMs) + 150) * 1_000_000L;
    }

    /**
     * Where the cursor's stack goes back, by menu slot: {@code armor} when it is empty, a main inventory or hotbar slot
     * it joins, then an empty one, the main inventory first; -1 for none. Never the crafting grid.
     */
    static int returnSlot(boolean[] empty, boolean[] merges, int armor) {
        if (armor >= 0 && armor < empty.length && empty[armor]) return armor;
        int end = Math.min(InventoryMenu.USE_ROW_SLOT_END, empty.length);
        for (int i = InventoryMenu.INV_SLOT_START; i < end; i++) {
            if (merges[i]) return i;
        }
        for (int i = InventoryMenu.INV_SLOT_START; i < end; i++) {
            if (empty[i]) return i;
        }
        return -1;
    }

    private static void acted(LocalPlayer player) {
        actedPlayer = player;
        actedTick = player.tickCount;
    }
}
