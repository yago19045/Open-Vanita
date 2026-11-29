package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Fills the floor under you: the block under each block your feet are in (Multi), or only under the one you stand in.
 * Cover only fills under a block your body is inside of, as when you phase. A flat floor of obsidian under you keeps
 * crystals from going under your feet.
 */
@AutoService(Module.class)
public class Flatten extends PlaceModule {
    public final RegistryListSetting whitelist = blocks("Blocks", "Blocks to place; empty is obsidian");
    public final BooleanSetting multi = bool("Multi", "Fills under every block your feet are in, not just one", true);
    public final BooleanSetting cover = bool("Cover", "Only under blocks your body is inside of", false);
    public final BooleanSetting groundOnly = bool("GroundOnly", "Only while you stand on blocks (or a ladder)", false);
    public final BooleanSetting phasedOnly = bool("PhasedOnly", "Only while you are inside a block", false);
    public final BooleanSetting pauseOnFlying = bool("PauseOnFlying", "Pauses while you fly with an elytra", false);
    public final BooleanSetting pauseInFluid = bool("PauseInFluid", "Pauses while you are in water or lava", false);

    public Flatten() {
        super("Flatten", "Fills the floor under your feet", Category.COMBAT, false);
        ownSettingsFirst();
    }

    @Override
    protected boolean active(LocalPlayer player) {
        if (groundOnly.get() && !player.onGround() && !(player.level().getBlockState(player.blockPosition()).getBlock() instanceof LadderBlock)) return false;
        if (phasedOnly.get() && !phased(player)) return false;
        if (pauseOnFlying.get() && player.isFallFlying()) return false;
        return !pauseInFluid.get() || (!player.isInWater() && !player.isInLava());
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        List<BlockPos> feet = feet(player);
        Set<BlockPos> out = new LinkedHashSet<>();
        if (multi.get()) {
            for (BlockPos pos : feet) {
                if (!feet.contains(pos.below()) && (!cover.get() || inside(player, pos))) out.add(pos.below());
            }
        } else if (!cover.get() || inside(player, player.blockPosition())) {
            out.add(player.blockPosition().below());
        }
        return new ArrayList<>(out);
    }

    @Override
    protected int blockSlot(LocalPlayer player) {
        if (whitelist.get().isEmpty()) return BlockPlacer.findItem(player, stack -> stack.is(net.minecraft.world.item.Items.OBSIDIAN), useInventory());
        return BlockPlacer.findItem(player, stack -> stack.getItem() instanceof BlockItem item && whitelist.contains(item.getBlock()), useInventory());
    }

    @Override
    protected String blockName() {
        return whitelist.get().isEmpty() ? "obsidian" : "whitelisted blocks";
    }

    /** The blocks your feet are in. */
    private static List<BlockPos> feet(LocalPlayer player) {
        List<BlockPos> out = new ArrayList<>();
        AABB box = new AABB(player.getX() - 0.3, player.getY(), player.getZ() - 0.3, player.getX() + 0.3, player.getY() + 0.4, player.getZ() + 0.3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            out.add(pos.immutable());
        }
        return out;
    }

    /** The block at {@code pos} has collision reaching into your box. */
    private static boolean inside(LocalPlayer player, BlockPos pos) {
        AABB body = player.getBoundingBox();
        return MC.level.getBlockState(pos).getCollisionShape(MC.level, pos).toAabbs().stream().anyMatch(box -> box.move(pos).intersects(body));
    }

    /** Your box is inside some block. */
    private static boolean phased(LocalPlayer player) {
        AABB body = player.getBoundingBox().deflate(1.0E-3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            if (inside(player, pos)) return true;
        }
        return false;
    }
}
