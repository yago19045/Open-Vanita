package vanita.client.impl.util.world;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.util.player.ClickBudget;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Places with packets only: slot, swap with the offhand, click with the offhand, swap back, slot back, so the hand never
 * changes on the client. Hotbar slots only. At most nine blocks in 300 ms and one crystal or base swap sequence a tick.
 * Client thread only.
 */
public final class OffhandPlacer {
    private static final int MAX_PLACEMENTS = 9;
    private static final long WINDOW_MS = 300L;
    private static final double BLOCK_REACH = 5.154;

    private static final ArrayDeque<Long> RECENT = new ArrayDeque<>();
    private static boolean wasUsingItem;
    private static int lastSwapTick = -1;

    private OffhandPlacer() {}

    /** MixinLocalPlayer, end of sendChanges. */
    public static void afterTick() {
        wasUsingItem = MC.player != null && MC.player.isUsingItem();
    }

    public static boolean canPlace(LocalPlayer player, BlockPos pos) {
        return canPlace(player, pos, true);
    }

    public static boolean canPlace(LocalPlayer player, BlockPos pos, boolean allowAir) {
        if (MC.level.isOutsideBuildHeight(pos) || !MC.level.getBlockState(pos).canBeReplaced()) return false;
        if (Vec3.atCenterOf(pos).distanceTo(player.getEyePosition()) > BLOCK_REACH) return false;
        if (player.getBoundingBox().intersects(new AABB(pos))) return false;
        if (!allowAir && placeSide(player, pos) == null) return false;
        return MC.level.getEntitiesOfClass(Entity.class, new AABB(pos), entity -> !(entity instanceof ItemEntity)
                && !(entity instanceof ExperienceOrb) && !(entity instanceof ThrownExperienceBottle)
                && !(entity instanceof FireworkRocketEntity) && !(entity instanceof EndCrystal) && entity != player).isEmpty();
    }

    /** An entity other than an item or a crystal just placed there stops a crystal in {@code airPos}. */
    public static boolean crystalBlocked(BlockPos airPos) {
        for (Entity entity : MC.level.getEntities(null, new AABB(airPos))) {
            if (entity instanceof ItemEntity) continue;
            if (entity instanceof EndCrystal crystal && (crystal.tickCount < 5 || crystal.blockPosition().equals(airPos))) continue;
            return true;
        }
        return false;
    }

    public static boolean placeDirect(LocalPlayer player, BlockPos pos, int slot) {
        return placeDirect(player, pos, slot, true);
    }

    public static boolean placeDirect(LocalPlayer player, BlockPos pos, int slot, boolean allowAir) {
        BlockHitResult hit = blockHit(player, pos, allowAir);
        if (hit == null) return false;
        useThroughOffhand(slot, hit);
        RECENT.addLast(System.currentTimeMillis());
        return true;
    }

    /** One block, taking the tick's swap sequence: a crystal through the offhand must wait for the next tick. */
    public static boolean placeBase(LocalPlayer player, BlockPos pos, int slot) {
        return placeBase(player, pos, slot, true);
    }

    public static boolean placeBase(LocalPlayer player, BlockPos pos, int slot, boolean allowAir) {
        BlockHitResult hit = baseHit(player, pos, allowAir);
        if (hit == null) return false;
        useThroughOffhand(slot, hit);
        RECENT.addLast(System.currentTimeMillis());
        lastSwapTick = player.tickCount;
        return true;
    }

    /**
     * {@link #placeBase} would place now: the tick's swap sequence is free, nothing is in use, the 300 ms budget has
     * room and the spot takes a block. Sends nothing, so a caller can check before an inventory swap that would
     * otherwise be wasted.
     */
    public static boolean canPlaceBase(LocalPlayer player, BlockPos pos, boolean allowAir) {
        return baseHit(player, pos, allowAir) != null;
    }

    /**
     * {@link #placeCrystalOffhand} (with {@code offhand}) or {@link #placeCrystal} would place now. Sends nothing,
     * like {@link #canPlaceBase}.
     */
    public static boolean canPlaceCrystal(LocalPlayer player, BlockPos base, boolean trustBase, boolean offhand) {
        return (offhand ? offhandCrystalHit(player, base, trustBase) : crystalHit(player, base, trustBase)) != null;
    }

