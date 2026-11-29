package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ConcretePowderBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.SandBlock;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Drops gravity blocks on the nearest enemy (Mio's AutoDrop): one over their head, and with nothing to click against
 * up there a pillar of obsidian next to them first.
 */
@AutoService(Module.class)
public class AutoDrop extends PlaceModule {
    private static final int CAGE_HEIGHT = 3;

    public final NumberSetting targetRange = num("TargetRange", "How far the target may be", 1.0, 6.0, 4.0, 0.5, null, null).withSuffix("m");
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Leaves players without armor alone", false);
    public final GroupSetting blocks = group("Blocks");
    public final BooleanSetting anvils = bool("Anvils", "Drops anvils", true).in(blocks);
    public final BooleanSetting sand = bool("Sand", "Drops sand", false).in(blocks);
    public final BooleanSetting gravel = bool("Gravel", "Drops gravel", false).in(blocks);
    public final BooleanSetting concrete = bool("Concrete", "Drops concrete powder", false).in(blocks);
    public final BooleanSetting dragonEgg = bool("DragonEgg", "Drops dragon eggs", false).in(blocks);
    public final BooleanSetting complete = bool("Complete", "Turns off once a block is dropped", false).in(autoDisable);

    /** This tick's drop: {@code cage} is the side for the pillar, null to drop over the head at {@code drop}. */
    private record Plan(Player target, BlockPos drop, Direction cage) {}

    private Plan plan;

    public AutoDrop() {
        super("AutoDrop", "Drops gravity blocks on your enemies", Category.COMBAT, false);
        hide(chorus);
        ownSettingsFirst();
        moveAfter(rubberBand, complete);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        plan = null;
    }

    /** The target is chosen before anything else, so no target is not reported as running out of blocks. */
    @Override
    protected boolean active(LocalPlayer player) {
        plan = select(player);
        return plan != null;
    }

    @Override
    protected int blockSlot(LocalPlayer player) {
        return plan != null && plan.cage() != null ? super.blockSlot(player) : gravitySlot(player);
    }

    @Override
    protected String blockName() {
        return plan != null && plan.cage() != null ? super.blockName() : "gravity blocks";
    }

    /** A gravity block must not grow supports of itself: the pillar is what gives it something to click against. */
    @Override
    protected int supportDepth() {
        return 0;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        Plan current = plan;
        if (current == null) return Collections.emptyList();
        if (current.cage() == null) return List.of(current.drop());
        BlockPos base = feet(current.target()).relative(current.cage());
        List<BlockPos> pillar = new ArrayList<>(CAGE_HEIGHT);
        for (int height = 0; height < CAGE_HEIGHT; height++) pillar.add(base.above(height));
        return pillar;
    }

    @Override
    protected void onPlaced(BlockPos pos) {
        Plan current = plan;
        if (current == null || current.cage() != null || !on(autoDisable) || !complete.get()) return;
        MC.execute(() -> {
            if (isEnabled()) disable("the block was dropped");
        });
    }

    private Plan select(LocalPlayer player) {
        boolean hasGravity = gravitySlot(player) != BlockPlacer.NONE;
        Plan best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || (ignoreNakeds.get() && !armored(other)) || inCobweb(other)) continue;
            double distance = player.getEyePosition().distanceTo(other.position());
            if (distance > targetRange.getDouble() || distance >= bestDistance) continue;
            Plan candidate = plan(player, other, hasGravity);
            if (candidate != null) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    private Plan plan(LocalPlayer player, Player target, boolean hasGravity) {
        ItemStack fullBlock = new ItemStack(Items.SAND);
        BlockPos drop = feet(target).above((int) Math.ceil(target.getBbHeight()));
        if (!player.level().getBlockState(drop.below()).canBeReplaced() || instantRebreak(drop)) return null;
        if (!placeable(player, drop, fullBlock)) return null;
        if (on(airPlace) || clickable(player, drop, fullBlock)) return new Plan(target, drop, null);
        Direction cage = cageSide(player, drop);
        if (cage == null) return null;
        return new Plan(target, drop, hasGravity ? cage : null);
    }

    /** The side whose column has a block closest under the drop height; null when no side has one in reach. */
    private Direction cageSide(LocalPlayer player, BlockPos drop) {
        Level level = player.level();
        Direction best = null;
        int bestDepth = Integer.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (on(strictDirection) && !facesEye(player.getEyePosition(), drop.relative(side), side.getOpposite())) continue;
            for (int depth = 0; depth < CAGE_HEIGHT && depth < bestDepth; depth++) {
                if (level.getBlockState(drop.relative(side).below(depth)).canBeReplaced()) continue;
                best = side;
                bestDepth = depth;
                break;
            }
        }
        return best;
    }

    private int gravitySlot(LocalPlayer player) {
        return BlockPlacer.findItem(player, this::allowed, useInventory());
    }

    private boolean allowed(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        Block block = item.getBlock();
        return (anvils.get() && block instanceof AnvilBlock)
                || (sand.get() && block instanceof SandBlock)
                || (gravel.get() && block == Blocks.GRAVEL)
                || (concrete.get() && block instanceof ConcretePowderBlock)
                || (dragonEgg.get() && block instanceof DragonEggBlock);
    }

    /** A block about to be broken by Speedmine's instant rebreak would not stay. */
    private static boolean instantRebreak(BlockPos pos) {
        if (!Speedmine.active()) return false;
        Speedmine.MineView mine = Speedmine.primary();
        return mine != null && mine.instant() && mine.progress01() >= 1f && pos.equals(mine.pos());
    }

    private static boolean inCobweb(Player other) {
        AABB box = other.getBoundingBox().deflate(1.0e-3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (other.level().getBlockState(pos).is(Blocks.COBWEB)) return true;
        }
        return false;
    }

    /** Mio rounds the height, so a player a little under a block's top still counts as standing on it. */
    private static BlockPos feet(Player other) {
        return BlockPos.containing(other.getX(), Math.round(other.getY()), other.getZ());
    }
}
