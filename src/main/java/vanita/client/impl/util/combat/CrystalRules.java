package vanita.client.impl.util.combat;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** The AutoCrystal's decisions that need no world: damage thresholds, the tie-break and the speed pacing. Pure, but lowestArmorPercent, which reads the target's armor. */
public final class CrystalRules {
    /** AntiSuicide keeps you above this much health + absorption. */
    public static final float SUICIDE_MARGIN = 2f;
    /** FacePlace: the least damage a crystal must deal while faceplacing. */
    public static final float FACE_DAMAGE = 0.6f;
    /** Mio's floor: a crystal under this never counts unless it is lethal. */
    public static final float LEAST_DAMAGE = 0.5f;
    /** DamageSync: those crystals go at most once every 500 ms on a target at full health and armor. */
    public static final double SYNC_SPEED = 2.0;

    private CrystalRules() {}

    /** SwapDelay and SwapPenalty, Mio's: true for {@code ticks} ticks of 50 ms after {@code fromMs}. */
    public static boolean swapWaits(long nowMs, long fromMs, double ticks) {
        return nowMs - fromMs < ticks * 50.0;
    }

    /**
     * The least damage a crystal must deal the target: none when it kills in {@code lethal} crystals, FaceDamage while
     * faceplacing, otherwise MinDamage, or the target's whole health when that is less. {@code health} is health +
     * absorption.
     */
    public static float required(float damage, float health, float lethal, boolean facePlacing, float faceDamage,
                                 float minDamage) {
        if (lethal(damage, health, lethal)) return 0f;
        return facePlacing ? faceDamage : Math.min(minDamage, health);
    }

    /** {@code lethal} crystals of this damage kill; 0 turns it off. */
    public static boolean lethal(float damage, float health, float lethal) {
        return lethal > 0f && damage * lethal >= health;
    }

    /** At most MaxSelf to you, and with AntiSuicide more than 2 health + absorption left. */
    public static boolean selfSafe(float self, float maxSelf, boolean antiSuicide, float health) {
        return self <= maxSelf && (!antiSuicide || self < health - SUICIDE_MARGIN);
    }

    /**
     * FacePlace: the target is at Health (health + absorption) or less, its most worn armor piece is at
     * ArmorThreshold or less, or it holds up a shield with ShieldBreaker on.
     */
    public static boolean facePlacing(boolean facePlace, float health, float faceHealth, float armorPercent,
                                      float armorThreshold, boolean shielding, boolean shieldBreaker) {
        return facePlace && (health <= faceHealth || armorPercent <= armorThreshold || shielding && shieldBreaker);
    }

    /** An armor piece's durability in whole percent; an empty slot or an unbreakable piece is 100. */
    public static float armorPercent(boolean damageable, int maxDamage, int damage) {
        if (!damageable) return 100f;
        float remaining = ((float) maxDamage - (float) damage) / maxDamage;
        return 100 - (int) ((1f - remaining) * 100f);
    }

    /** The lowest armorPercent among the target's four armor slots. */
    public static float lowestArmorPercent(LivingEntity entity) {
        float lowest = 100f;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) continue;
            ItemStack stack = entity.getItemBySlot(slot);
            lowest = Math.min(lowest, armorPercent(stack.isDamageableItem(), stack.getMaxDamage(), stack.getDamageValue()));
        }
        return lowest;
    }

    /** DamageSync: a crystal under MinDamage (a faceplace) goes at most once every 500 ms, whatever the target's state. */
    public static boolean synced(boolean damageSync, float damage, float minDamage) {
        return damageSync && damage < minDamage;
    }

    /**
     * How worn down a target is, in steps: 0 at 20 health or more, then 0.15 under 20, 0.35 under 15, 0.6 under 10
     * and 1 under 5. Health counts absorption; armor counts as that much of 20 health (50% is 10), the lower of the two.
     */
    public static float wear(float health, float armorPercent) {
        float effective = Math.min(health, 20f * armorPercent / 100f);
        if (effective >= 20f) return 0f;
        if (effective >= 15f) return 0.15f;
        if (effective >= 10f) return 0.35f;
        if (effective >= 5f) return 0.6f;
        return 1f;
    }

    /** DamageSync places per second: SYNC_SPEED on a fresh target, up to fullSpeed as its wear reaches 1. */
    public static double syncSpeed(double fullSpeed, float wear) {
        if (fullSpeed <= SYNC_SPEED) return fullSpeed;
        return SYNC_SPEED + (fullSpeed - SYNC_SPEED) * Math.clamp(wear, 0f, 1f);
    }

    /**
     * Mio's DamageMode: this crystal is refused. Your death comes first (a kill of a target without a totem is worth it
     * while you hold one of your own); a kill passes everything else; then {@code ratio} (0 turns it off, as for hits);
     * a target-killing crystal then ignores the rest; else it needs {@code required} and MaxSelf. {@code kills}: it kills
     * a target with no totem. Healths count absorption.
     */
    public static boolean refused(float damage, float self, float targetHealth, float required, float maxSelf,
                                  boolean antiSuicide, float ownHealth, boolean kills, boolean ownTotem, float ratio) {
        if (self >= ownHealth && antiSuicide && !(kills && ownTotem)) return true;
        if (kills) return false;
        if (self > 0f && damage / self < ratio) return true;
        return damage < targetHealth && (damage < required || self > maxSelf);
    }

    /**
     * Mio's sticky spot: a new spot replaces a last spot that still qualifies ({@code held} is the damage it deals now,
     * null when it no longer does) only by beating that damage rounded. The last spot itself always stays in the race.
     */
    public static boolean beatsHeld(Float held, boolean isHeldSpot, float damage) {
        return held == null || isHeldSpot || Math.round(held) < damage;
    }

    /**
     * Speed pacing: each tick adds perSecond / 20 to the credit, which carries at most one waiting action over; an
     * action needs a credit of 1 and spends it. 15/s acts on 15 of every 20 ticks.
     */
    public static double accrue(double credit, double perSecond) {
        return Math.min(credit, 1.0) + Math.max(0.0, perSecond) / 20.0;
    }

    /**
     * PlaceDelay and BreakDelay: {@code delayMs} has passed since {@code lastMs}. 10 ms of slack so a tick that comes a
     * little early still counts: 100 ms acts every second tick, not every third.
     */
    public static boolean elapsed(long now, long lastMs, double delayMs) {
        return delayMs <= 0.0 || now - lastMs >= delayMs - ELAPSED_SLACK_MS;
    }

    private static final double ELAPSED_SLACK_MS = 10.0;

    /** A delay in ms as actions per second: at most one a tick, so 0 to 50 ms all mean 20/s. */
    public static double perSecond(double delayMs) {
        return delayMs <= 50.0 ? 20.0 : 1000.0 / delayMs;
    }

    public static boolean ready(double credit) {
        // The tolerance absorbs rounding in sums such as ten 0.1 steps (0.9999999999999999).
        return credit >= 1.0 - 1e-9;
    }

    /** MineIgnore: Speedmine's break goes out within the ping plus two ticks. */
    public static boolean mineIgnored(int ticksLeft, int latencyMs) {
        return ticksLeft <= (int) Math.ceil(latencyMs / 50.0) + 2;
    }

    /**
     * Whether a crystal still on its way to {@code dx, dy, dz} blocks away (base to base) fills the room a crystal on this
     * base needs: the crystal is 2 wide and 2 tall, so every base within one block on each axis is taken.
     */
    public static boolean roomTaken(int dx, int dy, int dz) {
        return Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && Math.abs(dz) <= 1;
    }
}
