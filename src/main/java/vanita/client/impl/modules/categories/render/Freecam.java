package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.camera.CameraMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Detached flying camera; the player stays where it is and gets no movement input. Hooks:
 * MixinCamera (position/rotation), MixinMouseHandler (turn), MixinKeyboardInput (player input),
 * MixinMinecraft (crosshair pick, clicks), MixinGameRenderer (no first-person hand).
 */
@AutoService(Module.class)
public class Freecam extends Module {
    public static Freecam INSTANCE;

    /** A frame longer than this (a hitch, a paused game) moves the camera as if it lasted this long. */
    private static final double MAX_FRAME_SECONDS = 0.1;

    public final NumberSetting speed = num("Speed", "Flying speed", 1, 50, 10, 0.5).withSuffix("b/s");
    public final BooleanSetting interact = bool("Interact", "Clicks act on what the camera aims at; off blocks every click", false);

    private boolean placed;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private long lastFrameNanos;

    public Freecam() {
        super("Freecam", "Fly the camera freely while you stay still", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        if (MC.player == null) return;
        Camera camera = MC.gameRenderer.mainCamera();
        Vec3 position = camera.position();
        x = position.x;
        y = position.y;
        z = position.z;
        yaw = camera.yRot();
        pitch = camera.xRot();
        lastFrameNanos = 0L;
        placed = true;
    }

    @Override
    public void onDisable() {
        placed = false;
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) disable();
    }

    public static boolean active() {
        Freecam module = INSTANCE;
        return module != null && module.isEnabled() && module.placed;
    }

    public static void turn(double dx, double dy) {
        Freecam module = INSTANCE;
        float[] turned = CameraMath.turn(module.yaw, module.pitch, dx, dy);
        module.yaw = turned[0];
        module.pitch = turned[1];
    }

    public static float yaw() {
        return INSTANCE.yaw;
    }

    public static float pitch() {
        return INSTANCE.pitch;
    }

    /** With Interact off, every click is dropped while the camera is out. */
    public static boolean blocksClicks() {
        return active() && !INSTANCE.interact.get();
    }

    /** Once per frame, from the camera update: moves by the keys held since the last frame. */
    public static Vec3 advance() {
        Freecam module = INSTANCE;
        long now = System.nanoTime();
        double seconds = module.lastFrameNanos == 0L ? 0.0 : Math.min((now - module.lastFrameNanos) / 1e9, MAX_FRAME_SECONDS);
        module.lastFrameNanos = now;
        if (MC.gui.screen() == null && seconds > 0.0) {
            float forward = axis(MC.options.keyUp.isDown(), MC.options.keyDown.isDown());
            float strafe = axis(MC.options.keyLeft.isDown(), MC.options.keyRight.isDown());
            float up = axis(MC.options.keyJump.isDown(), MC.options.keyShift.isDown());
            double[] offset = CameraMath.flyOffset(forward, strafe, up, module.yaw, module.speed.getDouble(), seconds);
            module.x += offset[0];
            module.y += offset[1];
            module.z += offset[2];
        }
        return new Vec3(module.x, module.y, module.z);
    }

    private static float axis(boolean positive, boolean negative) {
        return (positive ? 1f : 0f) - (negative ? 1f : 0f);
    }

    /**
     * The crosshair target from the camera, with the player's own reach, the way LocalPlayer.pick
     * does it from the eyes. With Interact off nothing is targeted.
     */
    public static HitResult pick(Player player) {
        Freecam module = INSTANCE;
        Vec3 from = new Vec3(module.x, module.y, module.z);
        Vec3 look = Vec3.directionFromRotation(module.pitch, module.yaw);
        if (!module.interact.get()) return miss(from.add(look), from);

        double blockRange = player.blockInteractionRange();
        double entityRange = player.entityInteractionRange();
        double range = Math.max(blockRange, entityRange);
        Vec3 to = from.add(look.scale(range));
        BlockHitResult block = player.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double blockDistanceSq = block.getType() != HitResult.Type.MISS ? block.getLocation().distanceToSqr(from) : range * range;
        AABB box = new AABB(from, to).inflate(1.0);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, from, to, box, EntitySelector.CAN_BE_PICKED, blockDistanceSq);
        if (entity != null && entity.getLocation().distanceToSqr(from) < blockDistanceSq) {
            return withinReach(entity, from, entityRange);
        }
        return withinReach(block, from, blockRange);
    }

    private static HitResult withinReach(HitResult hit, Vec3 from, double range) {
        return hit.getLocation().closerThan(from, range) ? hit : miss(hit.getLocation(), from);
    }

    private static BlockHitResult miss(Vec3 location, Vec3 from) {
        Vec3 delta = location.subtract(from);
        return BlockHitResult.miss(location, Direction.getApproximateNearest(delta.x, delta.y, delta.z), BlockPos.containing(location));
    }
}