    /** The click for {@link #placeBase}, or null when it declines. Only drops expired budget entries. */
    private static BlockHitResult baseHit(LocalPlayer player, BlockPos pos, boolean allowAir) {
        return player.tickCount == lastSwapTick || !ClickBudget.roomForOffhandPlace() ? null : blockHit(player, pos, allowAir);
    }

    /** The click for {@link #placeCrystalOffhand}, or null when it declines. */
    private static BlockHitResult offhandCrystalHit(LocalPlayer player, BlockPos base, boolean trustBase) {
        return player.tickCount == lastSwapTick || !ClickBudget.roomForOffhandPlace() ? null : crystalHit(player, base, trustBase);
    }

    /**
     * An offhand swap sequence fits now: none went out this tick, the click budget has room for its two swaps and the
     * server is not refusing offhand places ({@link OffhandRefusal}).
     */
    public static boolean offhandPlaceReady(LocalPlayer player) {
        return player.tickCount != lastSwapTick && ClickBudget.roomForOffhandPlace()
                && OffhandRefusal.allowed(System.currentTimeMillis());
    }

    /** Every block that fits the budget in one swap sequence, once a tick. Returns the blocks sent. */
    public static List<BlockPos> placeBurst(LocalPlayer player, Collection<BlockPos> positions, int slot) {
        if (player.tickCount == lastSwapTick || !ClickBudget.roomForOffhandPlace()) return List.of();
        List<BlockPos> sent = new ArrayList<>();
        List<BlockHitResult> hits = new ArrayList<>();
        for (BlockPos pos : positions) {
            BlockHitResult hit = blockHit(player, pos, true);
            if (hit != null) {
                sent.add(pos);
                hits.add(hit);
                if (hits.size() + RECENT.size() >= MAX_PLACEMENTS) break;
            }
        }
        if (hits.isEmpty()) return List.of();
        useThroughOffhand(slot, hits);
        long now = System.currentTimeMillis();
        for (int i = 0; i < hits.size(); i++) RECENT.addLast(now);
        lastSwapTick = player.tickCount;
        return sent;
    }

