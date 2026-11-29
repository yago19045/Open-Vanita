package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.Collections;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Pushes an enemy who is partly inside blocks (burrowed, phased) out with a piston. For each block their feet are in
 * and each side, when their box moved out to that side would be free, it puts a piston behind them facing that side,
 * at the feet or at the head, with a redstone block to power it. Merge instead pushes them fully into a block they
 * already reach into. A piston or power already in place is used.
 */
@AutoService(Module.class)
public class PistonKick extends PlaceModule {
    /** The corners of a player's feet, as offsets from their position. */
    private static final double[][] CORNERS = {{0.3, 0.3}, {0.3, -0.3}, {-0.3, 0.3}, {-0.3, -0.3}};
    /** How far into the next block a push moves a player: the piston head's reach past the block edge. */
    private static final double PUSH = 0.8;

    public final NumberSetting targetRange = num("TargetRange", "How far the target can be", 0, 12, 6, 0.5, null, null).withSuffix("b");
    public final NumberSetting placeRange = num("PlaceRange", "How far the piston and the power are placed", 0, 6, 4.5, 0.1, null, null).withSuffix("b");
    public final NumberSetting pushDelay = num("PushDelay", "Ticks between two pushes", 0, 20, 2, 1, null, null).withSuffix("t");
    public final BooleanSetting oldPlace = bool("1.12", "Skips pistons that 1.12 would turn up or down by your position", false);
    public final BooleanSetting inAir = bool("InAir", "Also targets players in the air", true);
    public final BooleanSetting outOfBlock = bool("OutOfBlock", "Pushes enemies out of the blocks they are in", true);
    public final BooleanSetting merge = bool("Merge", "Pushes enemies fully into a block they reach into", false);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Skips players without armor", false);

    private int wait;
    private Player target;

    public PistonKick() {
        super("PistonKick", "Pushes burrowed enemies out with pistons", Category.COMBAT, false);
        ownSettingsFirst();
        hide(delay, blocksPerTick, strictDirection, raytrace, attack, render, fill, outline, lineWidth, fade, fadeTime);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        wait = 0;
        target = null;
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getGameProfile().name();
    }

