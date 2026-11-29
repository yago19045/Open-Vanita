package vanita.client.impl.modules.categories.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.Drawer;
import vanita.client.impl.util.render.Pipelines;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Glowing orbs bursting from an entity, for the modules that decide when. Each orb is two camera-facing quads the
 * hit_orb shader rounds: a soft glow and a solid core, added onto the image like light. Positions move per tick and
 * are drawn between ticks.
 */
public abstract class OrbParticles extends Module {

    public enum Mode { Burst, Sparks, Float, Ring, Spiral, Fountain, Halo, Mix }

    public enum ColorMode { Static, Gradient, Rainbow }

    /** A subclass's starting values. */
    protected record Defaults(Mode mode, Color color, Color color2, int amount, int lifetime) {}

    public final EnumSetting<Mode> mode;
    public final EnumSetting<ColorMode> colorMode;
    public final ColorSetting color;
    public final ColorSetting color2;
    public final NumberSetting rainbowSpeed;
    public final BooleanSetting glow;
    public final NumberSetting glowSize;
    public final NumberSetting glowStrength;
    public final NumberSetting whiteCore;
    public final BooleanSetting twinkle;

    public final NumberSetting size;
    public final NumberSetting amount;
    public final NumberSetting speed;
    public final NumberSetting lifetime;
    public final NumberSetting gravity;
    public final BooleanSetting collision;
    public final BooleanSetting throughWalls;

    /** Older orbs give way past this many. */
    private static final int MAX_ORBS = 2000;
    /** Ticks of trail behind a spark. */
    private static final int TRAIL = 6;
    private static final double BASE_RADIUS = 0.06;
    private static final double GRAVITY = 0.035;
    private static final double BOUNCE = 0.45;
    private static final double ORB_BOX = 0.04;
    /** Share of the life the pop-in takes, and the share left when the fade-out starts. */
    private static final float POP = 0.12f;
    private static final float FADE = 0.45f;
    private static final Mode[] MIXED = {Mode.Burst, Mode.Sparks, Mode.Float, Mode.Ring, Mode.Spiral, Mode.Fountain, Mode.Halo};

    private final List<Orb> orbs = new ArrayList<>();
    protected final RandomSource random = RandomSource.create();

    protected OrbParticles(String name, String description, Defaults defaults) {
        super(name, description, Category.RENDER);
        mode = enm("Mode", "Burst bursts and bounces, Sparks leave trails, Float drifts up, Ring spreads flat, Spiral climbs around the target, Fountain shoots up and rains down, Halo circles above the head, Mix picks one each time.", defaults.mode());
        colorMode = enm("Color Mode", "Static: one colour. Gradient: each orb between Color and Color 2. Rainbow: hues that shift over time.", ColorMode.Gradient);
        color = color("Color", "The orbs' colour.", defaults.color());
        color2 = color("Color 2", "Gradient's other end.", () -> colorMode.get() == ColorMode.Gradient, defaults.color2(), false);
        rainbowSpeed = num("Rainbow Speed", "How fast Rainbow's hues shift.", () -> colorMode.get() == ColorMode.Rainbow, 0.1f, 3.0f, 1.0f);
        glow = bool("Glow", "A soft halo around each orb.", true);
        glowSize = num("Glow Size", "The halo's size, as times the orb's.", glow::get, 1.5f, 6.0f, 3.5f);
        glowStrength = num("Glow Strength", "The halo's brightness.", glow::get, 0.1f, 2.0f, 0.7f);
        whiteCore = num("White Core", "How white the orbs' centres burn.", 0.0f, 1.0f, 0.5f);
        twinkle = bool("Twinkle", "The orbs flicker softly.", true);

        size = num("Size", "The orbs' size.", 0.2f, 3.0f, 1.0f);
        amount = num("Amount", "Orbs each time.", 1, 80, defaults.amount());
        speed = num("Speed", "How fast the orbs leave.", 0.1f, 3.0f, 1.0f);
        lifetime = num("Lifetime", "Ticks an orb lives, give or take a quarter.", 5, 80, defaults.lifetime());
        gravity = num("Gravity", "How hard Burst, Sparks and Fountain fall.", 0.0f, 2.0f, 1.0f);
        collision = bool("Collision", "Orbs bounce off blocks.", true);
        throughWalls = bool("Through Walls", "Orbs show through blocks.", false);
    }

    @Override
    public void onDisable() {
        orbs.clear();
    }

    @Override
    public void onTick() {
        ClientLevel level = MC.level;
        if (level == null || MC.player == null) {
            orbs.clear();
            return;
        }
        orbs.removeIf(orb -> orb.tick(level));
    }

    // ---- Spawning ----

