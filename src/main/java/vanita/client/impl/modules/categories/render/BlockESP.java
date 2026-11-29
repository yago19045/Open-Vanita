package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3fc;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.ListMode;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Highlights the blocks of the list around you (WhiteList), or every block but the list (BlackList). The loaded
 * chunks in Range are scanned every few ticks, section by section; a section whose palette holds none of the blocks
 * is skipped whole. The nearest Limit blocks are drawn, with a tracer line to each when Tracers is on.
 */
@AutoService(Module.class)
public class BlockESP extends Module {
    /** Ticks between two scans. */
    private static final int SCAN_EVERY = 10;
    private static final int SECTION = 16;

    public final EnumSetting<ListMode> mode = enm("Mode", "WhiteList: only the list; BlackList: every block but the list", ListMode.WhiteList);
    public final RegistryListSetting blocks = blocks("Blocks", "Blocks for Mode");
    public final NumberSetting range = num("Range", "How far to look for blocks", 4, 128, 48, 1).withSuffix("m");
    public final NumberSetting limit = num("Limit", "Most blocks drawn, the nearest first", 1, 2000, 300, 1);
    public final BooleanSetting blockColor = bool("BlockColor", "Each block in its map color instead of the colors below", false);
    public final BooleanSetting fill = bool("Fill", "Fills the blocks", true);
    public final ColorSetting fillColor = color("FillColor", "Fill color", () -> fill.get() && !blockColor.get(), new Color(90, 170, 255, 40), true);
    public final BooleanSetting outline = bool("Outline", "Outlines the blocks", true);
    public final ColorSetting outlineColor = color("OutlineColor", "Outline color", () -> outline.get() && !blockColor.get(), new Color(90, 170, 255, 255), true);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width", outline::get, 0.1f, 5.0f, 1.0f);
    public final BooleanSetting tracers = bool("Tracers", "A line from the middle of your screen to each block", false);
    public final ColorSetting tracerColor = color("TracerColor", "Tracer color", () -> tracers.get() && !blockColor.get(), new Color(90, 170, 255, 200), true);
    public final NumberSetting tracerWidth = num("TracerWidth", "Tracer width", tracers::get, 0.1f, 5.0f, 1.0f);

    /** A block found: where, its outline box in the world, and its map color. */
    public record Found(BlockPos pos, AABB box, int mapColor) {}

    private List<Found> found = List.of();
    private int ticks;

    public BlockESP() {
        super("BlockESP", "Highlights the blocks you pick", Category.RENDER);
    }

    @Override
    public void onEnable() {
        ticks = SCAN_EVERY;
    }

    @Override
    public void onDisable() {
        found = List.of();
    }

    @Override
    public void onTick() {
        if (MC.level == null || MC.player == null) {
            found = List.of();
            return;
        }
        if (++ticks < SCAN_EVERY) return;
        ticks = 0;
        found = scan();
    }

    private List<Found> scan() {
        ListMode list = mode.get();
        Predicate<BlockState> wanted = state -> !state.isAir() && list.allows(blocks.contains(state.getBlock()));
        BlockPos origin = MC.player.blockPosition();
        int r = range.getInt();
        long rangeSq = (long) r * r;
        int minSection = Math.max(MC.level.getMinSectionY(), Math.floorDiv(origin.getY() - r, SECTION));
        int maxSection = Math.min(MC.level.getMaxSectionY(), Math.floorDiv(origin.getY() + r, SECTION));
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4, chunks = (r >> 4) + 1;

        // The nearest Limit blocks, farthest on top: a BlackList matches most of the world, so nothing else is kept.
        int max = limit.getInt();
        PriorityQueue<Hit> nearest = new PriorityQueue<>(Comparator.comparingLong(Hit::distSq).reversed());
        for (int cx = chunkX - chunks; cx <= chunkX + chunks; cx++) {
            for (int cz = chunkZ - chunks; cz <= chunkZ + chunks; cz++) {
                LevelChunk chunk = MC.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = minSection; sy <= maxSection; sy++) {
                    LevelChunkSection section = sections[MC.level.getSectionIndexFromSectionY(sy)];
                    if (section.hasOnlyAir() || !section.maybeHas(wanted)) continue;
                    for (int y = 0; y < SECTION; y++) {
                        int wy = sy * SECTION + y;
                        for (int z = 0; z < SECTION; z++) {
                            int wz = cz * SECTION + z;
                            for (int x = 0; x < SECTION; x++) {
                                int wx = cx * SECTION + x;
                                long dx = wx - origin.getX(), dy = wy - origin.getY(), dz = wz - origin.getZ();
                                long distSq = dx * dx + dy * dy + dz * dz;
                                if (distSq > rangeSq) continue;
                                if (nearest.size() >= max && distSq >= nearest.peek().distSq()) continue;
                                if (!wanted.test(section.getBlockState(x, y, z))) continue;
                                nearest.add(new Hit(BlockPos.asLong(wx, wy, wz), distSq));
                                if (nearest.size() > max) nearest.poll();
                            }
                        }
                    }
                }
            }
        }
        List<Hit> sorted = new ArrayList<>(nearest);
        sorted.sort(Comparator.comparingLong(Hit::distSq));
        List<Found> hits = new ArrayList<>(sorted.size());
        for (Hit hit : sorted) {
            BlockPos pos = BlockPos.of(hit.pos());
            BlockState state = MC.level.getBlockState(pos);
            hits.add(new Found(pos, box(state, pos), state.getMapColor(MC.level, pos).col));
        }
        return hits;
    }

    /** A scanned block: its packed position and squared distance from you. */
    private record Hit(long pos, long distSq) {}

    /** The block's outline shape, or the whole block for blocks with none (light, structure void). */
    private static AABB box(BlockState state, BlockPos pos) {
        VoxelShape shape = state.getShape(MC.level, pos);
        return shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        List<Found> snapshot = found;
        if (snapshot.isEmpty()) return;
        boolean own = blockColor.get();
        if (fill.get()) {
            int alpha = fillColor.get().getAlpha();
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                for (Found f : snapshot) {
                    fills.box(f.box(), own ? alpha << 24 | f.mapColor() : fillColor.get().getRGB());
                }
            }
        }
        if (outline.get()) {
            int alpha = outlineColor.get().getAlpha();
            float width = lineWidth.getFloat();
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                for (Found f : snapshot) {
                    lines.box(f.box(), own ? alpha << 24 | f.mapColor() : outlineColor.get().getRGB(), width);
                }
            }
        }
        if (tracers.get()) {
            // From a step in front of the camera, so the lines leave the middle of the screen.
            Camera camera = MC.gameRenderer.mainCamera();
            Vector3fc forward = camera.forwardVector();
            Vec3 from = camera.position().add(forward.x(), forward.y(), forward.z());
            int alpha = tracerColor.get().getAlpha();
            float width = tracerWidth.getFloat();
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                for (Found f : snapshot) {
                    Vec3 to = f.box().getCenter();
                    lines.line(from.x, from.y, from.z, to.x, to.y, to.z, own ? alpha << 24 | f.mapColor() : tracerColor.get().getRGB(), width);
                }
            }
        }
    }

    @Override
    public String getInfo() {
        return String.valueOf(found.size());
    }
}
