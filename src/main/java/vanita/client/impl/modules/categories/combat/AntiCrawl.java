package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mines the block over your head with the Speedmine so you stand up again. While: Crawling only while you crawl;
 * Smart also when the block under it is air (it is a lid over a standing space); Mining when the block under it is
 * being mined; Always whenever one is there. Stuck in bedrock-like blocks, it does nothing.
 */
@AutoService(Module.class)
public class AntiCrawl extends Module {
    public enum Selection { All, Whitelist, Blacklist }

    public enum While { Crawling, Smart, Mining, Always }

    private static final Set<Block> DEFAULT_WHITELIST = Set.of(Blocks.OBSIDIAN, Blocks.ENDER_CHEST, Blocks.CRYING_OBSIDIAN, Blocks.NETHERITE_BLOCK);

    public final EnumSetting<Selection> selection = enm("Selection", "Which blocks are mined", Selection.All);
    public final RegistryListSetting whitelist = blocks("Whitelist", "Only these with Whitelist; empty is obsidian, ender chests, crying obsidian and netherite");
    public final RegistryListSetting blacklist = blocks("Blacklist", "All but these with Blacklist; empty is fire");
    public final EnumSetting<While> mode = enm("While", "When the block over your head is mined", While.Crawling);

    public AntiCrawl() {
        super("AntiCrawl", "Mines the block over your head while you crawl", Category.COMBAT);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || !Speedmine.active() || Speedmine.manual()) return;
        // Your feet in an unbreakable block: there is no getting out by mining.
        for (BlockPos feet : blocks(new AABB(player.getX() - 0.3, player.getY(), player.getZ() - 0.3, player.getX() + 0.3, player.getY() + 0.4, player.getZ() + 0.3))) {
            BlockState state = MC.level.getBlockState(feet);
            if (state.getBlock().defaultDestroyTime() < 0 && touches(player, feet)) return;
        }
        List<BlockPos> heads = blocks(new AABB(player.getX() - 0.3, player.getY() + 1.5, player.getZ() - 0.3, player.getX() + 0.3, player.getY() + 1.5, player.getZ() + 0.3));
        While when = mode.get();
        boolean crawling = player.isVisuallyCrawling();
        for (BlockPos head : heads) {
            if (!valid(player, head)) continue;
            boolean wanted = when == While.Always || crawling
                    || (when == While.Smart && MC.level.getBlockState(head.below()).isAir())
                    || (when == While.Mining && Speedmine.owns(head.below()));
            if (wanted && mine(head)) return;
        }
    }

    /** The Speedmine takes it, or has it already. */
    private static boolean mine(BlockPos pos) {
        return Speedmine.owns(pos) || Speedmine.mine(pos);
    }

    private boolean valid(LocalPlayer player, BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty() || state.getBlock().defaultDestroyTime() < 0) return false;
        if (!touches(player, pos)) return false;
        Block block = state.getBlock();
        return switch (selection.get()) {
            case All -> true;
            case Whitelist -> whitelist.get().isEmpty() ? DEFAULT_WHITELIST.contains(block) : whitelist.contains(block);
            case Blacklist -> blacklist.get().isEmpty() ? block != Blocks.FIRE : !blacklist.contains(block);
        };
    }

    /** The block's collision reaches into the player's standing box (the one a crawl is kept for). */
    private static boolean touches(LocalPlayer player, BlockPos pos) {
        AABB standing = player.getBoundingBox().setMaxY(player.getY() + 1.8);
        BlockState state = MC.level.getBlockState(pos);
        return state.getCollisionShape(MC.level, pos).toAabbs().stream().anyMatch(box -> box.move(pos).intersects(standing));
    }

    private static List<BlockPos> blocks(AABB box) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            out.add(pos.immutable());
        }
        return out;
    }
}