    /** Bursts orbs from {@code target} by the current settings. Client thread only. */
    protected void spawn(Entity target) {
        Mode kind = mode.get() == Mode.Mix ? MIXED[random.nextInt(MIXED.length)] : mode.get();
        AABB box = target.getBoundingBox();
        Vec3 centre = box.getCenter();
        double width = box.getXsize() / 2.0;
        double height = box.getYsize();
        double pace = speed.getDouble();
        int count = amount.getInt();
        float hueBase = random.nextFloat();
        for (int i = 0; i < count; i++) {
            Orb orb = new Orb(kind);
            orb.life = Math.max(2, Math.round(lifetime.getInt() * (0.75f + random.nextFloat() * 0.5f)));
            orb.scale = 0.7f + random.nextFloat() * 0.6f;
            orb.phase = random.nextFloat() * (float) (Math.PI * 2.0);
            orb.blend = random.nextFloat();
            orb.hue = hueBase + (float) i / count * 0.35f;
            double angle = (double) i / count * Math.PI * 2.0 + random.nextDouble() * 0.4;
            switch (kind) {
                case Burst -> {
                    orb.place(centre.x + spread(width * 0.6), box.minY + height * (0.3 + random.nextDouble() * 0.5), centre.z + spread(width * 0.6));
                    double out = (0.12 + random.nextDouble() * 0.18) * pace;
                    double rise = random.nextDouble() * Math.PI * 0.5;
                    orb.vx = Math.cos(angle) * Math.cos(rise) * out;
                    orb.vz = Math.sin(angle) * Math.cos(rise) * out;
                    orb.vy = (0.08 + Math.sin(rise) * 0.2) * pace;
                }
                case Sparks -> {
                    orb.place(centre.x, box.minY + height * 0.6, centre.z);
                    double out = (0.3 + random.nextDouble() * 0.25) * pace;
                    double rise = (random.nextDouble() - 0.3) * Math.PI * 0.6;
                    orb.vx = Math.cos(angle) * Math.cos(rise) * out;
                    orb.vz = Math.sin(angle) * Math.cos(rise) * out;
                    orb.vy = Math.sin(rise) * out + 0.05 * pace;
                    orb.scale *= 0.7f;
                    orb.trail = new double[TRAIL * 3];
                }
                case Float -> {
                    orb.place(centre.x + spread(width * 1.2), box.minY + random.nextDouble() * height, centre.z + spread(width * 1.2));
                    orb.vx = spread(0.04) * pace;
                    orb.vz = spread(0.04) * pace;
                    orb.vy = (0.02 + random.nextDouble() * 0.03) * pace;
                    orb.life = Math.round(orb.life * 1.6f);
                }
                case Ring -> {
                    orb.place(centre.x, box.minY + height * 0.5, centre.z);
                    double out = 0.28 * pace * (0.9 + random.nextDouble() * 0.2);
                    orb.vx = Math.cos(angle) * out;
                    orb.vz = Math.sin(angle) * out;
                    orb.vy = spread(0.01);
                }
                case Spiral -> {
                    orb.cx = centre.x;
                    orb.cz = centre.z;
                    orb.baseY = box.minY + random.nextDouble() * 0.2;
                    orb.angle = angle;
                    orb.radius = width + 0.25;
                    orb.spin = (0.25 + random.nextDouble() * 0.08) * pace;
                    orb.rise = height * 1.1 / orb.life;
                    orb.place(orb.cx + Math.cos(angle) * orb.radius, orb.baseY, orb.cz + Math.sin(angle) * orb.radius);
                }
                case Fountain -> {
                    orb.place(centre.x + spread(width * 0.3), box.maxY, centre.z + spread(width * 0.3));
                    double out = (0.04 + random.nextDouble() * 0.1) * pace;
                    orb.vx = Math.cos(angle) * out;
                    orb.vz = Math.sin(angle) * out;
                    orb.vy = (0.32 + random.nextDouble() * 0.2) * pace;
                    orb.life = Math.round(orb.life * 1.3f);
                }
                case Halo -> {
                    orb.cx = centre.x;
                    orb.cz = centre.z;
                    orb.baseY = box.maxY + 0.25 + spread(0.05);
                    orb.angle = angle;
                    orb.radius = width + 0.15;
                    orb.spin = (0.12 + random.nextDouble() * 0.03) * pace;
                    orb.rise = 0.6 / orb.life;
                    orb.place(orb.cx + Math.cos(angle) * orb.radius, orb.baseY, orb.cz + Math.sin(angle) * orb.radius);
                }
                default -> { }
            }
            orbs.add(orb);
        }
        if (orbs.size() > MAX_ORBS) orbs.subList(0, orbs.size() - MAX_ORBS).clear();
    }

