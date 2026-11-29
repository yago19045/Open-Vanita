package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.impl.util.world.HoleFinder;
import vanita.client.impl.util.world.Holes;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Fills the safe holes around you with obsidian (Mio's HoleFill), so enemies cannot hide in them. Smart only fills a
 * hole an enemy is standing over or walking to.
 */
@AutoService(Module.class)
public class HoleFill extends PlaceModule {
    public enum Mode { Plain, Smart }

    /** Smart: an enemy this far above the hole floor may still drop in. */
    private static final double SMART_HEIGHT = 3.0;
    /** SelfSafety: a hole this near you, out of a hole, is yours to take. */
    private static final double SELF_SAFE = 2.0;

    public final RegistryListSetting whitelist = blocks("Whitelist", "Blocks to fill with; empty is obsidian");
    public final BooleanSetting doubles = bool("Doubles", "Also two block long holes", false);
    public final EnumSetting<Mode> mode = enm("Mode", "Plain fills every hole; Smart only the ones enemies go for", Mode.Plain);
    public final NumberSetting smartRange = num("SmartRange", "How near the enemy must be to the hole", () -> mode.get() == Mode.Smart, 0.5, 4.0, 1.5, 0.5, null, null).withSuffix("m");
    public final NumberSetting range = num("Range", "How far the holes may be", 1.0, 6.0, 4.0, 0.5, null, null).withSuffix("m");
    public final NumberSetting verticalRange = num("VerticalRange", "How far above or below you", 1.0, 6.0, 3.0, 0.5, null, null).withSuffix("m");
    public final BooleanSetting onlySafe = bool("OnlySafe", "Only while you stand in a hole", false);
    public final BooleanSetting selfSafety = bool("SelfSafety", "Leaves the holes next to you alone while you are out of one", () -> mode.get() == Mode.Smart, false);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Ignores players without armor", () -> mode.get() == Mode.Smart, false);
    public final BooleanSetting self = bool("Self", "Also fills the hole you stand in (for cobwebs and the like)", this::softWhitelist, true);
    public final BooleanSetting extrapolation = bool("Extrapolation", "Smart: looks where the enemies are going", () -> mode.get() == Mode.Smart, true);
    public final NumberSetting ticks = num("Ticks", "Ticks ahead", () -> mode.get() == Mode.Smart && extrapolation.get(), 0, 8, 4, 1, "None", null);

    public HoleFill() {
        super("HoleFill", "Fills safe holes nearby with obsidian", Category.COMBAT, false);
        hide(airPlace, chorus);
        ownSettingsFirst();
    }

    @Override
    protected boolean active(LocalPlayer player) {
        return !onlySafe.get() || Holes.inHole(player.level(), player);
    }

    @Override
    protected int blockSlot(LocalPlayer player) {
        if (whitelist.get().isEmpty()) return super.blockSlot(player);
        return BlockPlacer.findItem(player, stack -> stack.getItem() instanceof BlockItem item && whitelist.contains(item.getBlock()), useInventory());
    }

    @Override
    protected String blockName() {
        return whitelist.get().isEmpty() ? super.blockName() : "whitelisted blocks";
    }

    /** A hole is filled from its floor up; there is always a floor to click. */
    @Override
    protected int supportDepth() {
        return 0;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        HoleFinder.Surface surface = (x, y, z) -> Holes.kind(MC.level.getBlockState(cursor.set(x, y, z)));
        Vec3 eye = player.getEyePosition();
        int reach = Mth.ceil(range.getDouble());
        int vertical = Mth.ceil(verticalRange.getDouble());
        BlockPos origin = player.blockPosition();
        BlockPos mine = BlockPos.containing(player.position());
        boolean fillOwn = self.get() && softWhitelist();
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                for (int y = -vertical; y <= vertical; y++) {
                    HoleFinder.Hole hole = HoleFinder.find(surface, origin.getX() + x, origin.getY() + y, origin.getZ() + z, doubles.get());
                    if (hole == null) continue;
                    if (!doubles.get() && (hole.sizeX() > 1 || hole.sizeZ() > 1)) continue;
                    for (int dx = 0; dx < hole.sizeX(); dx++) {
                        for (int dz = 0; dz < hole.sizeZ(); dz++) {
                            BlockPos cell = new BlockPos(hole.x() + dx, hole.y(), hole.z() + dz);
                            Vec3 centre = Vec3.atCenterOf(cell);
                            if (eye.distanceTo(centre) > range.getDouble() || Math.abs(eye.y - centre.y) > verticalRange.getDouble()) continue;
                            if (!fillOwn && cell.equals(mine)) continue;
                            if (mode.get() == Mode.Smart && !wanted(player, cell)) continue;
                            out.add(cell);
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Smart: an enemy is over the hole, out of a hole of their own, and standing still or walking towards it. */
    private boolean wanted(LocalPlayer player, BlockPos cell) {
        Vec3 centre = Vec3.atCenterOf(cell);
        if (selfSafety.get() && !Holes.inHole(player.level(), player) && player.position().distanceTo(centre) < SELF_SAFE) return false;
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || (ignoreNakeds.get() && !armored(other))) continue;
            AABB box = predicted(other);
            Vec3 feet = new Vec3((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
            double horizontal = Math.hypot(feet.x - centre.x, feet.z - centre.z);
            if (horizontal > smartRange.getDouble() || other.getY() <= cell.getY() || box.minY - cell.getY() > SMART_HEIGHT) continue;
            if (Holes.inHole(other.level(), other)) continue;
            Vec3 motion = new Vec3(other.getX() - other.xo, 0, other.getZ() - other.zo);
            boolean still = motion.lengthSqr() < 1.0E-4;
            boolean towards = motion.dot(new Vec3(centre.x - other.getX(), 0, centre.z - other.getZ())) > 0;
            if (still || towards) return true;
        }
        return false;
    }

    private AABB predicted(Player other) {
        if (!extrapolation.get() || ticks.getInt() == 0) return other.getBoundingBox();
        int n = ticks.getInt();
        return other.getBoundingBox().move((other.getX() - other.xo) * n, 0, (other.getZ() - other.zo) * n);
    }

    /** The whitelist holds a block you can stand in (cobwebs...), so filling your own hole is not trapping yourself. */
    private boolean softWhitelist() {
        for (String id : whitelist.get()) {
            Identifier key = Identifier.tryParse(id);
            if (key == null) continue;
            Block block = BuiltInRegistries.BLOCK.getValue(key);
            // 1.21.11 blocksMotion(), gone in 26.3: solid and not a cobweb or bamboo sapling.
            if (block == Blocks.COBWEB || block == Blocks.BAMBOO_SAPLING || !block.defaultBlockState().isSolid()) return true;
        }
        return false;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
