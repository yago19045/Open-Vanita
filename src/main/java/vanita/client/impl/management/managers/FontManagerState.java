package vanita.client.impl.management.managers;

import vanita.client.impl.util.font.FontConfig;

/** Pure reload policy, including suppression of repeated failed configurations. */
public final class FontManagerState {
    private FontManagerState() {
    }

    public enum Decision { KEEP, RELOAD, VANILLA }

    public static Decision decide(boolean enabled, FontConfig previous, FontConfig next,
                                  boolean lastReloadSucceeded) {
        if (!enabled) return Decision.VANILLA;
        if (previous == null || !previous.sameRaster(next)) return Decision.RELOAD;
        return lastReloadSucceeded ? Decision.KEEP : Decision.VANILLA;
    }
}
