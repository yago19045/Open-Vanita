package vanita.client.impl.util.player;

/** The mace's numbers, without the game. */
public final class MaceMath {
    private MaceMath() {}

    /** A smash's damage for a fall of {@code fall} blocks, with Density at {@code density}. */
    public static float smashDamage(float fall, int density) {
        int blocks = (int) Math.floor(Math.max(0f, fall));
        float bonus = blocks <= 3 ? 4f * blocks : blocks <= 8 ? 12f + 2f * (blocks - 3f) : 22f + blocks - 8f;
        float damage = 6f + bonus;
        return density > 0 ? damage + 0.5f * density * blocks : damage;
    }
}
