package vanita.client.impl.util.render.shader;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * The Shader's target settings, rebuilt only when one of them changes, so the per-entity check
 * is a set lookup and one comparison.
 */
public record TargetRules(Set<ShaderTarget> enabled, double rangeSq, double crystalRangeSq,
                          double itemRangeSq, boolean dead) {

    public TargetRules {
        EnumSet<ShaderTarget> copy = EnumSet.noneOf(ShaderTarget.class);
        copy.addAll(enabled);
        enabled = Collections.unmodifiableSet(copy);
    }

    /** {@code distanceSq}: camera to entity, squared. The limit itself is inside the range. */
    public boolean accepts(ShaderTarget target, double distanceSq, boolean dying) {
        if (!enabled.contains(target)) return false;
        if (dying && !dead) return false;
        double limit = switch (target) {
            case CRYSTAL -> crystalRangeSq;
            case ITEM -> itemRangeSq;
            default -> rangeSq;
        };
        return distanceSq <= limit;
    }
}
