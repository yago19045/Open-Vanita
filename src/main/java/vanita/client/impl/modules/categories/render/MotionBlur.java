package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.Monitor;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.shader.MotionBlurPass;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Natural motion blur on the world, ported from Natural Motion Blur by ItsPasi (LGPL-3.0): each pixel is blurred along
 * the path it took on screen since the last frame, so turning the camera smears the view and moving smears what is
 * close more than what is far. The hand and the HUD stay sharp.
 */
@AutoService(Module.class)
public class MotionBlur extends Module {
    public static MotionBlur INSTANCE;

    public enum Algorithm { Backwards, Centered }

    public final NumberSetting strength = num("Strength", "How far the blur reaches along the motion", 0.1f, 3.0f, 1.0f, 0.05f);
    public final EnumSetting<Algorithm> algorithm = enm("Algorithm", "Centered blurs both ways around each pixel; Backwards only behind it", Algorithm.Centered);
    public final BooleanSetting depth = bool("Depth", "Moving blurs near things more than far ones; off only blurs turning", true);
    public final BooleanSetting refreshScaling = bool("RefreshScaling", "Above your monitor's refresh rate, keeps the blur as strong as at it", true);
    public final NumberSetting samples = num("Samples", "Most samples per pixel; more is smoother and slower", 20, 200, 100, 5);
    public final BooleanSetting thirdPerson = bool("ThirdPerson", "Also blurs in third person", true);

    /** Above this many samples the loop costs more than it shows. */
    private static final int MAX_SAMPLES = 400;

    private long lastFrame;
    /** Frames per second, smoothed so one slow frame does not pump the blur. */
    private float fps;

    public MotionBlur() {
        super("MotionBlur", "Natural motion blur on the world", Category.RENDER);
        INSTANCE = this;
    }

    public static boolean active() {
        MotionBlur module = INSTANCE;
        return module != null && module.isEnabled();
    }

    @Override
    public void onEnable() {
        MotionBlurPass.reset();
        lastFrame = 0L;
        fps = 0f;
    }

    @Override
    public void onDisable() {
        MotionBlurPass.reset();
    }

    /** From the end of the level render, with the camera rotation the level was drawn with. */
    public static void onLevelRendered(Camera camera, Matrix4f view) {
        MotionBlur module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        module.render(camera, view);
    }

    private void render(Camera camera, Matrix4f view) {
        long now = System.nanoTime();
        float seconds = (now - lastFrame) / 1.0E9f;
        lastFrame = now;
        if (seconds > 0f && seconds < 1f) fps = fps <= 0f ? 1f / seconds : fps + (1f / seconds - fps) * 0.1f;

        if (camera.isDetached() && !thirdPerson.get()) {
            MotionBlurPass.reset();
            return;
        }

        // At more frames than the monitor shows, each frame moves less: the blur and its samples grow to match.
        float scale = 1f;
        if (refreshScaling.get() && fps > 0f) {
            Monitor monitor = MC.getWindow().findBestMonitor();
            int refresh = monitor == null ? 0 : Math.round(monitor.currentMode().getRefreshRate());
            scale = Math.max(1f, fps / (refresh > 0 ? refresh : 60));
        }
        int sampleCount = Math.min(MAX_SAMPLES, Math.round(samples.getFloat() * scale));
        MotionBlurPass.render(view, camera.position(), strength.getFloat() * scale, sampleCount,
                algorithm.get() == Algorithm.Centered, depth.get());
    }
}