    public static boolean placeCrystal(LocalPlayer player, BlockPos base, int slot, boolean trustBase) {
        BlockHitResult hit = crystalHit(player, base, trustBase);
        if (hit == null) return false;
        MultiPlayerGameModeAccessor gameMode = (MultiPlayerGameModeAccessor) MC.gameMode;
        gameMode.vanita$syncSlot();
        ClientPacketListener connection = MC.getConnection();
        int original = player.getInventory().getSelectedSlot();
        if (slot != original) connection.send(new ServerboundSetCarriedItemPacket(slot));
        gameMode.vanita$startPrediction(MC.level, sequence -> new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, sequence));
        if (slot != original) connection.send(new ServerboundSetCarriedItemPacket(original));
        return true;
    }

    public static boolean placeCrystalOffhand(LocalPlayer player, BlockPos base, int slot, boolean trustBase) {
        BlockHitResult hit = offhandCrystalHit(player, base, trustBase);
        if (hit == null) return false;
        useThroughOffhand(slot, hit);
        lastSwapTick = player.tickCount;
        OffhandRefusal.sent(System.currentTimeMillis());
        return true;
    }

    private static BlockHitResult blockHit(LocalPlayer player, BlockPos pos, boolean allowAir) {
        long now = System.currentTimeMillis();
        while (!RECENT.isEmpty() && now - RECENT.peekFirst() >= WINDOW_MS) RECENT.pollFirst();
        if (player.isUsingItem() || wasUsingItem || RECENT.size() >= MAX_PLACEMENTS || !canPlace(player, pos, allowAir)) return null;
        Direction side = placeSide(player, pos);
        if (side == null) {
            if (!allowAir) return null;
            Direction air = airPlaceDirection(player, pos);
            return new BlockHitResult(airHit(pos, air), air, pos, false);
        }
        return new BlockHitResult(Vec3.atCenterOf(pos).relative(side, 0.5), side.getOpposite(), pos.relative(side), false);
    }

    private static void useThroughOffhand(int slot, BlockHitResult hit) {
        useThroughOffhand(slot, List.of(hit));
    }

    private static void useThroughOffhand(int slot, List<BlockHitResult> hits) {
        MultiPlayerGameModeAccessor gameMode = (MultiPlayerGameModeAccessor) MC.gameMode;
        gameMode.vanita$syncSlot();
        ClientPacketListener connection = MC.getConnection();
        int original = MC.player.getInventory().getSelectedSlot();
        if (slot != original) connection.send(new ServerboundSetCarriedItemPacket(slot));
        connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
        for (BlockHitResult hit : hits) {
            gameMode.vanita$startPrediction(MC.level, sequence -> new ServerboundUseItemOnPacket(InteractionHand.OFF_HAND, hit, sequence));
        }
        connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
        if (slot != original) connection.send(new ServerboundSetCarriedItemPacket(original));
    }

    private static BlockHitResult crystalHit(LocalPlayer player, BlockPos base, boolean trustBase) {
        if (!trustBase) {
            BlockState state = MC.level.getBlockState(base);
            if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) return null;
        }
        BlockPos airPos = base.above();
        BlockState airState = MC.level.getBlockState(airPos);
        if (!airState.isAir() && !(airState.is(Blocks.FIRE) && MC.level.dimension().equals(Level.END))) return null;
        if (crystalBlocked(airPos)) return null;

        Vec3 eye = player.getEyePosition(1f);
        Vec3 center = Vec3.atCenterOf(base);
        double dx = eye.x - center.x;
        double dy = eye.y - center.y;
        double dz = eye.z - center.z;
        double absX = Math.abs(dx);
        double absY = Math.abs(dy);
        double absZ = Math.abs(dz);
        Direction face;
        if (absY >= absX && absY >= absZ) face = dy > 0 ? Direction.UP : Direction.DOWN;
        else if (absX >= absZ) face = dx > 0 ? Direction.EAST : Direction.WEST;
        else face = dz > 0 ? Direction.SOUTH : Direction.NORTH;

        Vec3 position = player.position();
        double offX = Math.max(0.2, Math.min(0.8, position.x - Math.floor(position.x)));
        double offY = Math.max(0.2, Math.min(0.8, position.y - Math.floor(position.y)));
        double offZ = Math.max(0.2, Math.min(0.8, position.z - Math.floor(position.z)));
        Vec3 hit = switch (face) {
            case UP, DOWN -> center.add(offX - 0.5, face == Direction.UP ? 0.5 : -0.5, offZ - 0.5);
            case NORTH, SOUTH -> center.add(offX - 0.5, offY - 0.5, face == Direction.SOUTH ? 0.5 : -0.5);
            case EAST, WEST -> center.add(face == Direction.EAST ? 0.5 : -0.5, offY - 0.5, offZ - 0.5);
        };

        float[] angles = RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z);
        AABB box = new AABB(base);
        if (!box.contains(eye) && box.clip(eye, eye.add(look(angles[0], angles[1]).scale(6.0))).isEmpty()) return null;
        return new BlockHitResult(hit, face, base, false);
    }

    private static Direction placeSide(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        double bestDistance = Double.MAX_VALUE;
        Direction best = null;
        for (Direction side : Direction.values()) {
            BlockPos neighbour = pos.relative(side);
            BlockState state = MC.level.getBlockState(neighbour);
            if (state.isAir() || !state.getFluidState().isEmpty() || interactable(state.getBlock())) continue;
            double distance = eye.distanceToSqr(Vec3.atCenterOf(neighbour));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = side;
            }
        }
        return best;
    }

    private static boolean interactable(Block block) {
        return block instanceof BaseEntityBlock || block instanceof DoorBlock || block instanceof TrapDoorBlock
                || block instanceof FenceGateBlock || block instanceof ButtonBlock || block instanceof LeverBlock
                || block instanceof BedBlock || block instanceof NoteBlock || block instanceof AnvilBlock;
    }

    private static Direction airPlaceDirection(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Direction best = Direction.UP;
        double bestDistance = Double.MAX_VALUE;
        for (Direction direction : Direction.values()) {
            double distance = eye.distanceToSqr(airHit(pos, direction));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = direction;
            }
        }
        return best;
    }

    private static Vec3 airHit(BlockPos pos, Direction direction) {
        return Vec3.atCenterOf(pos).add(direction.getStepX() * 0.5, direction.getStepY() * 0.5, direction.getStepZ() * 0.5);
    }

    public static Vec3 look(float yaw, float pitch) {
        float f = (float) Math.cos(-yaw * (float) (Math.PI / 180.0) - Math.PI);
        float g = (float) Math.sin(-yaw * (float) (Math.PI / 180.0) - Math.PI);
        float h = -((float) Math.cos(-pitch * (float) (Math.PI / 180.0)));
        float k = (float) Math.sin(-pitch * (float) (Math.PI / 180.0));
        return new Vec3(g * h, k, f * h);
    }
}
