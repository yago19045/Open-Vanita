package vanita.client.impl.util.player;

/** Replenish's pure rules: which hotbar stack needs a top-up and which inventory stack fills it. */
public final class ReplenishRules {
    private ReplenishRules() {}

    /** A stackable, non-empty stack of {@code count} out of {@code max} is under {@code percent} of its max size. */
    public static boolean needs(int count, int max, int percent) {
        return max > 1 && count > 0 && count * 100 < max * percent;
    }

    /** The index of the largest count above 0; the first wins a tie. -1 when every count is 0 or there is none. */
    public static int source(int[] counts) {
        int best = -1;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0 && (best < 0 || counts[i] > counts[best])) best = i;
        }
        return best;
    }
}
