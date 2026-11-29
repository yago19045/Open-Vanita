package vanita.client.impl.util.combat;

/** AutoTotem's pure rules: the item the offhand wants, and vanilla's fall and elytra crash damage. */
public final class TotemRules {
    /** The offhand items; the names show in AutoTotem's Mode setting. */
    public enum Kind { Totem, Crystal, Gapple }

    private TotemRules() {}

    /**
     * The item the offhand wants: a totem in danger, a gapple while GappleBind holds, otherwise the Mode item. A
     * missing item falls back to a totem; with no totem left, danger falls back to the Mode item (out of totems the
     * offhand still places crystals); null (leave the offhand alone) when none of them is there. The {@code has*}
     * flags count the offhand too.
     */
    public static Kind pick(boolean danger, boolean gappleBind, Kind mode, boolean hasTotem, boolean hasCrystal, boolean hasGapple) {
        Kind wanted = danger ? Kind.Totem : gappleBind ? Kind.Gapple : mode;
        boolean has = switch (wanted) {
            case Totem -> hasTotem;
            case Crystal -> hasCrystal;
            case Gapple -> hasGapple;
        };
        if (has) return wanted;
        if (hasTotem) return Kind.Totem;
        if (wanted == Kind.Totem && mode != Kind.Totem && (mode == Kind.Crystal ? hasCrystal : hasGapple)) return mode;
        return null;
    }

    /** LivingEntity.calculateFallDamage: floor((distance + 1e-6 - safe) * multiplier), never under 0. */
    public static float fallDamage(double distance, double safeDistance, double multiplier) {
        return (float) Math.max(0.0, Math.floor((distance + 1.0E-6 - safeDistance) * multiplier));
    }

    /** LivingEntity.handleFallFlyingCollisions for a full stop: speed * 10 - 3, never under 0. */
    public static float wallDamage(double horizontalSpeed) {
        return (float) Math.max(0.0, horizontalSpeed * 10.0 - 3.0);
    }

    /**
     * Health counts as danger at or under SafeHealth. Absorption does not count: a pop leaves you at 1-2 health with
     * 8 absorption, and counting it took the totem out at 2 real health (one pop, then dead).
     */
    public static boolean lowHealth(float health, float safeHealth) {
        return health <= safeHealth;
    }

    /**
     * The server undoes an offhand click while you use an item (fight logs: 18 of 22 totem clicks made while eating
     * came back as the old offhand), so a totem click stops the use first. Other items wait for the use to end.
     */
    public static boolean stopUseFirst(Kind wanted, boolean using) {
        return wanted == Kind.Totem && using;
    }

    /** The damage kills: at or over health plus absorption. */
    public static boolean lethal(float damage, float health) {
        return damage >= health;
    }
}
