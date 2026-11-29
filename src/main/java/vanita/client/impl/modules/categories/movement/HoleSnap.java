package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.models.Timer;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.player.TickShift;
import vanita.client.impl.util.world.HoleFinder;
import vanita.client.impl.util.world.Holes;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's HoleSnap: walks you into the nearest open hole below you within Range, at your speed times Speed. Shift spends
 * Warp's charge (standing still stores it) to get there in fewer ticks.
 */
@AutoService(Module.class)
public class HoleSnap extends Module {
    private static HoleSnap instance;

    public final BooleanSetting autoDisable = bool("AutoDisable", "Turns off once you are in a hole", true);
    public final BooleanSetting directional = bool("Directional", "Only holes you are walking toward", false);
    public final BooleanSetting shift = bool("Shift", "Spends Warp's charge to get there faster", false);
    public final BooleanSetting pauseStep = bool("PauseStep", "Step waits right after you enter or leave a hole", false);
    public final NumberSetting height = num("Height", "How far below the hole may be", 1, 6, 2, 1).withSuffix("m");
    public final NumberSetting timeout = num("Timeout", "Wait after leaving a hole", 0, 2, 0.5, 0.1).withSuffix("s");
    public final NumberSetting range = num("Range", "How far away the hole may be", 0.1, 3, 1, 0.1).withSuffix("m");
    public final NumberSetting speed = num("Speed", "Times your walking speed", 0.5, 3, 1, 0.1);
    public final NumberSetting pitch = num("Pitch", "Only while looking at least this far down", 0, 90, 0, 1, "None", null);

    public final GroupSetting pause = group("Pause");
    public final BooleanSetting pauseJump = bool("Jump", "While you hold jump or rise from one", false).in(pause);
    public final BooleanSetting pauseMovement = bool("Movement", "While you hold a movement key", false).in(pause);
    public final BooleanSetting pauseSneak = bool("Sneak", "While you sneak", true).in(pause);
    public final BooleanSetting pauseUsing = bool("Using", "While you eat or use an item", false).in(pause);
    public final BooleanSetting pauseLiquid = bool("Liquid", "While you are in water or lava", false).in(pause);

    private final Timer left = new Timer();
    private final Timer holeChanged = new Timer();
    private boolean wasInHole;
    private int groundTicks;
    private int shiftCharge;

    public HoleSnap() {
        super("HoleSnap", "Pulls you into nearby holes", Category.MOVEMENT);
        instance = this;
        // Shift's charge builds while you stand, on or off.
        Events.on(TickEvent.class, e -> chargeShift());
        Events.on(PacketEvent.Send.class, this::spendShift);
        listen(MoveEvent.class, this::onMove);
    }

    /** Step: PauseStep holds the step height normal for a moment after you enter or leave a hole. */
    public static boolean pausesStep() {
        return instance != null && instance.isEnabled() && instance.pauseStep.get() && !instance.holeChanged.passedMs(400);
    }

    @Override
    public void onEnable() {
        wasInHole = MC.player != null && MC.level != null && Holes.inHole(MC.level, MC.player);
    }

