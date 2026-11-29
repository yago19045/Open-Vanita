package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.world.Holes;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's FastFall (reverse step): stepping off a ledge with ground within Height below pulls you down. Plain falls at
 * Speed, Instant teleports you down (up to 2 blocks at a time), Strict runs the game twice as fast while you fall.
 * OnlyHole only acts over a hole; SafeDisable turns it off once it got you into one.
 */
@AutoService(Module.class)
public class FastFall extends Module {
    public enum Mode { Plain, Strict, Instant }

    public final EnumSetting<Mode> mode = enm("Mode", "How you get pulled down", Mode.Plain);
    public final NumberSetting height = num("Height", "How far down it reaches", 1, 15, 2, 0.5, null, null).withSuffix("m");
    public final NumberSetting speed = num("Speed", "Plain: falling speed", () -> mode.get() == Mode.Plain, 0, 5, 1, 0.05, null, null);
    public final BooleanSetting stopInLiquids = bool("StopInLiquids", "Not in water or lava", true);
    public final BooleanSetting onlyHole = bool("OnlyHole", "Only over a hole", false);
    public final BooleanSetting safeDisable = bool("SafeDisable", "Turns off once you are in a hole", false);

    private boolean wasOnGround;
    private int groundTicks;
    /** Strict: landed since the last fall. */
    private boolean landed;
    /** Strict: the timer is allowed now; flips every 500 ms in the air. */
    private boolean timerWindow;
    private long windowSince;
    private boolean overHole;
    private boolean pulled;
    private boolean acted;
    private double floorDistance;
    private double ceilingDistance;
    private boolean timerSet;

    public FastFall() {
        super("FastFall", "Allows you to get in holes with ease", Category.MOVEMENT);
        listen(MoveEvent.class, this::onMove);
        listen(MotionEvent.class, e -> {
            if (!e.pre()) afterMove();
        });
    }

    @Override
    public void onToggle() {
        landed = false;
        acted = false;
        setTimer(1f);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        boolean lastOnGround = wasOnGround;
        wasOnGround = player.onGround();
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        pulled = false;
        if ((!overHole && onlyHole.get()) || !MoveUtil.moving(player)) return;
        if (!lastOnGround || player.getDeltaMovement().y > 0 || !canFall(player) || mode.get() == Mode.Strict) return;

        AABB reach = player.getBoundingBox().expandTowards(0, -height.getDouble(), 0);
        reach = new AABB(reach.minX, reach.minY, reach.minZ, reach.maxX, player.getY(), reach.maxZ);
        if (MC.level.noCollision(player, reach)) return;
        double floor = MC.level.getMinY();
        for (VoxelShape shape : MC.level.getBlockCollisions(player, reach)) floor = Math.max(floor, shape.max(Direction.Axis.Y));
        if (floor >= player.getY()) return;

        Vec3 motion = player.getDeltaMovement();
        BlockPos landing = BlockPos.containing(player.getX(), floor, player.getZ()).offset((int) motion.x, -1, (int) motion.z);
        boolean fallOnly = MC.level.getBlockState(landing).isAir() || MoveUtil.sinceSetback() < 25 || mode.get() == Mode.Plain;
        if (player.getY() - floor > 2 || fallOnly) {
            floor = player.getY() - 2;
            pulled = true;
            double down = mode.get() == Mode.Plain ? speed.getDouble() : 1;
            if (down != 0) player.setDeltaMovement(motion.x, -down, motion.z);
        }
        if (!fallOnly) player.setPos(player.getX(), floor, player.getZ());
        acted = true;
    }