    private double spread(double half) {
        return (random.nextDouble() * 2.0 - 1.0) * half;
    }

    // ---- Drawing ----

    @Override
    public void onRender3D(Render3DEvent event) {
        if (orbs.isEmpty()) return;
        PoseStack.Pose pose = event.poseStack().last();
        float delta = event.getDelta();
        Camera camera = MC.gameRenderer.mainCamera();
        Brush brush = new Brush(pose, camera.position(), camera.leftVector(), camera.upVector());
        float time = (System.currentTimeMillis() % 1_000_000L) / 1000f;
        for (Orb orb : orbs) draw(brush, orb, delta, time);
        boolean walls = throughWalls.get();
        MeshData mesh = brush.buffer.build();
        if (mesh != null) Drawer.draw(walls ? Pipelines.HIT_ORB : Pipelines.HIT_ORB_DEPTH, mesh, MC.gameRenderer.mainRenderTarget(), !walls);
    }

    private void draw(Brush brush, Orb orb, float delta, float time) {
        float t = Mth.clamp((orb.age + delta) / orb.life, 0f, 1f);
        float fade = t < 1f - FADE ? 1f : 1f - easeInCubic((t - (1f - FADE)) / FADE);
        float grow = easeOutBack(Math.min(1f, t / POP)) * fade;
        if (grow <= 0f || fade <= 0f) return;
        float light = fade;
        if (twinkle.get()) light *= 0.82f + 0.18f * Mth.sin(time * 9f + orb.phase);
        double radius = BASE_RADIUS * size.getDouble() * orb.scale * grow;
        int rgb = rgb(orb, time);
        double x = Mth.lerp(delta, orb.ox, orb.x), y = Mth.lerp(delta, orb.oy, orb.y), z = Mth.lerp(delta, orb.oz, orb.z);
        orbAt(brush, x, y, z, radius, rgb, light);
        if (orb.trail == null) return;
        // Each trail point sits where the orb was that many ticks ago, eased between ticks like the head.
        double px = orb.ox, py = orb.oy, pz = orb.oz;
        for (int i = 0; i < Math.min(orb.trailed, TRAIL); i++) {
            double tx = orb.trail[i * 3], ty = orb.trail[i * 3 + 1], tz = orb.trail[i * 3 + 2];
            float left = 1f - (i + 1f) / (TRAIL + 1f);
            orbAt(brush, Mth.lerp(delta, tx, px), Mth.lerp(delta, ty, py), Mth.lerp(delta, tz, pz),
                    radius * (0.35 + 0.6 * left), rgb, light * left * left);
            px = tx;
            py = ty;
            pz = tz;
        }
    }

    /** The glow, then the core: both add, so the order does not matter. */
    private void orbAt(Brush brush, double x, double y, double z, double radius, int rgb, float light) {
        if (glow.get()) brush.quad(x, y, z, radius * glowSize.getDouble(), rgb, light * glowStrength.getFloat(), 0f);
        brush.quad(x, y, z, radius, rgb, light, 0.5f + 0.5f * whiteCore.getFloat());
    }

    private int rgb(Orb orb, float time) {
        return switch (colorMode.get()) {
            case Static -> color.get().getRGB();
            case Gradient -> mix(color.get(), color2.get(), orb.blend);
            case Rainbow -> Color.HSBtoRGB(orb.hue + time * 0.25f * rainbowSpeed.getFloat(), 0.75f, 1f);
        };
    }

