package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.world.SurroundMath;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Surrounds your feet with obsidian (Mio's FeetPlace). Sequential also places the moment a block of the ring breaks,
 * and Attack hits a crystal in the way.
 */
@AutoService(Module.class)
public class Surround extends PlaceModule {
    public enum Sequential {None, Strict, Strong}

    public enum BlockIgnore {None, Mining, Enemy, Both}

    public final EnumSetting<Sequential> sequential = enm("Sequential", "Places again the moment a block of the surround breaks: Strict at most once a tick, Strong every time", Sequential.None)
            .alias("true", Sequential.Strong).alias("false", Sequential.None);
    public final BooleanSetting center = bool("Center", "On enable, moves you to the middle of your block when you stand over several", true);
    public final BooleanSetting flatten = bool("Flatten", "Also places the blocks under your feet, not the one you are breaking", true);
    public final BooleanSetting cover = bool("Cover", "Also places a block over your head", false);
    public final BooleanSetting smartFace = bool("SmartFace", "With 4 or more crystals on your surround, also places the layer at your face", false);
    public final EnumSetting<BlockIgnore> blockIgnore = enm("BlockIgnore", "Leaves spots alone: Mining the block your Speedmine breaks, Enemy the ones next to an enemy close to you", BlockIgnore.None);
    public final BooleanSetting onlyObby = bool("OnlyObby", "Only obsidian; otherwise any block as blast resistant", false);
    public final BooleanSetting prePlace = bool("PrePlace", "A crystal on your surround that blows up frees its spot at once: places there before its removal arrives", true);
    public final BooleanSetting height = bool("Height", "When you fall below or land off the height you stood on", false).in(autoDisable);

    /** The height you first stood on since turning on, for Height; NaN until you touch the ground. */
    private double standingY = Double.NaN;
    /** Mio's allowance over the walking speed for one centring step. */
    private static final double CENTRE_MARGIN = 0.02;
    /** Moving faster than this (blocks a second), the order follows where you are going, not where you look. */
    private static final double MOVING_FAST = 10.0;
    /** Enemies this close count for BlockIgnore Enemy. */
    private static final double ENEMY_RANGE = 4.0;
    /** Shorter than this you are crawling or swimming: no Flatten or Cover, except on 2b2t. */
    private static final double LOW_PROFILE = 1.5;
    /** SmartFace: more crystals than this on the surround's bases. */
    private static final int SMART_FACE_CRYSTALS = 3;
    /** Blocks at least this blast resistant are not where an enemy can stand phased for BlockIgnore Enemy. */
    private static final float RESISTANT = 600f;

    /** Whether Center is done for this enable. */
    private boolean centred;
    /** Crystals seen on the surround's bases since turning on, for SmartFace. */
    private int crystals;
    /** Sequential Strict: a block change already placed this tick. */
    private boolean sequentialPlaced;

    public Surround() {
        super("Surround", "Surrounds your feet with obsidian", Category.COMBAT, true);
        ownSettingsFirst();
        // With the other AutoDisable reasons, as Mio lists it.
        getSettings().remove(height);
        getSettings().add(getSettings().indexOf(rubberBand) + 1, height);
        listen(PacketEvent.Receive.class, this::onSpawn);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        standingY = Double.NaN;
        centred = !center.get();
        sequentialPlaced = false;
        crystals = 0;
        LocalPlayer player = MC.player;
        if (player != null && MC.level != null) {
            Set<BlockPos> bases = new HashSet<>(SurroundMath.ring(SurroundMath.feet(player.getBoundingBox()), false));
            for (Entity entity : MC.level.entitiesForRendering()) {
                if (entity instanceof EndCrystal && bases.contains(entity.blockPosition().below())) crystals++;
            }
        }
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        super.onUpdate(event);
        sequentialPlaced = false;
        LocalPlayer player = MC.player;
        if (!centred && player != null && !player.isPassenger()) centred = centre(player);
    }

    /** SmartFace: a crystal spawning on a base of the surround. Network thread: counted on the client thread. */
    private void onSpawn(PacketEvent.Receive event) {
        if (!(event.packet() instanceof ClientboundAddEntityPacket spawn) || spawn.getType() != EntityTypes.END_CRYSTAL || !smartFace.get()) return;
        BlockPos base = BlockPos.containing(spawn.getX(), spawn.getY(), spawn.getZ()).below();
        MC.execute(() -> {
            LocalPlayer player = MC.player;
            if (player != null && SurroundMath.ring(SurroundMath.feet(player.getBoundingBox()), false).contains(base)) crystals++;
        });
    }

    /**
     * Over several blocks: a step onto the middle of the one you mostly stand in, so the ring is four blocks. Like Mio,
     * a step is at most your walking speed, so Grim sees a move it allows; it keeps going each tick until you are
     * there. True once centred.
     */
    private boolean centre(LocalPlayer player) {
        if (!player.onGround() || !SurroundMath.straddles(player.getBoundingBox())) return false;
        Vec3 middle = new Vec3(Math.floor(player.getX()) + 0.5, player.getY(), Math.floor(player.getZ()) + 0.5);
        Vec3 step = SurroundMath.centreStep(player.position(), middle, MoveUtil.baseSpeed(player, false) + CENTRE_MARGIN);
        if (!player.level().noCollision(player, player.getBoundingBox().move(step.subtract(player.position())))) return false;
        player.setPos(step);
        player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
        return step.equals(middle);
    }

    @Override
    protected String autoDisableReason(LocalPlayer player) {
        if (!height.get()) return null;
        if (Double.isNaN(standingY)) {
            if (player.onGround()) standingY = player.getY();
            return null;
        }
        return SurroundMath.heightChanged(standingY, player.getY(), player.onGround()) ? "your height changed" : null;
    }

    @Override
    protected boolean sequential() {
        return sequential.get() != Sequential.None;
    }

    @Override
    protected boolean sequentialReady() {
        return sequential.get() == Sequential.Strong || !sequentialPlaced;
    }

    @Override
    protected void sequentialDone(boolean placed) {
        sequentialPlaced |= placed;
    }

    @Override
    protected boolean placeOnExplosion() {
        return prePlace.get();
    }

    @Override
    protected boolean onlyObsidian() {
        return onlyObby.get();
    }

    /**
     * The blocks around you, and around anyone standing in them (Mio extends the surround around them), with the face
     * layer (SmartFace), the floor (Flatten) and the block over your head (Cover). Ordered as Mio: the smallest turn
     * first.
     */
    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        Set<BlockPos> feet = new LinkedHashSet<>(SurroundMath.feet(player.getBoundingBox()));
        // Someone in a ring block: that block joins the feet and the ring goes around it too. Twice is enough.
        for (int pass = 0; pass < 2; pass++) {
            boolean grew = false;
            for (BlockPos pos : SurroundMath.ring(feet, false)) {
                AABB box = new AABB(pos);
                boolean taken = !player.level().getEntitiesOfClass(LivingEntity.class, box,
                        entity -> entity != player && entity.isAlive() && !entity.isSpectator()).isEmpty();
                if (taken && player.level().getBlockState(pos).canBeReplaced()) grew |= feet.add(pos);
            }
            if (!grew) break;
        }
        boolean lowProfile = player.getBbHeight() < LOW_PROFILE && !AntiCheat.twoBTwoT();
        List<BlockPos> ring = SurroundMath.ring(feet, false);
        List<BlockPos> spots = new ArrayList<>(ring);
        if (smartFace.get() && crystals > SMART_FACE_CRYSTALS) spots.addAll(SurroundMath.raised(ring));
        if (flatten.get() && !lowProfile) {
            for (BlockPos pos : feet) {
                BlockPos floor = pos.below();
                if (!breaking(floor)) spots.add(floor);
            }
        }
        if (cover.get() && !lowProfile) spots.addAll(SurroundMath.cover(feet, player.getBbHeight()));

        BlockIgnore ignore = blockIgnore.get();
        if (ignore == BlockIgnore.Mining || ignore == BlockIgnore.Both) spots.removeIf(Surround::mining);
        if (ignore == BlockIgnore.Enemy || ignore == BlockIgnore.Both) spots.removeAll(enemySpots(player));
        spots.sort(order(player));
        return spots;
    }

    /** The block your Speedmine re-breaks, for BlockIgnore Mining. */
    private static boolean mining(BlockPos pos) {
        Speedmine.MineView primary = Speedmine.primary();
        return primary != null && primary.pos().equals(pos);
    }

    /** A block you are breaking (either of Speedmine's, or the vanilla break): Flatten leaves it. */
    private static boolean breaking(BlockPos pos) {
        Speedmine.MineView secondary = Speedmine.secondary();
        if (mining(pos) || (secondary != null && secondary.pos().equals(pos))) return true;
        return MC.gameMode != null && MC.gameMode.isDestroying() && MC.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(pos);
    }

    /** BlockIgnore Enemy: the four sides of every block an enemy within 4 blocks stands in, unless that block is resistant. */
    private static Set<BlockPos> enemySpots(LocalPlayer player) {
        Set<BlockPos> out = new HashSet<>();
        for (Player other : player.level().players()) {
            if (other == player || !other.isAlive() || other.distanceTo(player) > ENEMY_RANGE) continue;
            if (Manager.FRIEND.contains(other.getGameProfile().name())) continue;
            AABB box = other.getBoundingBox().deflate(1.0E-3);
            BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
            BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
            for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
                BlockState state = player.level().getBlockState(pos);
                if (!state.isAir() && state.getBlock().getExplosionResistance() >= RESISTANT) continue;
                for (Direction side : Direction.Plane.HORIZONTAL) out.add(pos.relative(side).immutable());
            }
        }
        return out;
    }

    /**
     * Mio's order: the smallest turn from where you look first (where you move, when moving fast). Standing in a block
     * that is not a full cube, the blocks at your height go nearest first.
     */
    private static Comparator<BlockPos> order(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 motion = player.getDeltaMovement();
        double speed = Math.hypot(motion.x, motion.z) * 20.0;
        float yaw = speed > MOVING_FAST ? SurroundMath.yawTo(Vec3.ZERO, new Vec3(motion.x, 0, motion.z)) : player.getYRot();
        BlockPos origin = BlockPos.containing(player.getX(), Math.round(player.getY()), player.getZ());
        boolean oddCollision = oddCollision(player);
        return Comparator.comparingDouble(pos -> {
            if (oddCollision && pos.getY() == origin.getY()) return origin.distToLowCornerSqr(pos.getX(), pos.getY(), pos.getZ());
            return SurroundMath.yawCost(yaw, eye, pos);
        });
    }

    /** You stand in a block whose shape is not a full cube (a slab, a chest...). */
    private static boolean oddCollision(LocalPlayer player) {
        for (BlockPos pos : SurroundMath.feet(player.getBoundingBox())) {
            VoxelShape shape = player.level().getBlockState(pos).getCollisionShape(player.level(), pos);
            if (shape.isEmpty()) continue;
            AABB bounds = shape.bounds();
            if (bounds.getXsize() != 1 || bounds.getYsize() != 1 || bounds.getZsize() != 1) return true;
        }
        return false;
    }
}
