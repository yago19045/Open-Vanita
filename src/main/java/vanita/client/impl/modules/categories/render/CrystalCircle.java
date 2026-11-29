package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.Pipelines;
import vanita.client.impl.util.render.chams.ChamsBloom;

import java.awt.Color;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class CrystalCircle extends Module {
    private static final int SEGMENTS = 96;
    private static final double RADIUS = 0.5;

    public final EnumSetting<Mode> mode = enm("Mode", "Circle animation", Mode.Normal);
    public final NumberSetting range = num("Range", "Maximum crystal distance", 1, 100, 16);
    public final NumberSetting normalSpeed = num("NormalSpeed", "Bounce speed", () -> mode.get() == Mode.Normal, 0.1f, 5.0f, 1.0f);
    public final NumberSetting normalMaxHeight = num("NormalMaxHeight", "Bounce height", () -> mode.get() == Mode.Normal, 0.1f, 5.0f, 1.0f);
    public final NumberSetting vanishSpeed = num("VanishSpeed", "Rise speed", () -> mode.get() == Mode.Vanish, 0.5f, 20.0f, 2.0f);
    public final NumberSetting vanishMaxHeight = num("VanishMaxHeight", "Rise height", () -> mode.get() == Mode.Vanish, 0.0f, 1.5f, 1.0f);
    public final NumberSetting vanishDelay = num("VanishDelay", "Delay before repeating in milliseconds", () -> mode.get() == Mode.Vanish, 0, 5000, 500);
    public final ColorSetting color = color("Color", "Circle color", new Color(255, 0, 0, 255), true);
    public final NumberSetting lineWidth = num("LineWidth", "Circle line width", 0.1f, 5.0f, 1.0f);
    public final NumberSetting circleScale = num("CircleScale", "Circle radius multiplier", 0.1f, 3.0f, 1.0f, 0.05f);
    public final BooleanSetting bloom = bool("Bloom", "Glow around the circle", false);
    public final NumberSetting bloomRadius = num("Radius", "How far the glow spreads", 1.0f, 20.0f, 8.0f, 0.5f).in(bloom);
    public final NumberSetting bloomFactor = num("Factor", "Glow intensity", 0.5f, 2.0f, 1.0f, 0.05f).in(bloom);
    public final NumberSetting bloomOverlap = num("Overlap", "How much glow stays over the lines", 0.0f, 3.0f, 1.0f, 0.05f).in(bloom);

    private final Map<Integer, VanishCircle> circles = new HashMap<>();

    public CrystalCircle() {
        super("CrystalCircle", "Animated circles around nearby end crystals", Category.RENDER);
    }

    @Override
    public void onDisable() {
        circles.clear();
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || MC.level == null) {
            circles.clear();
            return;
        }
        long now = System.currentTimeMillis();
        Set<Integer> present = new HashSet<>();
        List<Circle> visible = new ArrayList<>();
        for (Entity entity : MC.level.entitiesForRendering()) {
                if (!(entity instanceof EndCrystal crystal) || !crystal.isAlive()
                        || MC.player.distanceTo(crystal) > range.getDouble()) continue;
                BlockPos pos = crystal.blockPosition();
                if (mode.get() == Mode.Normal) {
                    double t = Math.sin(now / 1000.0 * normalSpeed.getDouble() * Math.PI) * 0.5 + 0.5;
                    visible.add(new Circle(pos.getX() + 0.5, pos.getY() + t * normalMaxHeight.getDouble(),
                            pos.getZ() + 0.5, color.get().getRGB()));
                } else {
                    present.add(crystal.getId());
                    circles.computeIfAbsent(crystal.getId(), id ->
                            new VanishCircle(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, now));
                }
        }
        if (mode.get() == Mode.Normal) {
            circles.clear();
        } else {
            double maxHeight = vanishMaxHeight.getDouble();
            long riseMs = (long) (maxHeight / vanishSpeed.getDouble() * 1000.0);
            long delayMs = vanishDelay.get().longValue();
            Iterator<Map.Entry<Integer, VanishCircle>> it = circles.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, VanishCircle> entry = it.next();
                VanishCircle circle = entry.getValue();
                boolean finishing = !present.contains(entry.getKey());
                if (maxHeight <= 0 || now - circle.start >= riseMs) {
                    if (finishing || maxHeight <= 0) it.remove();
                    else if (now - circle.start >= riseMs + delayMs) circle.start = now;
                    continue;
                }
                double height = (now - circle.start) / 1000.0 * vanishSpeed.getDouble();
                int argb = color.get().getRGB();
                int alpha = (int) (color.get().getAlpha() * (1.0 - height / maxHeight));
                visible.add(new Circle(circle.x, circle.y + height, circle.z,
                        (Math.max(0, alpha) << 24) | (argb & 0x00FFFFFF)));
            }
        }
        if (visible.isEmpty()) return;
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            for (Circle circle : visible) draw(lines, circle, lineWidth.getFloat(), circleScale.getDouble());
        }
        if (bloom.get()) {
            RenderTarget layer = ChamsBloom.layer();
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix(), Pipelines.LINE_AA_PIPELINE, layer, false)) {
                for (Circle circle : visible) draw(lines, circle, lineWidth.getFloat(), circleScale.getDouble());
            }
            ChamsBloom.composite(bloomRadius.getFloat(), bloomFactor.getFloat(), bloomOverlap.getFloat());
        }
    }

    private static void draw(LineRenderer lines, Circle circle, float width, double scale) {
        double x = circle.x(), y = circle.y(), z = circle.z();
        double radius = RADIUS * scale;
        for (int i = 0; i < SEGMENTS; i++) {
            double a = i * 2 * Math.PI / SEGMENTS;
            double b = (i + 1) * 2 * Math.PI / SEGMENTS;
            lines.joinedLine(x + Math.cos(a) * radius, y, z + Math.sin(a) * radius,
                    x + Math.cos(b) * radius, y, z + Math.sin(b) * radius, circle.argb(), width);
        }
    }

    public enum Mode { Normal, Vanish }

    private record Circle(double x, double y, double z, int argb) {}

    private static final class VanishCircle {
        private final double x, y, z;
        private long start;

        private VanishCircle(double x, double y, double z, long start) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.start = start;
        }
    }
}
