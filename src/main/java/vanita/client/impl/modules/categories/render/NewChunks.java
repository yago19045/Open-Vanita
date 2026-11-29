package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class NewChunks extends Module {

    public static NewChunks INSTANCE;

    public final BooleanSetting liquids = bool("Liquids", "Detect new chunks via flowing liquid generation state", true);
    public final BooleanSetting box = bool("Box", "Draw 3D chunk boundary pillar box instead of a plane", false);
    public final NumberSetting lineWidth = num("LineWidth", "Grid line width in pixels", 0.5f, 4.0f, 1.5f, 0.5f);
    public final ColorSetting color = color("Color", "New chunk border color", new Color(255, 50, 50, 200), true);
    public final NumberSetting maxDistance = num("MaxDistance", "Max chunk render distance", 64.0f, 1024.0f, 512.0f, 32.0f).withSuffix("m");

    private final Set<ChunkPos> detectedChunks = ConcurrentHashMap.newKeySet();

    public NewChunks() {
        super("NewChunks", "Highlights newly generated chunks on anarchy servers for base hunting", Category.RENDER);
        INSTANCE = this;
    }

    public Set<ChunkPos> getDetectedChunks() {
        return detectedChunks;
    }

    public void clear() {
        detectedChunks.clear();
    }

    public void markChunk(ChunkPos pos) {
        detectedChunks.add(pos);
    }

    public void scanChunk(LevelChunk chunk) {
        if (chunk == null || !liquids.get()) return;
        ChunkPos chunkPos = chunk.getPos();
        if (detectedChunks.contains(chunkPos)) return;

        int minY = chunk.getMinY();
        int maxY = Math.min(minY + 128, chunk.getMaxY());

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = minY; y < maxY; y++) {
                    FluidState fluid = chunk.getFluidState(x, y, z);
                    if (!fluid.isEmpty() && !fluid.isSource()) {
                        float height = fluid.getOwnHeight();
                        if (Math.abs(height - 0.8888889F) < 0.001F) {
                            BlockState below = chunk.getBlockState(new BlockPos(x, y - 1, z));
                            if (below.isAir() || !below.getFluidState().isEmpty()) {
                                detectedChunks.add(chunkPos);
                                return;
                            }
                        }
                    }
                }
            }
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (MC.level == null || MC.player == null || detectedChunks.isEmpty()) return;

        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        double maxDistSq = Math.pow(maxDistance.getDouble(), 2);
        int argb = color.get().getRGB();
        float width = lineWidth.getFloat();
        boolean doBox = box.get();

        double playerY = MC.player.getY();

        try (LineRenderer lines = LineRenderer.begin(event.poseStack())) {
            for (ChunkPos cp : detectedChunks) {
                double minX = cp.getMinBlockX();
                double minZ = cp.getMinBlockZ();
                double maxX = cp.getMaxBlockX() + 1.0;
                double maxZ = cp.getMaxBlockZ() + 1.0;

                double midX = (minX + maxX) / 2.0;
                double midZ = (minZ + maxZ) / 2.0;
                double distSq = (midX - camPos.x) * (midX - camPos.x) + (midZ - camPos.z) * (midZ - camPos.z);
                if (distSq > maxDistSq) continue;

                if (doBox) {
                    double minY = MC.level.getMinY();
                    double maxY = MC.level.getMaxY();
                    lines.box(new AABB(minX, minY, minZ, maxX, maxY, maxZ), argb, width);
                } else {
                    // 2D horizontal chunk square at the player's level
                    lines.line(minX, playerY, minZ, maxX, playerY, minZ, argb, width);
                    lines.line(maxX, playerY, minZ, maxX, playerY, maxZ, argb, width);
                    lines.line(maxX, playerY, maxZ, minX, playerY, maxZ, argb, width);
                    lines.line(minX, playerY, maxZ, minX, playerY, minZ, argb, width);
                }
            }
        } catch (Exception ignored) {
        }
    }
}
