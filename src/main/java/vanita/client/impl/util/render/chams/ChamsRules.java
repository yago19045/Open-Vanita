package vanita.client.impl.util.render.chams;

import java.util.Map;
import java.util.Set;

/**
 * Which targets are drawn and how opaque, from the module settings. Pure: no Minecraft.
 *
 * @param rangeSq    squared range per target; SELF has none
 * @param fadeRadius share of the range, in percent, drawn at full opacity when fading
 */
public record ChamsRules(Set<ChamsTarget> enabled, Map<ChamsTarget, Double> rangeSq, boolean fade, double fadeRadius) {

    public ChamsRules {
        enabled = Set.copyOf(enabled);
        rangeSq = Map.copyOf(rangeSq);
    }

    /** Enabled and in range; the exact range limit is inside. */
    public boolean accepts(ChamsTarget target, double distanceSq) {
        if (target == null || !enabled.contains(target)) return false;
        if (target == ChamsTarget.SELF) return true;
        Double limit = rangeSq.get(target);
        return limit != null && distanceSq <= limit;
    }

    /** Culling: an enabled target past its range is not drawn at all. SELF has no range and is never culled. */
    public boolean culls(ChamsTarget target, double distanceSq) {
        if (target == null || target == ChamsTarget.SELF || !enabled.contains(target)) return false;
        Double limit = rangeSq.get(target);
        return limit != null && distanceSq > limit;
    }

    /**
     * 0 when the target is not drawn, otherwise the opacity factor in (0, 1]: 1 up to
     * {@code range * fadeRadius / 100}, then linear down to 0 at the range.
     */
    public float fade(ChamsTarget target, double distanceSq) {
        if (!accepts(target, distanceSq)) return 0f;
        if (!fade || target == ChamsTarget.SELF) return 1f;
        double range = Math.sqrt(rangeSq.get(target));
        double distance = Math.sqrt(distanceSq);
        double start = range * fadeRadius / 100.0;
        if (distance <= start) return 1f;
        return (float) Math.clamp((range - distance) / (range - start), 0.0, 1.0);
    }
}
