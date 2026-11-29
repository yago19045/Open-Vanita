package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Right after the Speedmine breaks a block beside an enemy's feet that stands on obsidian or bedrock, puts a crystal
 * on that obsidian at once. When the block's drop lies in the crystal's room, it fills the spot with a block that
 * drops nothing when mined (glass, leaves or ice) instead: the block pushes the drop out, the Speedmine waits on it
 * until the drop is gone (and Wait ticks have passed), breaks it, and that break gets its crystal.
 */
@AutoService(Module.class)
public class Penetrate extends Module {
    public enum Fill { Glass, Leaf, Ice }

    public final EnumSetting<Fill> fill = enm("Block", "The block that pushes the drop out", Fill.Glass);
    public final NumberSetting delay = num("Delay", "Ticks between two fill blocks", 0, 20, 0, 1, null, null).withSuffix("t");
    public final NumberSetting push = num("Wait", "Ticks the Speedmine waits on the fill block so the drop gets pushed out", 0, 20, 4, 1, null, null).withSuffix("t");
    public final EnumSetting<SwapMode> swap = enm("Swap", "How the items get into your hand", SwapMode.Silent);
    public final BooleanSetting inventory = bool("Inventory", "Also takes items from the main inventory, swapping with Alt", true);
    public final BooleanSetting rotate = bool("Rotate", "Looks at each spot before placing", true);
    public final NumberSetting placeRange = num("PlaceRange", "How far the blocks and the crystal are placed", 0, 6, 4.5, 0.1, null, null).withSuffix("b");
    public final BooleanSetting airPlace = bool("AirPlace", "Places the fill block with nothing to click against", false);
    public final BooleanSetting groundOnly = bool("GroundOnly", "Only while you stand on blocks (or a ladder)", false);
    public final BooleanSetting pauseOnFlying = bool("PauseOnFlying", "Pauses while you fly with an elytra", false);
    public final BooleanSetting pauseInFluid = bool("PauseInFluid", "Pauses while you are in water or lava", false);

    private int wait;
    /** The fill block placed last and the ticks the Speedmine still waits on it. */
    private BlockPos pushing;
    private int pushTicks;

    public Penetrate() {
        super("Penetrate", "Crystals the spot of an enemy's surround block as soon as you break it", Category.COMBAT);
        listen(MineEvent.Broken.class, event -> {
            // The secondary break ends in the server's own tick, later than this.
            if (!event.delayed()) onBreak(event.pos());
        });
        listen(MineEvent.Stopped.class, event -> onBreak(event.pos()));
    }

    @Override
    public void onEnable() {
        wait = 0;
        pushing = null;
        pushTicks = 0;
    }

    @Override
    public void onTick() {
        if (wait > 0) wait--;
        if (pushTicks > 0 && --pushTicks == 0) pushing = null;
    }

    /**
     * Speedmine: do not break {@code pos} yet. It is a fill block beside an enemy whose drop is still in the crystal's
     * room, or was placed less than Wait ticks ago: breaking it now would leave the drop there and fail the crystal.
     */
    public static boolean holds(BlockPos pos) {
        Penetrate module = Manager.MODULE.get(Penetrate.class);
        if (module == null || !module.isEnabled() || MC.player == null || MC.level == null) return false;
        if (!fillBlock(MC.level.getBlockState(pos))) return false;
        if (pos.equals(module.pushing)) return true;
        return besideEnemy(MC.player, pos) && dropIn(pos);
    }

