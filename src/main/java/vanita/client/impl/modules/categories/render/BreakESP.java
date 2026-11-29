package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.Easing;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.WorldToScreen;
import vanita.client.impl.util.world.MiningMath;

import java.awt.Color;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Shows the blocks other players break, from the server's breaking packets. Each break gets a box that grows from the
 * middle over the time the block should take, with the breaker's name and how far it is, "Broke" once the block is
 * gone or "Failed" once it is long overdue. ExtraMine also shows the block a player started before switching to
 * another one, which a double mine can still break.
 */
@AutoService(Module.class)
public class BreakESP extends Module {
    public enum Shape { Sides, Lines, Both }

    private static final Color RED = new Color(255, 6, 6);
    private static final Color GREEN = new Color(0, 255, 12);
    private static final int DOUBLE = new Color(255, 179, 96).getRGB();
    private static final int FAILED = 0xFFAA0000;
    /** How long past its expected time a break may go before it counts as failed. */
    private static final double GRACE_MS = 400;
    /** The shortest a break is expected to take. */
    private static final double MIN_MS = 50;
    /** How far from the breaker's eyes a block can be, squared: farther packets are someone else's doing. */
    private static final double REACH_SQ = 49;
    /** How tall a line of text is, in blocks, and how much of the block's width the widest line may take. */
    private static final float LABEL_HEIGHT = 0.16f;
    private static final float LABEL_WIDTH = 0.9f;
    private static final float LABEL_GAP = 0.02f;
    private static final DecimalFormat PERCENT = new DecimalFormat("0.0");

    public final NumberSetting range = num("Range", "How far breaking blocks are shown", 5, 50, 10, 0.5).withSuffix("b");
    public final BooleanSetting progress = bool("Progress", "Shows how far each break is", true);
    public final BooleanSetting name = bool("Name", "Shows who breaks each block", true);
    public final EnumSetting<Shape> shape = enm("Shape", "How the boxes are drawn", Shape.Both);
    public final ColorSetting side = color("Side", "The box's sides", new Color(255, 75, 75, 55), true);
    public final ColorSetting line = color("Line", "The box's outline", new Color(255, 90, 90, 220), true).shade(Shade.LIGHTER);
    public final EnumSetting<Easing> easing = enm("Easing", "How the box grows", Easing.CubicInOut);
    public final BooleanSetting extraMine = bool("ExtraMine", "Also shows the block a player left for another, which a double mine still breaks", true);
    public final ColorSetting extraBox = color("ExtraBox", "The left block's outline", extraMine::get, new Color(255, 179, 96, 220), true).shade(Shade.SHIFT_BACK);
    public final ColorSetting extraFill = color("ExtraFill", "The left block's sides", extraMine::get, new Color(255, 179, 96, 55), true).shade(Shade.SHIFT_BACK);

    /** A breaking packet, kept for the client thread with the time it came. */
    private record Update(int id, BlockPos pos, int stage, long at) {}

    /** A player's break: where, how long it should take, and since when. */
    private static final class Mine {
        final int id;
        final long start;
        BlockPos pos;
        double ms;
        boolean failed;
        boolean broke;

        Mine(int id, BlockPos pos, double ms, long start) {
            this.id = id;
            this.pos = pos;
            this.ms = ms;
            this.start = start;
        }

        double elapsed() {
            return (System.nanoTime() - start) / 1e6;
        }

        double ratio() {
            return Math.min(elapsed() / ms, 1.0);
        }
    }

    private record Shown(AABB box, Vec3 center, String name, String status, int statusColor, boolean extra) {}

    /** The current break of each player, by entity id. */
    private final Map<Integer, Mine> mines = new HashMap<>();
    /** The block each player started first, by entity id, while it may still break. */
    private final Map<Integer, Mine> doubles = new HashMap<>();
    /** Packets come on the network thread; the client thread handles them. */
    private final Queue<Update> updates = new ConcurrentLinkedQueue<>();

    public BreakESP() {
        super("BreakESP", "Highlights blocks other players are breaking", Category.RENDER);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(DisconnectEvent.class, event -> clear());
    }

    @Override
    public void onEnable() {
        clear();
    }

    @Override
    public void onDisable() {
        clear();
    }

    private void clear() {
        mines.clear();
        doubles.clear();
        updates.clear();
    }

