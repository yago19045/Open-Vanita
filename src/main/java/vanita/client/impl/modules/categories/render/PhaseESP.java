package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class PhaseESP extends Module {

    /** Explosions do not break a block this resistant. */
    private static final float BLAST_PROOF = 600f;
    /** A block this close to your feet counts as next to you. */
    private static final double REACH = 0.01;

    public final BooleanSetting outline = bool("Outline", "Draws the edge of each square", true);
    public final ColorSetting safeFill = color("SafeFill", "Fill: bedrock in the block and under it", new Color(60, 220, 90, 60), true);
    public final ColorSetting safeLine = color("SafeLine", "Edge: bedrock in the block and under it", outline::get, new Color(60, 220, 90, 255), true).shade(Shade.LIGHTER);
    public final ColorSetting semiSafeFill = color("SemiSafeFill", "Fill: blast proof in the block and under it, not all bedrock", new Color(235, 200, 60, 60), true).shade(Shade.SHIFT_BACK);
    public final ColorSetting semiSafeLine = color("SemiSafeLine", "Edge: blast proof, not all bedrock", outline::get, new Color(235, 200, 60, 255), true).shade(Shade.SHIFT_BACK);
    public final ColorSetting unsafeFill = color("UnsafeFill", "Fill: nothing blast proof under the block", new Color(230, 60, 60, 60), true).shade(Shade.COMPLEMENT);
    public final ColorSetting unsafeLine = color("UnsafeLine", "Edge: nothing blast proof under the block", outline::get, new Color(230, 60, 60, 255), true).shade(Shade.COMPLEMENT);

    public PhaseESP() {
        super("PhaseESP", "Highlights safe blocks to phase into", Category.RENDER);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        LocalPlayer player = MC.player;
        ClientLevel world = MC.level;
        if (player == null || world == null) return;
        if (solid(world, player.blockPosition()) || player.isVisuallySwimming()) return;

        AABB feet = player.getBoundingBox();
        BlockPos from = BlockPos.containing(feet.minX - REACH, feet.minY, feet.minZ - REACH);
        BlockPos to = BlockPos.containing(feet.maxX + REACH, feet.minY, feet.maxZ + REACH);
        List<Square> squares = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            BlockState state = world.getBlockState(pos);
            if (!blastProof(state) || !solid(world, pos) || state.canBeReplaced()) continue;

            BlockPos below = pos.below();
            BlockState under = world.getBlockState(below);
            Safety safety = (safety(solid(world, below), blastProof(under), state.is(Blocks.BEDROCK), under.is(Blocks.BEDROCK)));
            VoxelShape shape = state.getShape(world, pos);
            AABB box = (shape.isEmpty() ? Shapes.block() : shape).bounds().move(pos);
            squares.add(new Square(new AABB(box.minX, pos.getY(), box.minZ, box.maxX, pos.getY(), box.maxZ), safety));
        }
        if (squares.isEmpty()) return;

        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            for (Square square : squares) fills.box(square.box(), fillOf(square.safety()).getRGB());
        }
        if (!outline.get()) return;
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            for (Square square : squares) lines.box(square.box(), lineOf(square.safety()).getRGB(), 1.0f);
        }
    }

    private record Square(AABB box, Safety safety) {}

    private Color fillOf(Safety safety) {
        return switch (safety) {
            case SAFE -> safeFill.get();
            case SEMI -> semiSafeFill.get();
            case UNSAFE -> unsafeFill.get();
        };
    }

    private Color lineOf(Safety safety) {
        return switch (safety) {
            case SAFE -> safeLine.get();
            case SEMI -> semiSafeLine.get();
            case UNSAFE -> unsafeLine.get();
        };
    }

    private static boolean solid(ClientLevel world, BlockPos pos) {
        return !world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
    }

    private static boolean blastProof(BlockState state) {
        return state.getBlock().getExplosionResistance() >= BLAST_PROOF;
    }

    /** Phasing into a block stands you on the one under it, so that one decides whether you are protected. */
    static Safety safety(boolean underSolid, boolean underBlastProof, boolean blockBedrock, boolean underBedrock) {
        if (!underSolid || !underBlastProof) return Safety.UNSAFE;
        return blockBedrock && underBedrock ? Safety.SAFE : Safety.SEMI;
    }

    enum Safety {
        SAFE,
        SEMI,
        UNSAFE
    }
}
