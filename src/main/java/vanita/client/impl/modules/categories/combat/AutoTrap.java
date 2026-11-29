package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.render.LogoutSpots;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.world.SurroundMath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Traps the enemy nearest your crosshair in obsidian (Mio's AutoTrap): the blocks around their legs and face, over
 * their head, and with AntiStep one higher so they cannot step out. SelfTrap and FishTrap are the same with another
 * target.
 */
@AutoService(Module.class)
public class AutoTrap extends PlaceModule {
    /** A target moving faster than this (km/h, as Mio counts) is not trapped: the blocks would land behind them. */
    private static final double MAX_SPEED_KMH = 20.0;
    /** Nor one rising or falling more than this per tick. */
    private static final double MAX_VERTICAL = 0.6;
    /** A block this far under the feet counts as standing on it. */
    private static final double GROUND_CHECK = 0.05;

    public final NumberSetting range = num("Range", "How far the target may be", 1.0, 8.0, 5.0, 0.5, null, null).withSuffix("m");
    public final BooleanSetting sequential = bool("Sequential", "Places again the moment a block of the trap breaks", false);
    public final GroupSetting targets = group("Targets");
    public final BooleanSetting head = bool("Head", "The block over their head", true).in(targets);
    public final BooleanSetting face = bool("Face", "The blocks around their face", true).in(targets);
    public final BooleanSetting legs = bool("Legs", "The blocks around their legs", false).in(targets);
    public final BooleanSetting logout = bool("Logout", "With no player to trap, traps a LogoutSpots spot in range, to its hitbox", false).in(targets);
    public final BooleanSetting antiStep = bool("AntiStep", "One more block over the head, so they cannot step out", false);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Leaves players without armor alone", false);
    public final BooleanSetting onlyObby = bool("OnlyObby", "Only obsidian; otherwise any block as blast resistant", false);

    protected Player target;

    public AutoTrap() {
        this("AutoTrap", "Traps your enemies with obsidian", false);
    }

    protected AutoTrap(String name, String description, boolean jumpDefault) {
        super(name, description, Category.COMBAT, jumpDefault);
        ownSettingsFirst();
    }

    @Override
    public void onDisable() {
        super.onDisable();
        target = null;
    }

    @Override
    protected boolean sequential() {
        return sequential.get();
    }

    @Override
    protected boolean onlyObsidian() {
        return onlyObby.get();
    }

    /** Head without Face: the support for the head block may be three blocks deep. */
    @Override
    protected int supportDepth() {
        return 3;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        target = target(player);
        List<BlockPos> spots;
        if (target != null && !tooFast(target)) {
            spots = trap(player, box(target), target.getBbHeight());
        } else {
            AABB spot = target == null && on(logout) ? logoutSpot(player) : null;
            if (spot == null) return Collections.emptyList();
            // The hitbox they logged out with: a crawling or sneaking player gets a trap that size.
            spots = trap(player, spot, (float) spot.getYsize());
        }
        spots.removeIf(pos -> player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > range.getDouble());
        return spots;
    }

    /** The blocks of the trap around {@code box}, bottom up. */
    protected final List<BlockPos> trap(LocalPlayer player, AABB box, float height) {
        Set<BlockPos> feet = SurroundMath.feet(box);
        // Levels at their sides: legs at 0, the face at 1 when they are that tall; the head block above the top one.
        int top = Mth.floor(height) + 1;
        Set<BlockPos> out = new LinkedHashSet<>();
        List<BlockPos> ring = SurroundMath.ring(feet, false);
        for (int level = 0; level < top; level++) {
            boolean wanted = level == 0 ? wantsLegs() : wantsFace();
            if (!wanted) continue;
            for (BlockPos pos : ring) out.add(pos.above(level));
        }
        if (wantsHead()) {
            for (BlockPos pos : feet) out.add(pos.above(top));
        }
        if (on(antiStep)) {
            for (BlockPos pos : feet) out.add(pos.above(top + 1));
        }
        return new ArrayList<>(out);
    }

    protected boolean wantsHead() {
        return on(head);
    }

    protected boolean wantsFace() {
        return on(face);
    }

    protected boolean wantsLegs() {
        return on(legs);
    }

    /** Where the target is, as far as we can tell. */
    protected AABB box(Player other) {
        return other.getBoundingBox();
    }

    /** The enemy in range closest to your crosshair, standing on the ground. */
    protected Player target(LocalPlayer player) {
        Player best = null;
        float bestAngle = Float.MAX_VALUE;
        for (Player other : MC.level.players()) {
            if (!valid(player, other)) continue;
            float[] aim = aimAt(player, other.getBoundingBox().getCenter());
            float angle = Mth.degreesDifferenceAbs(player.getYRot(), aim[0]);
            if (angle < bestAngle) {
                best = other;
                bestAngle = angle;
            }
        }
        return best;
    }

    /** The logout spot in range closest to your crosshair, by its hitbox, or null. */
    private AABB logoutSpot(LocalPlayer player) {
        AABB best = null;
        float bestAngle = Float.MAX_VALUE;
        for (AABB box : LogoutSpots.spotBoxes()) {
            Vec3 center = box.getCenter();
            if (player.getEyePosition().distanceTo(center) > range.getDouble()) continue;
            float angle = Mth.degreesDifferenceAbs(player.getYRot(), aimAt(player, center)[0]);
            if (angle < bestAngle) {
                best = box;
                bestAngle = angle;
            }
        }
        return best;
    }

    protected boolean valid(LocalPlayer player, Player other) {
        return enemy(player, other) && standing(other) && player.distanceTo(other) <= range.getDouble()
                && (!on(ignoreNakeds) || armored(other));
    }

    /** onGround only comes from packets: a FakePlayer never has it, and a player just in view not until their next one. */
    private static boolean standing(Player other) {
        return other.onGround() || !other.level().noCollision(other, other.getBoundingBox().move(0, -GROUND_CHECK, 0));
    }

    private static boolean tooFast(Player other) {
        double perTick = Math.hypot(other.getX() - other.xo, other.getZ() - other.zo);
        return perTick * 20 * 3.6 > MAX_SPEED_KMH || Math.abs(other.getY() - other.yo) > MAX_VERTICAL;
    }
}