    private static boolean fillBlock(BlockState state) {
        return state.getBlock() instanceof TransparentBlock || state.getBlock() instanceof LeavesBlock
                || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE);
    }

    /** An item lies in the 1x2 room a crystal on the block below {@code pos} needs. */
    private static boolean dropIn(BlockPos pos) {
        AABB room = new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 2, pos.getZ() + 1);
        return !MC.level.getEntitiesOfClass(ItemEntity.class, room).isEmpty();
    }

    private void onBreak(BlockPos pos) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || !player.isAlive()) return;
        if (groundOnly.get() && !player.onGround() && !(MC.level.getBlockState(player.blockPosition()).getBlock() instanceof LadderBlock)) return;
        if (pauseOnFlying.get() && player.isFallFlying()) return;
        if (pauseInFluid.get() && (player.isInWater() || player.isInLava())) return;
        if (MultiTask.shouldPause(this) || !besideEnemy(player, pos)) return;
        BlockState base = MC.level.getBlockState(pos.below());
        if (!base.is(Blocks.OBSIDIAN) && !base.is(Blocks.BEDROCK)) return;
        boolean useInventory = inventory.get() && swap.get() != SwapMode.None;
        if (!dropIn(pos)) {
            int crystal = BlockPlacer.findItem(player, stack -> stack.is(Items.END_CRYSTAL), useInventory);
            if (crystal != BlockPlacer.NONE) crystal(player, pos.below(), crystal);
            return;
        }
        if (wait > 0) return;
        int block = BlockPlacer.findItem(player, this::fills, useInventory);
        if (block == BlockPlacer.NONE) return;
        // The block the Speedmine just broke is still there for the client until the server answers.
        BlockPlacer.Placement click = BlockPlacer.plan(player, pos, BlockPlacer.stackAt(player, block), airPlace.get());
        if (click == null || player.getEyePosition().distanceTo(click.hit()) > placeRange.getDouble()) return;
        if (placeBlock(player, click, block)) {
            wait = delay.getInt();
            pushing = pos.immutable();
            pushTicks = push.getInt() + 1;
        }
    }

    /** {@code pos} is beside a block an enemy's feet are in. */
    private static boolean besideEnemy(LocalPlayer player, BlockPos pos) {
        for (Player other : MC.level.players()) {
            if (other == player || !other.isAlive() || Manager.FRIEND.contains(other.getGameProfile().name())) continue;
            for (BlockPos feet : feet(other)) {
                for (Direction dir : Direction.values()) {
                    if (feet.relative(dir).equals(pos)) return true;
                }
            }
        }
        return false;
    }

    private static List<BlockPos> feet(Player player) {
        List<BlockPos> out = new ArrayList<>();
        AABB box = new AABB(player.getX() - 0.3, player.getY(), player.getZ() - 0.3, player.getX() + 0.3, player.getY() + 0.4, player.getZ() + 0.3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            out.add(pos.immutable());
        }
        return out;
    }

    /** A block that drops nothing when broken without silk touch. */
    private boolean fills(ItemStack stack) {
        return switch (fill.get()) {
            case Glass -> stack.getItem() instanceof BlockItem item && item.getBlock() instanceof TransparentBlock;
            case Leaf -> stack.getItem() instanceof BlockItem item && item.getBlock() instanceof LeavesBlock;
            case Ice -> stack.is(Items.PACKED_ICE) || stack.is(Items.BLUE_ICE);
        };
    }

    private static boolean swapReady(LocalPlayer player, int slot) {
        if (slot >= 0 && slot != player.getInventory().getSelectedSlot()
                && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return false;
        return InventorySwap.ready(player, slot);
    }

    private boolean placeBlock(LocalPlayer player, BlockPlacer.Placement click, int slot) {
        if (!swapReady(player, slot)) return false;
        boolean[] placed = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            if (rotate.get()) aim(player, click.hit());
            int held = slot == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            placed[0] = BlockPlacer.place(player, click, held);
        });
        return placed[0];
    }

    private void crystal(LocalPlayer player, BlockPos base, int slot) {
        Vec3 hit = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        if (player.getEyePosition().distanceTo(hit) > placeRange.getDouble() || !swapReady(player, slot)) return;
        InteractionHand hand = slot == BlockPlacer.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            if (rotate.get()) aim(player, hit);
            if (MC.gameMode.useItemOn(player, hand, new BlockHitResult(hit, Direction.UP, base, false)).consumesAction()) Swings.use(player, hand);
        });
    }

    private static void aim(LocalPlayer player, Vec3 point) {
        Vec3 eye = player.getEyePosition();
        float[] aim = AutoCrystal.sendable(player, RotationMath.rotation(eye.x, eye.y, eye.z, point.x, point.y, point.z));
        AimArbiter.sendNow(aim[0], aim[1]);
    }
}
