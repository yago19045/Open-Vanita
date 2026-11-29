package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Drops cobwebs on the nearest enemy (Mio's WebAura): at their legs, and with Head over them. */
@AutoService(Module.class)
public class WebAura extends PlaceModule {
    /** Legs: their feet are at most this far above the floor of the block (on the ground or just off it). */
    private static final double LEGS_HEIGHT = 0.5;

    public final NumberSetting range = num("Range", "How far the target may be", 0.0, 6.0, 5.0, 0.5, null, null).withSuffix("m");
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Leaves players without armor alone", false);
    public final BooleanSetting onlyFish = bool("OnlyFish", "Only players crawling or swimming", false);
    public final BooleanSetting selfSafety = bool("SelfSafety", "Never where you are or are about to be", false);
    public final BooleanSetting extrapolation = bool("Extrapolation", "Places where they are going", true);
    public final NumberSetting ticks = num("Ticks", "Ticks ahead", 0, 8, 4, 1, "None", null).in(extrapolation);
    public final GroupSetting spots = group("Positions");
    public final BooleanSetting head = bool("Head", "Over their head", false).in(spots);
    public final BooleanSetting legs = bool("Legs", "At their legs", true).in(spots);

    public WebAura() {
        super("WebAura", "Traps your enemies with cobwebs", Category.COMBAT, false);
        hide(attack, autoDisable, jump, chorus, pearl, rubberBand);
        ownSettingsFirst();
    }

    @Override
    protected int blockSlot(LocalPlayer player) {
        return BlockPlacer.findItem(player, stack -> stack.is(Items.COBWEB), useInventory());
    }

    @Override
    protected String blockName() {
        return "cobwebs";
    }

    @Override
    protected int supportDepth() {
        return 0;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        Player target = target(player);
        if (target == null) return Collections.emptyList();
        AABB box = predicted(target);
        BlockPos feet = BlockPos.containing((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
        List<BlockPos> out = new ArrayList<>();
        if (legs.get() && box.minY - feet.getY() <= LEGS_HEIGHT) {
            out.add(feet.below());
            out.add(feet);
        }
        if (head.get()) out.add(feet.above());
        out.removeIf(pos -> !player.level().getFluidState(pos).isEmpty() || !safe(player, pos));
        return out;
    }

    private Player target(LocalPlayer player) {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || (onlyFish.get() && !other.isVisuallySwimming())) continue;
            if (ignoreNakeds.get() && !armored(other)) continue;
            double dist = other.distanceTo(player);
            if (dist <= range.getDouble() && dist < bestDist) {
                best = other;
                bestDist = dist;
            }
        }
        return best;
    }

    /** SelfSafety: the web would not land on you, now or as you move. */
    private boolean safe(LocalPlayer player, BlockPos pos) {
        if (!selfSafety.get()) return true;
        AABB block = new AABB(pos);
        if (player.getBoundingBox().intersects(block)) return false;
        if (!extrapolation.get()) return true;
        Vec3 step = new Vec3(player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo);
        for (int i = 1; i <= ticks.getInt(); i++) {
            if (player.getBoundingBox().move(step.scale(i)).intersects(block)) return false;
        }
        return true;
    }

    private AABB predicted(Player other) {
        if (!extrapolation.get() || ticks.getInt() == 0) return other.getBoundingBox();
        int n = ticks.getInt();
        return other.getBoundingBox().move((other.getX() - other.xo) * n, 0, (other.getZ() - other.zo) * n);
    }
}
