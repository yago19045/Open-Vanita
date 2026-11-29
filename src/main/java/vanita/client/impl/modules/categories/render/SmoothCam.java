package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The camera eases after the player instead of sitting rigidly in its eyes, so walking, jumping, strafing and
 * landing look smooth. Visual only: the player, its aim and everything sent to the server are untouched. In third
 * person the point the camera orbits is eased, so the view trails a little behind. Hook: MixinCamera.
 */
@AutoService(Module.class)
public class SmoothCam extends Module {
    public static SmoothCam INSTANCE;

    /** Further than this in one frame (a pearl, a respawn, a teleport) and the camera jumps instead of gliding. */
    private static final double SNAP_DISTANCE = 6.0;

    public final NumberSetting speed = num("Speed", "How fast the camera catches up in first person (1 = no smoothing)", 0.05, 1.0, 0.8, 0.01);
    public final NumberSetting thirdPersonSpeed = num("ThirdPersonSpeed", "How fast the camera catches up in third person (1 = no smoothing)", 0.05, 1.0, 0.4, 0.01);

    private Vec3 camera;
    private Entity following;
    private long lastNanos;

    public SmoothCam() {
        super("SmoothCam", "Smooths the camera's movement", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        camera = null;
    }

    @Override
    public void onDisable() {
        camera = null;
        following = null;
    }

    /**
     * Where the camera goes this frame, given where vanilla would put it ({@code x, y, z}) for {@code entity}.
     * Returns null when the module is off, so vanilla's position stands.
     */
    public static Vec3 smooth(Entity entity, double x, double y, double z) {
        SmoothCam module = INSTANCE;
        if (module == null || !module.isEnabled()) return null;
        long now = System.nanoTime();
        Vec3 target = new Vec3(x, y, z);
        if (module.camera == null || module.following != entity || module.camera.distanceToSqr(target) > SNAP_DISTANCE * SNAP_DISTANCE) {
            module.camera = target;
            module.following = entity;
            module.lastNanos = now;
            return target;
        }
        double dt = Math.min(0.25, (now - module.lastNanos) / 1.0e9);
        module.lastNanos = now;
        double s = (MC.options.getCameraType().isFirstPerson() ? module.speed : module.thirdPersonSpeed).getDouble();
        Vec3 c = module.camera;
        module.camera = new Vec3(follow(c.x, x, s, dt), follow(c.y, y, s, dt), follow(c.z, z, s, dt));
        return module.camera;
    }

    /**
     * Moves {@code current} towards {@code target}: {@code speed} is the share of the gap closed in one game tick
     * (1/20 s), applied continuously over {@code dt} seconds so the result does not depend on the frame rate.
     */
    static double follow(double current, double target, double speed, double dt) {
        if (speed >= 1.0) return target;
        if (speed <= 0.0 || dt <= 0.0) return current;
        double kept = Math.pow(1.0 - speed, dt * 20.0);
        return target + (current - target) * kept;
    }
}
