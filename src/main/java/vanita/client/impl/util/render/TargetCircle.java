package vanita.client.impl.util.render;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.setting.ParentSetting;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import java.awt.Color;
import java.util.function.BooleanSupplier;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * A ring around a combat module's target, gliding between its feet and its head, with an optional blur trailing it.
 * The module hands over its own register, so the settings sit with its other render settings and save with them.
 */
public final class TargetCircle {

    /** A module's register: adds a setting to that module and returns it. */
    public interface Registrar {
        <S extends Setting<?>> S register(S setting);
    }

    private static final int SEGMENTS = 72;
    private static final long FADE_MS = 250L;

    private final BooleanSupplier on;
    public final ColorSetting color;
    public final NumberSetting radius;
    public final NumberSetting width;
    public final NumberSetting speed;
    public final BooleanSetting blur;
    public final NumberSetting blurLength;
    public final NumberSetting blurAlpha;

    /** The last target, kept to fade the ring out. */
    private Entity shown;
    private float fade;
    private long fadeTime = System.currentTimeMillis();

    /** {@code on} decides when the ring shows; the settings only show while it does. */
    public TargetCircle(Registrar module, ParentSetting parent, BooleanSupplier on) {
        this.on = on;
        color = module.register(new ColorSetting("CircleColor", "The circle's colour", on, new Color(167, 123, 234, 255), true)).in(parent);
        radius = module.register(new NumberSetting("CircleRadius", "The circle's radius, in blocks", on, 0.2, 1.5, 0.6, 0.05)).in(parent);
        width = module.register(new NumberSetting("CircleWidth", "The circle's line width", on, 0.5, 5, 1.5, 0.1)).in(parent);
        speed = module.register(new NumberSetting("CircleSpeed", "Seconds the circle takes to go up and back down", on, 0.5, 5, 2, 0.1)).in(parent);
        blur = module.register(new BooleanSetting("Blur", "A fading trail behind the circle while it moves", on, true)).in(parent);
        BooleanSupplier blurred = () -> on.getAsBoolean() && blur.get();
        blurLength = module.register(new NumberSetting("BlurLength", "How long the trail gets at full speed", blurred, 0.1, 1.5, 0.6, 0.05)).in(parent);
        blurAlpha = module.register(new NumberSetting("BlurAlpha", "How strong the trail starts", blurred, 0.05, 1, 0.45, 0.05)).in(parent);
    }

    /** Clears the ring at once, for a module turning off. */
    public void reset() {
        shown = null;
        fade = 0f;
    }

    /** Draws around {@code target}, or fades out around the last one when it is null. */
    public void render(Render3DEvent event, Entity target) {
        long now = System.currentTimeMillis();
        float step = (now - fadeTime) / (float) FADE_MS;
        fadeTime = now;
        if (target != null) shown = target;
        fade = target != null ? Math.min(1f, fade + step) : Math.max(0f, fade - step);
        if (!on.getAsBoolean() || fade <= 0f || shown == null) return;

        Vec3 lerped = shown.getPosition(event.getDelta());
        AABB box = shown.getBoundingBox().move(lerped.subtract(shown.position()));
        draw(event, box, now);
    }

    /**
     * The ring eases between the feet and the head by a cosine, so it slows to a stop at each end. The blur is a strip
     * trailing the ring against its motion, as long as the ring is fast: it fades out at the ends, where the ring stops.
     */
    private void draw(Render3DEvent event, AABB box, long now) {
        double period = speed.getDouble() * 1000.0;
        double phase = (now % (long) period) / period * Math.PI * 2.0;
        double height = box.getYsize();
        double y = box.minY + height * (0.5 - 0.5 * Math.cos(phase));
        // The ring's speed as a share of its fastest, signed: up is positive.
        double velocity = Math.sin(phase);
        double cx = (box.minX + box.maxX) / 2.0;
        double cz = (box.minZ + box.maxZ) / 2.0;
        double r = radius.getDouble();
        Color base = color.get();

        if (blur.get()) {
            double trail = -velocity * blurLength.getDouble() * height * 0.5;
            int alpha = (int) Math.round(base.getAlpha() * blurAlpha.getDouble() * Math.min(1.0, Math.abs(velocity) * 2.0) * fade);
            int head = (alpha << 24) | (base.getRGB() & 0x00FFFFFF);
            int tail = head & 0x00FFFFFF;
            if (Math.abs(trail) > 1.0E-3 && alpha > 0) {
                Vec3 camera = MC.gameRenderer.mainCamera().position();
                float top = (float) (y - camera.y), end = (float) (y + trail - camera.y);
                try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                    for (int i = 0; i < SEGMENTS; i++) {
                        double a1 = i * Math.PI * 2.0 / SEGMENTS, a2 = (i + 1) * Math.PI * 2.0 / SEGMENTS;
                        float x1 = (float) (cx + Math.cos(a1) * r - camera.x), z1 = (float) (cz + Math.sin(a1) * r - camera.z);
                        float x2 = (float) (cx + Math.cos(a2) * r - camera.x), z2 = (float) (cz + Math.sin(a2) * r - camera.z);
                        // Both windings, so the strip shows from inside and outside.
                        fills.quad(x1, top, z1, head, x2, top, z2, head, x2, end, z2, tail, x1, end, z1, tail);
                        fills.quad(x1, end, z1, tail, x2, end, z2, tail, x2, top, z2, head, x1, top, z1, head);
                    }
                }
            }
        }

        int ring = (Math.round(base.getAlpha() * fade) << 24) | (base.getRGB() & 0x00FFFFFF);
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            for (int i = 0; i < SEGMENTS; i++) {
                double a1 = i * Math.PI * 2.0 / SEGMENTS, a2 = (i + 1) * Math.PI * 2.0 / SEGMENTS;
                lines.line(cx + Math.cos(a1) * r, y, cz + Math.sin(a1) * r,
                        cx + Math.cos(a2) * r, y, cz + Math.sin(a2) * r, ring, width.getFloat());
            }
        }
    }
}