    /** Nothing for the shared round: the piston and its power go together in {@link #afterPlacing}. */
    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        return Collections.emptyList();
    }

    @Override
    protected int blockSlot(LocalPlayer player) {
        return pistonSlot(player);
    }

    @Override
    protected String blockName() {
        return "pistons";
    }

    @Override
    protected void afterPlacing(LocalPlayer player) {
        target = null;
        if (wait > 0) {
            wait--;
            return;
        }
        if (player.isPassenger() || player.isSleeping() || MultiTask.shouldPause(this)) return;
        int piston = pistonSlot(player);
        if (piston == BlockPlacer.NONE) return;
        int power = BlockPlacer.findItem(player, stack -> stack.is(Items.REDSTONE_BLOCK), useInventory());
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || other.isCreative() || (ignoreNakeds.get() && !armored(other))) continue;
            if (player.distanceTo(other) > targetRange.getDouble() || (!inAir.get() && !other.onGround())) continue;
            if (!collides(other, other.getBoundingBox().deflate(0.07))) continue;
            if ((outOfBlock.get() && out(player, other, piston, power)) || (merge.get() && merge(player, other, piston, power))) {
                target = other;
                wait = pushDelay.getInt();
                return;
            }
        }
    }

    /** A push from a feet block towards a side where the moved box is free. */
    private boolean out(LocalPlayer player, Player other, int piston, int power) {
        double height = other.getPose() == Pose.SWIMMING ? 0.6 : 1.8;
        for (double[] corner : CORNERS) {
            BlockPos cell = BlockPos.containing(other.getX() + corner[0], other.getY(), other.getZ() + corner[1]);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                double x = pushedX(other, cell, dir), z = pushedZ(other, cell, dir);
                AABB moved = new AABB(x - 0.3, other.getY(), z - 0.3, x + 0.3, other.getY() + height, z + 0.3);
                if (!collides(other, moved) && kick(player, other, cell, dir, piston, power)) return true;
            }
        }
        return false;
    }

    /** A push from a feet block into the block beside it that the enemy's box already reaches into. */
    private boolean merge(LocalPlayer player, Player other, int piston, int power) {
        AABB box = other.getBoundingBox().deflate(0.07);
        for (double[] corner : CORNERS) {
            BlockPos cell = BlockPos.containing(other.getX() + corner[0], other.getY(), other.getZ() + corner[1]);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos next = BlockPos.containing(pushedX(other, cell, dir), other.getY(), pushedZ(other, cell, dir));
                if (new AABB(next).intersects(box) && kick(player, other, cell, dir, piston, power)) return true;
            }
        }
        return false;
    }

    private static double pushedX(Player other, BlockPos cell, Direction dir) {
        return dir.getAxis() == Direction.Axis.X ? cell.getX() + 0.5 + dir.getStepX() * PUSH : other.getX();
    }

    private static double pushedZ(Player other, BlockPos cell, Direction dir) {
        return dir.getAxis() == Direction.Axis.Z ? cell.getZ() + 0.5 + dir.getStepZ() * PUSH : other.getZ();
    }

    /** A piston behind {@code cell} pushing towards {@code dir}, at the feet or (standing) at the head. */
    private boolean kick(LocalPlayer player, Player other, BlockPos cell, Direction dir, int piston, int power) {
        BlockPos behind = cell.relative(dir.getOpposite());
        if (push(player, behind, dir, piston, power)) return true;
        return other.getPose() != Pose.SWIMMING && push(player, behind.above(), dir, piston, power);
    }

    /** A piston at {@code pos} facing {@code dir}: one there, or a new one, and power for it. True when it went out. */
    private boolean push(LocalPlayer player, BlockPos pos, Direction dir, int piston, int power) {
        Level level = player.level();
        BlockState front = level.getBlockState(pos.relative(dir));
        if (!front.isAir() && front.getPistonPushReaction() != PushReaction.POPPED) return false;
        if (!reach(player, Vec3.atCenterOf(pos))) return false;
        BlockState state = level.getBlockState(pos);
        boolean there = state.getBlock() instanceof PistonBaseBlock;
        if (there && (state.getValue(PistonBaseBlock.FACING) != dir || state.getValue(PistonBaseBlock.EXTENDED))) return false;
        if (!there && (!state.canBeReplaced() || (oldPlace.get() && turnsVertical(player, pos)))) return false;
        if (powered(level, pos, dir)) {
            // Powered and still in: it cannot move. Powered and empty: the piston alone does it.
            return !there && placeBlock(player, pos, piston, dir);
        }
        if (power == BlockPlacer.NONE) return false;
        boolean pistonFirst = !there && BlockPlacer.plan(player, pos, new ItemStack(Items.PISTON), on(airPlace)) != null;
        for (Direction side : PistonCrystalMath.powerSides(dir)) {
            BlockPos spot = pos.relative(side);
            if (!level.getBlockState(spot).canBeReplaced() || !reach(player, Vec3.atCenterOf(spot))) continue;
            if (there) {
                if (placeBlock(player, spot, power, null)) return true;
                continue;
            }
            if (pistonFirst) return placeBlock(player, pos, piston, dir) && placeBlock(player, spot, power, null);
            // The power first gives the piston something to click.
            if (BlockPlacer.plan(player, spot, new ItemStack(Items.REDSTONE_BLOCK), on(airPlace)) != null) {
                return placeBlock(player, spot, power, null) && placeBlock(player, pos, piston, dir);
            }
        }
        return false;
    }

    /** 1.12 turns a piston up or down when you are within 2 blocks across and above it by 2, or below its bottom. */
    private static boolean turnsVertical(LocalPlayer player, BlockPos pos) {
        if (Math.abs(player.getX() - (pos.getX() + 0.5)) >= 2 || Math.abs(player.getZ() - (pos.getZ() + 0.5)) >= 2) return false;
        double eye = player.getEyeY();
        return eye - pos.getY() > 2 || pos.getY() - eye > 0;
    }

    /** A power source next to {@code piston} on a side other than its front, as PistonBaseBlock checks it. */
    private static boolean powered(Level level, BlockPos piston, Direction facing) {
        for (Direction dir : Direction.values()) {
            if (dir != facing && level.hasSignal(piston.relative(dir), dir)) return true;
        }
        return false;
    }

    /** Some block's collision reaches into {@code box}. */
    private static boolean collides(Player other, AABB box) {
        for (VoxelShape shape : MC.level.getBlockCollisions(other, box)) {
            if (!shape.isEmpty()) return true;
        }
        return false;
    }

    private boolean reach(LocalPlayer player, Vec3 point) {
        return player.getEyePosition().distanceTo(point) <= placeRange.getDouble();
    }

    private int pistonSlot(LocalPlayer player) {
        return BlockPlacer.findItem(player, stack -> stack.is(Items.PISTON) || stack.is(Items.STICKY_PISTON), useInventory());
    }

    /** One block; a piston ({@code facing} not null) is placed looking away from {@code facing}, so it faces that way. */
    private boolean placeBlock(LocalPlayer player, BlockPos pos, int slot, Direction facing) {
        if (!swapReady(player, slot)) return false;
        BlockPlacer.Placement click = BlockPlacer.plan(player, pos, BlockPlacer.stackAt(player, slot), on(airPlace));
        if (click == null) return false;
        boolean[] placed = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            boolean rotated = false;
            if (facing != null) {
                float[] aim = aimAt(player, click.hit());
                float[] face = AutoCrystal.sendable(player, PistonCrystalMath.pistonAim(aim[0], aim[1], facing.getOpposite()));
                AimArbiter.sendNow(face[0], face[1]);
                rotated = true;
            } else if (on(rotate)) {
                float[] face = AutoCrystal.sendable(player, aimAt(player, click.hit()));
                AimArbiter.sendNow(face[0], face[1]);
                rotated = true;
            }
            int held = slot == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            boolean airClick = click.neighbor().equals(click.pos());
            placed[0] = airClick && held != BlockPlacer.OFFHAND && AntiCheat.grimAirPlace()
                    ? BlockPlacer.placeFromOffhand(player, click)
                    : BlockPlacer.place(player, click, held);
            if (rotated && AntiCheat.snapBack()) AimArbiter.sendNow(player.getYRot(), player.getXRot());
        });
        if (placed[0]) MultiTask.notePlaced(pos);
        return placed[0];
    }

    private static boolean swapReady(LocalPlayer player, int slot) {
        if (slot >= 0 && slot != player.getInventory().getSelectedSlot()
                && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return false;
        return InventorySwap.ready(player, slot);
    }
}