    @Override
    public void onDisable() {
        TickShift.release(this);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        boolean inHole = Holes.inHole(MC.level, player);
        if (player.onGround() && inHole != wasInHole) {
            holeChanged.reset();
            wasInHole = inHole;
        }
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || paused(player)) {
            TickShift.release(this);
            return;
        }
        if (Holes.holeAt(MC.level, player.blockPosition())) {
            TickShift.release(this);
            if (autoDisable.get()) disable();
            else left.reset();
            return;
        }
        if (!left.passedMs((long) (timeout.getDouble() * 1000))) return;
        Vec3 target = target(player);
        if (target == null) {
            TickShift.release(this);
            return;
        }
        Vec3 pos = player.position();
        double dx = target.x - pos.x;
        double dz = target.z - pos.z;
        double dist = Math.hypot(dx, dz);
        if (dist > 1.0E-4) {
            double step = Math.min(MoveUtil.baseSpeed(player, true) * speed.getDouble(), dist);
            event.setHorizontal(dx / dist * step, dz / dist * step);
        }
        consumeShift(player);
    }

    private boolean paused(LocalPlayer player) {
        return (pauseSneak.get() && player.isCrouching())
                || (pauseJump.get() && (player.input.keyPresses.jump() || (!player.onGround() && player.getDeltaMovement().y > 0)))
                || (pauseMovement.get() && MoveUtil.moving(player))
                || (pauseUsing.get() && player.isUsingItem())
                || (pauseLiquid.get() && (player.isInWater() || player.isInLava()))
                || (pitch.getInt() != 0 && player.getXRot() < pitch.getFloat())
                || MoveUtil.sinceSetback() < 250
                || player.isSpectator()
                || player.isFallFlying();
    }

    /** The middle of the nearest open hole in reach, at your height while it is within Height above the hole. */
    private Vec3 target(LocalPlayer player) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        HoleFinder.Surface surface = (x, y, z) -> Holes.kind(MC.level.getBlockState(cursor.set(x, y, z)));
        Vec3 pos = player.position();
        Vec3 motion = player.getDeltaMovement();
        int reach = Mth.ceil(range.getDouble()) + 1;
        int feet = Mth.floor(pos.y);
        Vec3 best = null;
        double bestDist = 9999.0;
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                for (int y = feet - height.getInt(); y <= feet; y++) {
                    HoleFinder.Hole hole = HoleFinder.find(surface, Mth.floor(pos.x) + x, y, Mth.floor(pos.z) + z, true);
                    if (hole == null || hole.y() >= pos.y || HoleFinder.roofed(surface, hole)) continue;
                    double cx = hole.x() + hole.sizeX() / 2.0;
                    double cz = hole.z() + hole.sizeZ() / 2.0;
                    Vec3 target = new Vec3(cx, Mth.clamp(pos.y, hole.y(), hole.y() + height.getDouble() - 0.5), cz);
                    double dist = target.distanceTo(pos);
                    if (directional.get() && dist > 0.05 && (target.x - pos.x) * motion.x + (target.z - pos.z) * motion.z <= 0) continue;
                    if (dist > range.getDouble() || dist >= bestDist) continue;
                    AABB box = new AABB(hole.x(), hole.y(), hole.z(), hole.x() + hole.sizeX(), player.getBoundingBox().maxY, hole.z() + hole.sizeZ());
                    if (!MC.level.noCollision(player, box)) continue;
                    if (blocked(player, pos, target) || blocked(player, pos.add(0, 1.8, 0), target.add(0, 1.8, 0))) continue;
                    best = target;
                    bestDist = dist;
                }
            }
        }
        return best;
    }

    private static boolean blocked(LocalPlayer player, Vec3 from, Vec3 to) {
        return MC.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS;
    }

    private void consumeShift(LocalPlayer player) {
        Warp warp = Manager.MODULE.get(Warp.class);
        if (warp != null && shift.get() && shiftCharge > 0 && MoveUtil.moving(player) && player.onGround() && groundTicks > 1) {
            TickShift.request(this, warp.boost.getInt());
        } else {
            TickShift.release(this);
        }
    }

    private void chargeShift() {
        LocalPlayer player = MC.player;
        Warp warp = Manager.MODULE.get(Warp.class);
        if (player == null || warp == null || moved(player)) return;
        shiftCharge = Math.min(warp.charge.getInt(), shiftCharge + 1);
    }

    private void spendShift(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (player == null || !(event.packet() instanceof ServerboundMovePlayerPacket) || !moved(player)) return;
        Warp warp = Manager.MODULE.get(Warp.class);
        if ((isEnabled() && shift.get()) || (warp != null && warp.isEnabled())) shiftCharge = Math.max(0, shiftCharge - 1);
    }

    private static boolean moved(LocalPlayer player) {
        return player.getX() != player.xo || player.getY() != player.yo || player.getZ() != player.zo;
    }
}
