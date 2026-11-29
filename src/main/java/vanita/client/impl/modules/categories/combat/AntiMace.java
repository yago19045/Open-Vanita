package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.world.OffhandPlacer;

import java.awt.Color;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Boxes the nearest enemy in obsidian: the roof first, then the walls, and the floor while they are in the air. One side
 * stays open for a crystal. HeadCover roofs you while a mace user dives at you.
 */
@AutoService(Module.class)
public class AntiMace extends Module {
    private static final long RENDER_MS = 1000L;
    /** A block the server has not shown yet is sent again after this long. */
    private static final long RETRY_MS = 500L;
    private static final double EDGE = 1e-3;

    public final NumberSetting range = num("Range", "Reach to the enemy", 2, 10, 6, 0.5, null, null).withSuffix("b");
    public final BooleanSetting maceOnly = bool("MaceOnly", "Only an enemy holding a mace or flying", false);
    public final BooleanSetting crystalSpot = bool("CrystalSpot", "Leaves the closest side open for a crystal", true);
    public final BooleanSetting headCover = bool("HeadCover", "Roofs you while a mace user dives at you", true);
    public final BooleanSetting pauseEat = bool("PauseEat", "Waits while you eat", true);
    public final BooleanSetting render = bool("Render", "Draws the placed blocks and the open side", true);
    public final ColorSetting color = color("Color", "Colour of the drawing", new Color(170, 100, 255, 60), true);

    private final Map<BlockPos, Long> sent = new HashMap<>();
    private BlockPos crystalPos;
    private Player target;

    public AntiMace() {
        super("AntiMace", "Boxes the nearest enemy in obsidian, leaving one side open for a crystal", Category.COMBAT);
    }

    @Override
    public void onDisable() {
        sent.clear();
        crystalPos = null;
        target = null;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null || MC.gui.screen() != null) return;
        long now = System.currentTimeMillis();
        sent.values().removeIf(time -> now - time > RENDER_MS);
        target = findTarget(player);
        int slot = obsidianSlot(player);
        if (slot < 0 || (pauseEat.get() && player.isUsingItem())) return;

        LinkedHashSet<BlockPos> positions = new LinkedHashSet<>();
        if (headCover.get() && diverAbove(player)) positions.add(player.blockPosition().above(2));
        if (target != null) trapPositions(target, positions);

        positions.removeIf(pos -> {
            Long last = sent.get(pos);
            return last != null && now - last < RETRY_MS;
        });
        for (BlockPos pos : OffhandPlacer.placeBurst(player, positions, slot)) sent.put(pos, now);
    }

    private static int obsidianSlot(LocalPlayer player) {
        for (int slot = 0; slot < 9; slot++) {
            if (player.getInventory().getItem(slot).is(Items.OBSIDIAN)) return slot;
        }
        return -1;
    }

    private void trapPositions(Player enemy, Set<BlockPos> positions) {
        AABB box = enemy.getBoundingBox();
        int feetY = enemy.blockPosition().getY();
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (int x = Mth.floor(box.minX + EDGE); x <= Mth.floor(box.maxX - EDGE); x++) {
            for (int z = Mth.floor(box.minZ + EDGE); z <= Mth.floor(box.maxZ - EDGE); z++) {
                cells.add(new BlockPos(x, feetY, z));
            }
        }
        Set<BlockPos> ring = new LinkedHashSet<>();
        for (BlockPos cell : cells) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(side);
                if (!cells.contains(next)) ring.add(next);
            }
        }
        crystalPos = crystalSpot.get() ? pickCrystalSpot(ring) : null;
        for (BlockPos cell : cells) positions.add(cell.above(2));
        for (BlockPos next : ring) {
            if (!next.equals(crystalPos)) positions.add(next.above());
        }
        for (BlockPos next : ring) {
            if (!next.equals(crystalPos)) positions.add(next);
        }
        if (!enemy.onGround()) {
            for (BlockPos cell : cells) positions.add(cell.below());
        }
        if (crystalPos != null && MC.level.getBlockState(crystalPos.below()).canBeReplaced()) positions.add(crystalPos.below());
    }

    private BlockPos pickCrystalSpot(Set<BlockPos> ring) {
        Vec3 eye = MC.player.getEyePosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos next : ring) {
            if (!MC.level.getBlockState(next).canBeReplaced() || !MC.level.getBlockState(next.above()).canBeReplaced()) continue;
            BlockState base = MC.level.getBlockState(next.below());
            if (!base.is(Blocks.OBSIDIAN) && !base.is(Blocks.BEDROCK) && !base.canBeReplaced()) continue;
            double distance = eye.distanceTo(Vec3.atCenterOf(next));
            if (distance <= 5.0 && distance < bestDistance) {
                bestDistance = distance;
                best = next;
            }
        }
        return best;
    }

    private static boolean maceThreat(Player player) {
        return player.getMainHandItem().is(Items.MACE) || player.isFallFlying();
    }

    private static boolean diverAbove(LocalPlayer player) {
        for (Player other : MC.level.players()) {
            if (!AutoMace.valid(player, other) || !maceThreat(other)) continue;
            double dy = other.getY() - player.getY();
            double dx = other.getX() - player.getX();
            double dz = other.getZ() - player.getZ();
            if (dy > 2.5 && dy < 40.0 && dx * dx + dz * dz < 16.0 && other.getDeltaMovement().y < 0.0) return true;
        }
        return false;
    }

    /** Closest in range, any mace threat before anyone else. */
    private Player findTarget(LocalPlayer player) {
        double maxSq = range.getDouble() * range.getDouble();
        Player best = null;
        double bestScore = Double.MAX_VALUE;
        for (Player other : MC.level.players()) {
            if (!AutoMace.valid(player, other)) continue;
            boolean threat = maceThreat(other);
            double distance = player.distanceToSqr(other);
            if (distance > maxSq || (!threat && maceOnly.get())) continue;
            double score = distance - (threat ? 1000.0 : 0.0);
            if (score < bestScore) {
                bestScore = score;
                best = other;
            }
        }
        return best;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || MC.player == null) return;
        long now = System.currentTimeMillis();
        Color base = color.get();
        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            for (Map.Entry<BlockPos, Long> entry : sent.entrySet()) {
                float left = 1f - (float) (now - entry.getValue()) / RENDER_MS;
                if (left > 0f) fills.box(new AABB(entry.getKey()), new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (base.getAlpha() * left)).getRGB());
            }
        }
        if (crystalPos != null && target != null) {
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                lines.box(new AABB(crystalPos), new Color(base.getRed(), base.getGreen(), base.getBlue(), 255).getRGB(), 1.5f);
            }
        }
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getGameProfile().name();
    }
}
