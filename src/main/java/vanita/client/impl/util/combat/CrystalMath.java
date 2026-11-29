package vanita.client.impl.util.combat;

import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * An end crystal's explosion damage as vanilla 1.21.11 works it out (ServerExplosion.getSeenPercent,
 * ExplosionDamageCalculator, Player.hurtServer's difficulty scaling, CombatRules, LivingEntity's magic absorption),
 * the target extrapolation and the DamageSync ramp. Pure: no world access.
 */
public final class CrystalMath {
    /** The crystal's explosion power. */
    public static final float POWER = 6f;
    /** Twice the power: the explosion reaches no entity whose feet are farther than this from its centre. */
    public static final double DIAMETER = POWER * 2.0;

    private CrystalMath() {}

    /**
     * The damage before any reduction (ExplosionDamageCalculator.getEntityDamageAmount). {@code distance} runs from the
     * entity's feet to the centre; {@code exposure} is getSeenPercent's share. 0 past the diameter.
     */
    public static float explosionDamage(double distance, double exposure) {
        double share = distance / DIAMETER;
        if (share > 1.0) return 0f;
        double impact = (1.0 - share) * exposure;
        return (float) ((impact * impact + impact) / 2.0 * 7.0 * DIAMETER + 1.0);
    }

    /** Player.hurtServer: explosions scale with the difficulty for players. */
    public static float scaleForDifficulty(float damage, Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL -> 0f;
            case EASY -> Math.min(damage / 2f + 1f, damage);
            case NORMAL -> damage;
            case HARD -> damage * 3f / 2f;
        };
    }

    /** CombatRules.getDamageAfterAbsorb without a weapon (an explosion carries none). */
    public static float afterArmor(float damage, float armor, float toughness) {
        return afterArmor(damage, armor, toughness, 0);
    }

    /** CombatRules.getDamageAfterAbsorb with Breach on the weapon: each level takes 0.15 off the armor's share. */
    public static float afterArmor(float damage, float armor, float toughness, int breach) {
        float toughnessFactor = 2f + toughness / 4f;
        float effective = clamp(armor - damage / toughnessFactor, armor * 0.2f, 20f) / 25f;
        if (breach > 0) effective = clamp(effective - 0.15f * breach, 0f, 1f);
        return damage * (1f - effective);
    }

    /** LivingEntity.getDamageAfterMagicAbsorb: Resistance takes 5 of every 25 per level (amplifier + 1). */
    public static float afterResistance(float damage, int level) {
        return Math.max(damage * (25 - level * 5) / 25f, 0f);
    }

    /** CombatRules.getDamageAfterMagicAbsorb: each point of EPF, capped at 20, takes 1/25. */
    public static float afterProtection(float damage, int epf) {
        return damage * (1f - clamp(epf, 0f, 20f) / 25f);
    }

    /**
     * The points getSeenPercent casts from, over any box: the same steps, loops and centring offsets. Empty for a box
     * with a negative size.
     */
    public static List<Vec3> samplePoints(AABB box) {
        double stepX = 1.0 / ((box.maxX - box.minX) * 2.0 + 1.0);
        double stepY = 1.0 / ((box.maxY - box.minY) * 2.0 + 1.0);
        double stepZ = 1.0 / ((box.maxZ - box.minZ) * 2.0 + 1.0);
        double offsetX = (1.0 - Math.floor(1.0 / stepX) * stepX) / 2.0;
        double offsetZ = (1.0 - Math.floor(1.0 / stepZ) * stepZ) / 2.0;
        List<Vec3> points = new ArrayList<>();
        if (stepX < 0.0 || stepY < 0.0 || stepZ < 0.0) return points;
        for (double x = 0.0; x <= 1.0; x += stepX) {
            for (double y = 0.0; y <= 1.0; y += stepY) {
                for (double z = 0.0; z <= 1.0; z += stepZ) {
                    points.add(new Vec3(lerp(x, box.minX, box.maxX) + offsetX, lerp(y, box.minY, box.maxY),
                            lerp(z, box.minZ, box.maxZ) + offsetZ));
                }
            }
        }
        return points;
    }

    /** Tells whether a box would be inside a block. */
    @FunctionalInterface
    public interface Collider {
        boolean blocked(AABB box);
    }

    /**
     * The box after {@code ticks} ticks of {@code motion}, moved one axis at a time (Y, then X, then Z). An axis that
     * runs into a block stops there for the ticks left.
     */
    public static AABB extrapolate(AABB box, Vec3 motion, int ticks, Collider collider) {
        double x = motion.x;
        double y = motion.y;
        double z = motion.z;
        AABB moved = box;
        for (int tick = 0; tick < ticks; tick++) {
            if (y != 0.0) {
                AABB next = moved.move(0.0, y, 0.0);
                if (collider.blocked(next)) y = 0.0;
                else moved = next;
            }
            if (x != 0.0) {
                AABB next = moved.move(x, 0.0, 0.0);
                if (collider.blocked(next)) x = 0.0;
                else moved = next;
            }
            if (z != 0.0) {
                AABB next = moved.move(0.0, 0.0, z);
                if (collider.blocked(next)) z = 0.0;
                else moved = next;
            }
        }
        return moved;
    }

    /** Mth.lerp. */
    private static double lerp(double delta, double start, double end) {
        return start + delta * (end - start);
    }

    /** Mth.clamp: {@code min} wins when the bounds cross. */
    private static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }
}