    private void onReceive(PacketEvent.Receive event) {
        queue(event.packet());
    }

    private void queue(Packet<?> packet) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> inner : bundle.subPackets()) queue(inner);
        } else if (packet instanceof ClientboundBlockDestructionPacket destruction && destruction.getPos() != null) {
            updates.add(new Update(destruction.getId(), destruction.getPos().immutable(), destruction.getProgress(), System.nanoTime()));
        }
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) {
            clear();
            return;
        }
        for (Update update; (update = updates.poll()) != null; ) handle(update);
        doubles.values().removeIf(mine -> breaker(mine) == null || MC.level.isEmptyBlock(mine.pos) || mine.elapsed() > mine.ms + GRACE_MS);
        for (Mine mine : mines.values()) {
            mine.ms = expectedMs(mine.pos, false);
            if (unbreakable(mine.pos)) {
                mine.broke = false;
                mine.failed = true;
            } else if (MC.level.isEmptyBlock(mine.pos)) {
                mine.broke = true;
                mine.failed = false;
            } else if (!mine.broke && mine.elapsed() > mine.ms + GRACE_MS) {
                mine.failed = true;
            }
        }
    }

    /**
     * A breaking stage past the first only moves the player's left block; the first stage or a stop starts a new
     * break, unless it is the one already going, and the first block of a player is also their left block.
     */
    private void handle(Update update) {
        Entity entity = MC.level.getEntity(update.id());
        if (!(entity instanceof Player player) || player.getEyePosition().distanceToSqr(Vec3.atCenterOf(update.pos())) > REACH_SQ) return;
        boolean stop = update.stage() < 0 || update.stage() > 9;
        Mine left = doubles.get(update.id());
        if (!stop) {
            if (update.stage() != 0) {
                if (left != null) {
                    left.pos = update.pos();
                } else if (!unbreakable(update.pos())) {
                    doubles.put(update.id(), new Mine(update.id(), update.pos(), expectedMs(update.pos(), true), update.at()));
                }
                return;
            }
            if (left != null && left.pos.equals(update.pos())) return;
        }
        Mine current = mines.get(update.id());
        if (current != null && !current.failed && current.pos.equals(update.pos())) return;
        mines.put(update.id(), new Mine(update.id(), update.pos(), expectedMs(update.pos(), false), update.at()));
        if (left == null && !unbreakable(update.pos())) {
            doubles.put(update.id(), new Mine(update.id(), update.pos(), expectedMs(update.pos(), true), update.at()));
        }
    }

    private static Player breaker(Mine mine) {
        return MC.level.getEntity(mine.id) instanceof Player player ? player : null;
    }

    /** The current break at {@code pos} of a player close enough to make it, if it has not failed. */
    private Mine current(BlockPos pos) {
        for (Mine mine : mines.values()) {
            Player player = breaker(mine);
            if (player == null || mine.failed || !mine.pos.equals(pos)) continue;
            if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= REACH_SQ) return mine;
        }
        return null;
    }

    /** Bedrock and the like, which never break. */
    private static boolean unbreakable(BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        if (state.isAir()) return false;
        float hardness = state.getBlock().defaultDestroyTime();
        return hardness == -1f || hardness == 100f;
    }

    /**
     * How long the block takes with the best tool you carry, on the ground and without effects; a current break
     * aims for the Speedmine's threshold, a left block for the full break.
     */
    private static double expectedMs(BlockPos pos, boolean full) {
        BlockState state = MC.level.getBlockState(pos);
        ItemStack tool = bestTool(state);
        float hardness = state.getDestroySpeed(MC.level, pos);
        if (hardness < 0f) return Double.MAX_VALUE;
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        float perTick = MiningMath.progressPerTick(tool.getDestroySpeed(state), MiningMath.efficiency(tool), 0, 0, 1f, true, 1f, hardness, correct);
        double threshold = full ? 1.0 : Speedmine.primaryThreshold();
        return Math.max(perTick > 0f ? 50.0 / perTick * threshold : Double.MAX_VALUE, MIN_MS);
    }

    /** The item you carry that is fastest on the block, by its speed plus its Efficiency level; else the held one. */
    private static ItemStack bestTool(BlockState state) {
        ItemStack best = MC.player.getMainHandItem();
        float bestScore = Float.MIN_VALUE;
        for (ItemStack stack : MC.player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty()) continue;
            float speed = stack.getDestroySpeed(state);
            float score = speed + MiningMath.efficiency(stack);
            if (speed > 1f && score > bestScore) {
                bestScore = score;
                best = stack;
            }
        }
        return best;
    }

    private List<Shown> shown() {
        if (MC.player == null || MC.level == null) return List.of();
        Vec3 eye = MC.player.getEyePosition();
        double rangeSq = range.getDouble() * range.getDouble();
        List<Shown> out = new ArrayList<>();
        for (Mine mine : mines.values()) {
            Player player = breaker(mine);
            if (player == null || eye.distanceToSqr(Vec3.atCenterOf(mine.pos)) > rangeSq) continue;
            String status;
            int color;
            if (mine.failed) {
                status = "Failed";
                color = FAILED;
            } else if (mine.broke) {
                status = "Broke";
                color = (MC.level.isEmptyBlock(mine.pos) ? GREEN : RED).getRGB();
            } else {
                status = PERCENT.format(mine.ratio() * 100.0);
                color = lerp(RED, GREEN, mine.ratio());
            }
            out.add(new Shown(box(mine), Vec3.atCenterOf(mine.pos), player.getGameProfile().name(), status, color, false));
        }
        if (!extraMine.get()) return out;
        for (Mine mine : doubles.values()) {
            Player player = breaker(mine);
            if (player == null || eye.distanceToSqr(Vec3.atCenterOf(mine.pos)) > rangeSq || current(mine.pos) != null) continue;
            out.add(new Shown(box(mine), Vec3.atCenterOf(mine.pos), player.getGameProfile().name(), "Double", DOUBLE, true));
        }
        return out;
    }

    /** The block's box grown from its middle as far as the break has come. */
    private AABB box(Mine mine) {
        double inset = 0.5 * easing.get().apply(1.0 - mine.ratio());
        return new AABB(mine.pos).deflate(inset);
    }

    private static int lerp(Color from, Color to, double t) {
        double k = Math.clamp(t, 0.0, 1.0);
        int r = (int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * k);
        int g = (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * k);
        int b = (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * k);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        List<Shown> blocks = shown();
        if (blocks.isEmpty()) return;
        if (shape.get() != Shape.Lines) {
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                for (Shown block : blocks) fills.box(block.box(), (block.extra() ? extraFill : side).get().getRGB());
            }
        }
        if (shape.get() != Shape.Sides) {
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                for (Shown block : blocks) lines.box(block.box(), (block.extra() ? extraBox : line).get().getRGB(), 1f);
            }
        }
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        boolean showName = name.get();
        boolean showProgress = progress.get();
        if (!showName && !showProgress) return;
        for (Shown block : shown()) {
            Optional<Vector3f> screen = WorldToScreen.projectToGui(block.center());
            if (screen.isEmpty()) continue;
            Vector3f at = screen.get();
            float perBlock = WorldToScreen.guiUnitsPerBlock(Math.max(0.05f, at.z));
            if (perBlock <= 0f) continue;
            String top = showName ? block.name() : null;
            String bottom = showProgress ? block.status() : null;
            int widest = Math.max(top == null ? 0 : Manager.FONT.width(top), bottom == null ? 0 : Manager.FONT.width(bottom));
            int lineHeight = Manager.FONT.height();
            // The text is sized to the block in the world, never larger than the GUI's own: it stays inside the box.
            float size = Math.min(LABEL_HEIGHT * perBlock / lineHeight, LABEL_WIDTH * perBlock / Math.max(1, widest));
            size = Math.min(size, 1f);
            int lines = (top != null ? 1 : 0) + (bottom != null ? 1 : 0);
            float gap = LABEL_GAP * perBlock / size;
            float y = -(lines * lineHeight + (lines - 1) * gap) / 2f;

            var pose = event.context().pose();
            pose.pushMatrix();
            pose.translate(at.x, at.y);
            pose.scale(size, size);
            if (top != null) {
                Manager.FONT.draw(event.context(), top, -Manager.FONT.width(top) / 2f, y, 0xFFFFFFFF, true);
                y += lineHeight + gap;
            }
            if (bottom != null) Manager.FONT.draw(event.context(), bottom, -Manager.FONT.width(bottom) / 2f, y, block.statusColor(), true);
            pose.popMatrix();
        }
    }
}