    /** Strict: the faster game while falling, after the move. */
    private void afterMove() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        if (safeDisable.get() && acted && Holes.inHole(MC.level, player)) {
            disable();
            return;
        }
        boolean strictFall = mode.get() == Mode.Strict && canFall(player) && ceilingDistance != 0 && floorDistance <= height.getDouble();
        if (!strictFall || (!overHole && onlyHole.get())) {
            releaseStrict();
            return;
        }
        if (player.onGround()) {
            landed = true;
            setTimer(1f);
            if (groundTicks > 3) {
                windowSince = System.currentTimeMillis();
                timerWindow = true;
            }
            return;
        }
        if (System.currentTimeMillis() - windowSince >= 500) {
            timerWindow = !timerWindow;
            windowSince = System.currentTimeMillis();
        }
        if (player.getDeltaMovement().y >= 0 || !landed || !timerWindow) {
            releaseStrict();
        } else {
            setTimer(2f);
            acted = true;
        }
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        floorDistance = distance(player, -1);
        ceilingDistance = distance(player, 1);
        overHole = floorDistance < Double.MAX_VALUE && Holes.holeAt(MC.level, player.blockPosition().below((int) floorDistance));
        if (!overHole && onlyHole.get()) return;
        boolean strictEdge = mode.get() == Mode.Strict && canFall(player) && groundBelowAhead(player) && player.onGround();
        if (strictEdge || (pulled && blockAhead(player))) {
            Vec3 movement = event.movement();
            event.setHorizontal(movement.x * 0.3, movement.z * 0.3);
        }
    }

    private boolean canFall(LocalPlayer player) {
        Speed speedModule = Speed.INSTANCE;
        if (speedModule != null && speedModule.isEnabled() && (speedModule.mode.get() == Speed.Mode.Strafe || speedModule.mode.get() == Speed.Mode.StrafeStrict)) return false;
        if (player.isShiftKeyDown() || player.isFallFlying() || player.isInWall()) return false;
        if ((player.isInWater() || player.isInLava()) && stopInLiquids.get()) return false;
        if (MoveUtil.sinceSetback() < 500) return false;
        return !(MC.level.getBlockState(player.blockPosition()).getBlock() instanceof BedBlock);
    }

    /** Distance to the first block straight down ({@code -1}) or up ({@code 1}); MAX_VALUE when there is none. */
    private static double distance(LocalPlayer player, int direction) {
        Vec3 from = direction < 0 ? player.position() : new Vec3(player.getX(), player.getBoundingBox().maxY, player.getZ());
        double to = direction < 0 ? MC.level.getMinY() : MC.level.getMaxY();
        HitResult hit = MC.level.clip(new ClipContext(from, new Vec3(from.x, to, from.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : Math.abs(from.y - hit.getLocation().y);
    }

    /** Strict: a ledge just ahead with nothing under the box's centre and corners. */
    private static boolean groundBelowAhead(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        double y = box.getCenter().y;
        double[][] points = {{box.getCenter().x, box.getCenter().z}, {box.minX, box.minZ}, {box.maxX, box.minZ}, {box.minX, box.maxZ}, {box.maxX, box.maxZ}};
        for (double[] p : points) {
            HitResult hit = MC.level.clip(new ClipContext(new Vec3(p[0], y, p[1]), new Vec3(p[0], y - 1, p[1]), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK) return false;
        }
        if (!blockAhead(player)) return false;
        return MC.level.getBlockState(BlockPos.containing(player.getX(), player.getY() - 1, player.getZ())).isAir();
    }

    /** A solid block one step ahead along your main axis of motion, a block below your feet. */
    private static boolean blockAhead(LocalPlayer player) {
        Vec3 motion = player.getDeltaMovement();
        double dx = Math.abs(motion.z) > Math.abs(motion.x) ? 0 : Math.signum(motion.x);
        double dz = Math.abs(dx) > Math.abs(motion.z) ? 0 : Math.signum(motion.z);
        BlockPos pos = BlockPos.containing(player.getX() + dx, player.getY() - 1, player.getZ() + dz);
        BlockState state = MC.level.getBlockState(pos);
        return !state.getCollisionShape(MC.level, pos).isEmpty();
    }

    private void releaseStrict() {
        if (mode.get() == Mode.Strict) landed = false;
        setTimer(1f);
    }

    /** Only touches GameTimer while FastFall owns it. */
    private void setTimer(float value) {
        if (value == 1f && !timerSet) return;
        GameTimer.set(value);
        timerSet = value != 1f;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
