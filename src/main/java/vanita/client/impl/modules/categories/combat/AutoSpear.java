package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.RotationMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Steers a spear charge: aims at the enemy's eyes (led by their motion) while you can see them, and once you are within
 * SpearRange turns away for PullTime, towards a spot 15 blocks from them on your side, behind you, that both of you can see, to come round for
 * the next charge. AntiSpear turns away whenever you are lower than the enemy by more than MinHeight.
 */
@AutoService(Module.class)
public class AutoSpear extends Module {
    public enum Priority { Angle, Distance }

    /** How far from the enemy the spot to turn towards is. */
    private static final double AWAY = 15;

    public final EnumSetting<Priority> priority = enm("Priority", "Which enemy to pick", Priority.Angle);
    public final NumberSetting range = num("Range", "How far enemies are looked for", 0, 300, 40, 1, null, null).withSuffix("b");
    public final NumberSetting predict = num("PredictTicks", "How many ticks ahead the enemy is led", 0, 10, 2, 0.5, null, null).withSuffix("t");
    public final NumberSetting spearRange = num("SpearRange", "How close counts as a hit, to turn away", 0, 10, 5, 0.1, null, null).withSuffix("b");
    public final NumberSetting minPitch = num("MinPitch", "The flattest look used to turn away", 0, 90, 30, 1, null, null);
    public final NumberSetting pullTime = num("PullTime", "How long to turn away after a hit", 0, 2000, 400, 10, null, null).withSuffix("ms");
    public final BooleanSetting antiSpear = bool("AntiSpear", "Turns away while you are below the enemy", false);
    public final NumberSetting minHeight = num("MinHeight", "How far below the enemy you may be", antiSpear::get, -10, 20, 2, 0.5, null, null).withSuffix("b");
    public final NumberSetting avoidPitch = num("AvoidPitch", "The flattest look used to get away from below", antiSpear::get, 0, 90, 60, 1, null, null);
    public final BooleanSetting requireSpear = bool("RequireSpear", "Only while you hold a spear", true);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Leaves players without armor alone", false);

    private long hitAt;
    private Vec3 away;
    private Player target;

    public AutoSpear() {
        super("AutoSpear", "Aims your spear charges at enemies and turns away between them", Category.COMBAT);
    }

    @Override
    public void onEnable() {
        hitAt = 0;
        away = null;
        target = null;
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getGameProfile().name();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        target = null;
        if (player == null || MC.level == null || player.isSpectator()) return;
        if (requireSpear.get() && !player.getMainHandItem().is(ItemTags.SPEARS)) {
            away = null;
            return;
        }
        target = pick(player);
        if (target == null) {
            away = null;
            return;
        }
        double ticks = predict.getDouble();
        Vec3 lead = new Vec3(target.getX() - target.xo, target.getY() - target.yo, target.getZ() - target.zo).scale(ticks);
        Vec3 eye = target.getEyePosition().add(lead);
        Vec3 feet = target.position().add(lead);
        Vec3 own = player.getEyePosition();
        float flattest = minPitch.getFloat();
        long now = System.currentTimeMillis();
        if (now - hitAt >= pullTime.getLong()) {
            away = null;
            if (antiSpear.get() && player.getY() < feet.y + minHeight.getDouble()) {
                hitAt = now;
                flattest = avoidPitch.getFloat();
            } else if (!blocked(eye, own)) {
                aim(player, eye);
                if (eye.distanceTo(own) <= spearRange.getDouble()) hitAt = now;
                return;
            }
        }
        if (away == null) away = turnAway(player, eye, feet, flattest);
        if (away != null) aim(player, away);
    }

    private Player pick(LocalPlayer player) {
        Player best = null;
        double bestScore = Double.MAX_VALUE;
        Vec3 eye = player.getEyePosition();
        for (Player other : MC.level.players()) {
            if (!PlaceModule.enemy(player, other) || other.isCreative()) continue;
            if (eye.distanceTo(other.position()) > range.getDouble()) continue;
            if (ignoreNakeds.get() && !PlaceModule.armored(other)) continue;
            double score;
            if (priority.get() == Priority.Distance) {
                score = player.distanceToSqr(other);
            } else {
                Vec3 to = other.getEyePosition();
                float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, to.x, to.y, to.z);
                score = Math.abs(Mth.wrapDegrees(aim[0] - player.getYRot())) + Math.abs(aim[1] - player.getXRot());
            }
            if (score < bestScore) {
                best = other;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * A spot 15 blocks from the enemy towards and past you, seen from both of you at eye and feet height: looking away from them,
     * from {@code flattest} pitch up to straight, upwards first, the yaw swept out to either side.
     */
    private Vec3 turnAway(LocalPlayer player, Vec3 eye, Vec3 feet, float flattest) {
        Vec3 own = player.getEyePosition();
        float back = RotationMath.rotation(own.x, own.y, own.z, eye.x, eye.y, eye.z)[0] - 180f;
        for (float sign : new float[]{-1f, 1f}) {
            for (float pitch = flattest; pitch <= 90f; pitch += 5f) {
                for (float off = 0f; off <= 180f; off += 5f) {
                    for (float side : new float[]{1f, -1f}) {
                        Vec3 dir = Vec3.directionFromRotation(pitch * sign, back + off * side).scale(AWAY);
                        Vec3 high = eye.add(dir).add(0, 1, 0);
                        Vec3 low = feet.add(dir).add(0, 1, 0);
                        if (!blocked(high, own) && !blocked(low, player.position()) && !blocked(high, eye) && !blocked(low, feet)) return high;
                    }
                }
            }
        }
        return null;
    }

    private static boolean blocked(Vec3 from, Vec3 to) {
        return MC.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, MC.player)).getType() == HitResult.Type.BLOCK;
    }

    private void aim(LocalPlayer player, Vec3 point) {
        Vec3 eye = player.getEyePosition();
        float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, point.x, point.y, point.z);
        AimArbiter.request(this, AimArbiter.AUTO_SPEAR, aim[0], aim[1]);
    }
}
