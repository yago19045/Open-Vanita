package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.WaypointManager;
import vanita.client.impl.management.waypoints.Waypoint;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.WorldToScreen;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's Waypoints: draws the places marked with .waypoints (or from the SeedMap) on the server being played. */
@AutoService(Module.class)
public class Waypoints extends Module {

    public static Waypoints INSTANCE;

    /** Past this horizontal distance a waypoint is drawn {@link #NEAR} blocks away, in its direction. */
    private static final double FAR = 120;
    private static final double NEAR = 100;
    private static final double HALF = 0.5;
    private static final int PADDING = 2;
    /** Distance at its top, in thousands of blocks: no limit. */
    private static final float UNLIMITED = 101.0f;

    public final NumberSetting distance = num("Distance", "Waypoints farther than this are hidden", 0.1f, UNLIMITED, UNLIMITED, 0.1f, null, "Unlimited").withSuffix("k");
    public final NumberSetting lineWidth = num("LineWidth", "Width of the box and tracer lines", 0.1f, 3.0f, 1.0f);
    public final BooleanSetting box = bool("AABB", "A box at the waypoint", true);
    public final BooleanSetting beam = bool("Beam", "A column from the bottom to the top of the world", false);
    public final NumberSetting beamAlpha = num("BeamAlpha", "Opacity of the beam", beam::get, 0, 255, 40, 1, null, null);
    public final BooleanSetting tracers = bool("Tracers", "A line from the crosshair to each waypoint", false);
    public final BooleanSetting name = bool("Name", "The waypoint's name over it", true);
    public final EnumSetting<Info> info = enm("Info", "Extra text before the name", name::get, Info.None);
    public final NumberSetting textScale = num("TextScale", "Size of the name", name::get, 0.5f, 3.0f, 1.0f);
    public final BooleanSetting textBackground = bool("TextBackground", "A dark box behind the name", name::get, true);
    public final BooleanSetting eyesAlign = bool("EyesAlign", "Names at your eye height instead of the waypoint's", name::get, false);
    public final ColorSetting color = color("Color", "Color of the box, beam, tracer and the map pins", new Color(220, 190, 255, 255), true);

    public enum Info {
        None, Coords, Distance
    }

    /** A waypoint as seen from this dimension: {@code at} is where it is, {@code draw} where it is drawn. */
    private record Shown(Waypoint waypoint, Vec3 at, Vec3 draw) {}

    public Waypoints() {
        super("Waypoints", "Renders certain places you mark using .waypoints", Category.RENDER);
        INSTANCE = this;
    }

    /** This server's visible waypoints in range, nearest first; far ones are pulled in to {@link #NEAR} blocks. */
    private List<Shown> shown(float partial) {
        String dim = WaypointManager.dimension();
        if (MC.player == null || dim == null || MC.gui.hud.isHidden()) return List.of();
        Vec3 camera = MC.gameRenderer.mainCamera().position();
        Vec3 player = MC.player.getPosition(partial);
        boolean unlimited = distance.getFloat() >= UNLIMITED - 0.05f;
        double range = distance.getDouble() * 1000;
        List<Shown> out = new ArrayList<>();
        for (Waypoint w : Manager.WAYPOINT.here()) {
            if (!w.visible()) continue;
            double[] p = w.at(dim);
            if (p == null) continue;
            Vec3 at = new Vec3(p[0], p[1], p[2]);
            if (!unlimited && at.distanceTo(camera) > range) continue;
            Vec3 draw = at;
            double dx = at.x - player.x, dz = at.z - player.z;
            double flat = Math.sqrt(dx * dx + dz * dz);
            if (flat >= FAR) draw = new Vec3(player.x + dx / flat * NEAR, at.y, player.z + dz / flat * NEAR);
            out.add(new Shown(w, at, draw));
        }
        out.sort(Comparator.comparingDouble(s -> s.at().distanceToSqr(player)));
        return out;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        List<Shown> list = shown(event.partialTicks());
        if (list.isEmpty()) return;
        Color c = color.get();
        int argb = c.getRGB();
        if (beam.get()) {
            int beamArgb = (beamAlpha.getInt() << 24) | (argb & 0x00FFFFFF);
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                for (Shown s : list) {
                    Vec3 d = s.draw();
                    fills.box(new AABB(d.x - HALF, MC.level.getMinY(), d.z - HALF, d.x + HALF, MC.level.getMaxY(), d.z + HALF), beamArgb);
                }
            }
        }
        if (!box.get() && !tracers.get()) return;
        float width = lineWidth.getFloat();
        Vec3 eye = MC.gameRenderer.mainCamera().position().add(MC.player.getViewVector(event.partialTicks()));
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            for (Shown s : list) {
                Vec3 a = s.at();
                if (box.get()) lines.box(new AABB(a.x - HALF, a.y - HALF, a.z - HALF, a.x + HALF, a.y + HALF, a.z + HALF), argb, width);
                if (tracers.get()) lines.line(eye.x, eye.y, eye.z, s.draw().x, s.draw().y, s.draw().z, argb, width);
            }
        }
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (!name.get()) return;
        float partial = event.delta();
        List<Shown> list = shown(partial);
        // Far first, so nearer names end up on top.
        for (int i = list.size() - 1; i >= 0; i--) {
            Shown s = list.get(i);
            Vec3 anchor = s.draw();
            if (eyesAlign.get()) anchor = new Vec3(anchor.x, MC.player.getEyePosition(partial).y, anchor.z);
            Optional<Vector3f> screen = WorldToScreen.projectToGui(anchor);
            if (screen.isEmpty()) continue;
            drawName(event.context(), label(s), screen.get());
        }
    }

    private String label(Shown s) {
        String extra = switch (info.get()) {
            case None -> "";
            case Coords -> String.format(Locale.US, "X: %.1f, Y: %.1f, Z: %.1f ", s.at().x, s.at().y, s.at().z);
            case Distance -> String.format(Locale.US, "%.1fm ", s.at().distanceTo(MC.player.position()));
        };
        return extra + s.waypoint().name();
    }

    /** Centred on {@code at}, a fixed size on screen. */
    private void drawName(GuiGraphicsExtractor ctx, String text, Vector3f at) {
        int textWidth = Manager.FONT.width(text);
        int textHeight = Manager.FONT.height();
        float size = textScale.getFloat();
        ctx.pose().pushMatrix();
        ctx.pose().translate(at.x, at.y);
        ctx.pose().scale(size, size);
        float left = -textWidth / 2f;
        float top = -textHeight;
        if (textBackground.get()) {
            ctx.fill((int) Math.floor(left - PADDING), (int) Math.floor(top - PADDING),
                    (int) Math.ceil(-left + PADDING), PADDING, 0x90000000);
        }
        Manager.FONT.draw(ctx, text, left, top, 0xFFFFFFFF, true);
        ctx.pose().popMatrix();
    }
}
