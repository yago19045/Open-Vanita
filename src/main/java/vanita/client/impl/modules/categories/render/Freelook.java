package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.CameraType;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.camera.CameraMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Third-person camera that orbits the player on its own: the mouse turns only the camera, the
 * player keeps facing and walking where it was. Hooks: MixinCamera (view rotation), MixinMouseHandler (turn).
 */
@AutoService(Module.class)
public class Freelook extends Module {
    public static Freelook INSTANCE;

    private CameraType previous;
    private float yaw;
    private float pitch;

    public Freelook() {
        super("Freelook", "Orbit the camera around you without turning", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        if (MC.player == null) return;
        yaw = MC.player.getYRot();
        pitch = MC.player.getXRot();
        previous = MC.options.getCameraType();
        MC.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    @Override
    public void onDisable() {
        if (previous != null) MC.options.setCameraType(previous);
        previous = null;
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) disable();
    }

    /** Freecam wins when both are on. */
    public static boolean active() {
        Freelook module = INSTANCE;
        return module != null && module.isEnabled() && module.previous != null && !Freecam.active();
    }

    public static void turn(double dx, double dy) {
        Freelook module = INSTANCE;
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
}