    private static int mix(Color from, Color to, float share) {
        int r = Math.round(Mth.lerp(share, from.getRed(), to.getRed()));
        int g = Math.round(Mth.lerp(share, from.getGreen(), to.getGreen()));
        int b = Math.round(Mth.lerp(share, from.getBlue(), to.getBlue()));
        return (r << 16) | (g << 8) | b;
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158f, c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    private static float easeInCubic(float t) {
        return t * t * t;
    }

    /** One frame's quads, camera-relative and facing the camera. */
    private static final class Brush {
        final BufferBuilder buffer;
        final PoseStack.Pose pose;
        final Vec3 eye;
        final Vector3fc left;
        final Vector3fc up;

        Brush(PoseStack.Pose pose, Vec3 eye, Vector3fc left, Vector3fc up) {
            RenderPipeline pipeline = Pipelines.HIT_ORB;
            this.buffer = new BufferBuilder(Drawer.allocator(), pipeline.getPrimitiveTopology(), pipeline.getVertexFormatBinding(0));
            this.pose = pose;
            this.eye = eye;
            this.left = left;
            this.up = up;
        }

        /** {@code light} premultiplies the colour; {@code shape} is the alpha hit_orb reads (below 0.5 a glow). */
        void quad(double x, double y, double z, double radius, int rgb, float light, float shape) {
            if (light <= 0.002f || radius <= 0.0) return;
            float cx = (float) (x - eye.x), cy = (float) (y - eye.y), cz = (float) (z - eye.z);
            float r = (float) radius;
            float lx = left.x() * r, ly = left.y() * r, lz = left.z() * r;
            float ux = up.x() * r, uy = up.y() * r, uz = up.z() * r;
            int red = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * light));
            int green = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * light));
            int blue = Math.min(255, Math.round((rgb & 0xFF) * light));
            int argb = (Math.round(shape * 255f) << 24) | (red << 16) | (green << 8) | blue;
            buffer.addVertex(pose, cx + lx + ux, cy + ly + uy, cz + lz + uz).setUv(-1f, 1f).setColor(argb);
            buffer.addVertex(pose, cx + lx - ux, cy + ly - uy, cz + lz - uz).setUv(-1f, -1f).setColor(argb);
            buffer.addVertex(pose, cx - lx - ux, cy - ly - uy, cz - lz - uz).setUv(1f, -1f).setColor(argb);
            buffer.addVertex(pose, cx - lx + ux, cy - ly + uy, cz - lz + uz).setUv(1f, 1f).setColor(argb);
        }
    }

    // ---- Motion ----

    private final class Orb {
        final Mode kind;
        double x, y, z, ox, oy, oz, vx, vy, vz;
        int age, life;
        float scale, phase, blend, hue;
        /** Spiral and Halo: the axis, the start height, the angle, the radius and how fast it turns and climbs. */
        double cx, cz, baseY, angle, radius, spin, rise;
        /** Sparks: past positions, newest first, as x, y, z. */
        double[] trail;
        int trailed;

        Orb(Mode kind) {
            this.kind = kind;
        }

        void place(double px, double py, double pz) {
            x = ox = px;
            y = oy = py;
            z = oz = pz;
        }

        /** One tick of motion; true once the orb is spent. */
        boolean tick(ClientLevel level) {
            if (trail != null) {
                System.arraycopy(trail, 0, trail, 3, trail.length - 3);
                trail[0] = ox;
                trail[1] = oy;
                trail[2] = oz;
                trailed++;
            }
            ox = x;
            oy = y;
            oz = z;
            age++;
            switch (kind) {
                case Burst -> {
                    vy -= GRAVITY * gravity.getDouble();
                    move(level, 0.94);
                }
                case Sparks -> {
                    vy -= GRAVITY * 0.5 * gravity.getDouble();
                    move(level, 0.88);
                }
                case Float -> {
                    vx += Math.sin(age * 0.15 + phase) * 0.003;
                    vz += Math.cos(age * 0.13 + phase) * 0.003;
                    vy += 0.001;
                    move(level, 0.95);
                }
                case Ring -> move(level, 0.85);
                case Spiral -> {
                    double a = angle + age * spin;
                    double r = radius * (1.0 + age * 0.012);
                    x = cx + Math.cos(a) * r;
                    z = cz + Math.sin(a) * r;
                    y = baseY + age * rise;
                }
                case Fountain -> {
                    vy -= GRAVITY * 0.8 * gravity.getDouble();
                    move(level, 0.97);
                }
                case Halo -> {
                    double a = angle + age * spin;
                    double r = radius * (1.0 + age * 0.02);
                    x = cx + Math.cos(a) * r;
                    z = cz + Math.sin(a) * r;
                    y = baseY + age * rise + Math.sin(a * 2.0 + phase) * 0.04;
                }
                default -> { }
            }
            return age >= life;
        }

        /** Moves by the velocity, bouncing off blocks with Collision, then slows by {@code drag}. */
        private void move(ClientLevel level, double drag) {
            Vec3 wanted = new Vec3(vx, vy, vz);
            Vec3 moved = wanted;
            if (collision.get()) {
                AABB box = new AABB(x - ORB_BOX, y - ORB_BOX, z - ORB_BOX, x + ORB_BOX, y + ORB_BOX, z + ORB_BOX);
                moved = Entity.collideBoundingBox((Entity) null, wanted, box, level, List.of());
                if (moved.x != wanted.x) vx = -vx * BOUNCE;
                if (moved.z != wanted.z) vz = -vz * BOUNCE;
                if (moved.y != wanted.y) {
                    vy = -vy * BOUNCE;
                    vx *= 0.7;
                    vz *= 0.7;
                }
            }
            x += moved.x;
            y += moved.y;
            z += moved.z;
            vx *= drag;
            vy *= drag;
            vz *= drag;
        }
    }
}
