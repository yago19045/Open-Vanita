package vanita.client.impl.util.world;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import vanita.client.impl.util.player.Swings;

import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Places a block the way a click would: against a solid neighbour's face, with the held item. The caller aims at
 * {@link Placement#hit()} first (the rotation is its business) and then calls {@link #place}.
 */
public final class BlockPlacer {
    /** {@link #findItem} result for the offhand. */
    public static final int OFFHAND = -2;
    public static final int NONE = -1;

    /** Where to click: {@code neighbor}'s {@code face}, at {@code hit}, to fill {@code pos}. */
    public record Placement(BlockPos pos, BlockPos neighbor, Direction face, Vec3 hit) {}

    private BlockPlacer() {}

    /** The offhand, then the held slot, then the rest of the hotbar; {@link #NONE} if nothing matches. */
    public static int findItem(LocalPlayer player, Predicate<ItemStack> matches) {
        return findItem(player, matches, false);
    }

    /**
     * The offhand, then the held slot, then the rest of the hotbar and, with {@code inventory}, the main inventory
     * (9-35); {@link #NONE} if nothing matches.
     */
    public static int findItem(LocalPlayer player, Predicate<ItemStack> matches, boolean inventory) {
        Inventory inv = player.getInventory();
        return findIn(player.getOffhandItem(), inv.getSelectedSlot(), inv::getItem, matches, inventory);
    }

    /**
     * {@link #findItem}'s search order over plain stacks: {@code slots} gives inventory slot i's stack. Public for the
     * tests (@VisibleForTesting).
     */
    public static int findIn(ItemStack offhand, int selected, IntFunction<ItemStack> slots, Predicate<ItemStack> matches,
                             boolean inventory) {
        if (matches.test(offhand)) return OFFHAND;
        if (matches.test(slots.apply(selected))) return selected;
        int end = inventory ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
        for (int i = 0; i < end; i++) {
            if (matches.test(slots.apply(i))) return i;
        }
        return NONE;
    }

    /**
     * The first of {@code preferred} that matches, in order, searched in the offhand and the hotbar first; only when
     * none is there, and with {@code inventory}, in the main inventory (9-35) in the same order. So a later block in
     * the hotbar beats an earlier one in the inventory. {@link #NONE} if nothing matches.
     */
    public static int findFirst(LocalPlayer player, List<Predicate<ItemStack>> preferred, boolean inventory) {
        Inventory inv = player.getInventory();
        return findFirstIn(player.getOffhandItem(), inv.getSelectedSlot(), inv::getItem, preferred, inventory);
    }

    /** {@link #findFirst}'s search over plain stacks, like {@link #findIn}. Public for the tests (@VisibleForTesting). */
    public static int findFirstIn(ItemStack offhand, int selected, IntFunction<ItemStack> slots,
                                  List<Predicate<ItemStack>> preferred, boolean inventory) {
        for (Predicate<ItemStack> matches : preferred) {
            int slot = findIn(offhand, selected, slots, matches, false);
            if (slot != NONE) return slot;
        }
        if (!inventory) return NONE;
        for (Predicate<ItemStack> matches : preferred) {
            for (int i = Inventory.getSelectionSize(); i < Inventory.INVENTORY_SIZE; i++) {
                if (matches.test(slots.apply(i))) return i;
            }
        }
        return NONE;
    }

    /** A full, solid block that stays put: no sand or gravel, nothing with a block entity. */
    public static boolean isSolidBlock(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        Block block = item.getBlock();
        if (block instanceof FallingBlock || block instanceof BaseEntityBlock) return false;
        return block.defaultBlockState().isCollisionShapeFullBlock(MC.level, BlockPos.ZERO);
    }

    public static ItemStack stackAt(LocalPlayer player, int slot) {
        return slot == OFFHAND ? player.getOffhandItem() : player.getInventory().getItem(slot);
    }

    /**
     * How to fill {@code pos} with {@code stack}'s block: the reachable neighbour face closest to the eyes. Null when
     * the spot is taken, an entity is in the way or nothing solid is next to it.
     */
    public static Placement plan(LocalPlayer player, BlockPos pos, ItemStack stack) {
        return plan(player, pos, stack, false);
    }

    /**
     * How to fill {@code pos} with {@code stack}'s block: the reachable neighbour face closest to the eyes. Null when
     * the spot is taken, an entity is in the way or nothing solid is next to it (unless {@code airPlace} allows air placement).
     */
    public static Placement plan(LocalPlayer player, BlockPos pos, ItemStack stack, boolean airPlace) {
        if (!(stack.getItem() instanceof BlockItem item)) return null;
        Level level = player.level();
        if (!level.getBlockState(pos).canBeReplaced()) return null;
        BlockState placed = item.getBlock().defaultBlockState();
        if (!level.isUnobstructed(placed, pos, CollisionContext.placementContext(player))) return null;

        Vec3 eye = player.getEyePosition();
        double reach = player.blockInteractionRange();
        Placement best = null;
        double bestDist = Double.MAX_VALUE;
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (level.getBlockState(neighbor).canBeReplaced()) continue;
            Direction face = dir.getOpposite();
            Vec3 hit = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            double dist = eye.distanceTo(hit);
            if (dist > reach || dist >= bestDist) continue;
            best = new Placement(pos.immutable(), neighbor.immutable(), face, hit);
            bestDist = dist;
        }
        if (best != null) return best;
        if (airPlace) {
            Vec3 hit = Vec3.atCenterOf(pos);
            if (eye.distanceTo(hit) <= reach) {
                return new Placement(pos.immutable(), pos.immutable(), Direction.UP, hit);
            }
        }
        return null;
    }

    /**
     * Clicks now with the item in {@code slot}, then puts the held slot back. Sneaks for the click when the neighbour
     * would open or toggle instead. True when the client placed it.
     */
    public static boolean place(LocalPlayer player, Placement placement, int slot) {
        if (MC.gameMode == null || MC.getConnection() == null || slot == NONE) return false;
        InteractionHand hand = slot == OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Inventory inventory = player.getInventory();
        int previous = inventory.getSelectedSlot();
        boolean swap = slot != OFFHAND && slot != previous;

        Input sent = player.getLastSentInput();
        boolean sneak = !sent.shift() && interactive(player.level().getBlockState(placement.neighbor()), player.level(), placement.neighbor());
        if (sneak) MC.getConnection().send(new ServerboundPlayerInputPacket(withShift(sent, true)));
        if (swap) inventory.setSelectedSlot(slot);
        boolean placed;
        try {
            // As vanilla's startUseItem: the held stack's swing, local only (26.3 sends no swing packet for a use).
            SwingAnimation swing = player.getItemInHand(hand).getInteractAnimation();
            placed = MC.gameMode.useItemOn(player, hand, new BlockHitResult(placement.hit(), placement.face(), placement.neighbor(), false))
                    .consumesAction();
            if (placed) Swings.use(player, hand, swing);
        } finally {
            if (swap) inventory.setSelectedSlot(previous);
            if (sneak) MC.getConnection().send(new ServerboundPlayerInputPacket(sent));
        }
        return placed;
    }

    /**
     * Hachimi's GrimAirplace: the held block goes to the offhand (the F key's packet), is placed from there, and goes
     * back. Both swaps are made on the client too, so its prediction places the same stack the server does.
     */
    public static boolean placeFromOffhand(LocalPlayer player, Placement placement) {
        if (MC.getConnection() == null || !vanita.client.impl.util.player.ClickBudget.roomForOffhandPlace()) return false;
        swapHands(player);
        try {
            return place(player, placement, OFFHAND);
        } finally {
            swapHands(player);
        }
    }

    private static void swapHands(LocalPlayer player) {
        MC.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.DOWN));
        net.minecraft.world.item.ItemStack main = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, player.getOffhandItem());
        player.setItemInHand(InteractionHand.OFF_HAND, main);
    }

    /** Blocks that react to a click instead of taking a block against them. */
    private static boolean interactive(BlockState state, Level level, BlockPos pos) {
        Block block = state.getBlock();
        return block instanceof BaseEntityBlock || block instanceof DoorBlock || block instanceof TrapDoorBlock
                || block instanceof ButtonBlock || block instanceof LeverBlock || block instanceof FenceGateBlock
                || block instanceof BedBlock || state.getMenuProvider(level, pos) != null;
    }

    private static Input withShift(Input input, boolean shift) {
        return new Input(input.forward(), input.backward(), input.left(), input.right(), input.jump(), shift, input.sprint());
    }
}
