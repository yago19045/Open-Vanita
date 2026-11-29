package vanita.client.impl.util.render.shader;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vanita.client.impl.util.render.shader.ShaderTarget.*;

class TargetRulesTest {

    private static final double GLOBAL_SQ = 10 * 10;
    private static final double CRYSTAL_SQ = 60 * 60;
    private static final double ITEM_SQ = 30 * 30;

    private static TargetRules rules(boolean dead, ShaderTarget... enabled) {
        Set<ShaderTarget> set = EnumSet.noneOf(ShaderTarget.class);
        set.addAll(List.of(enabled));
        return new TargetRules(set, GLOBAL_SQ, CRYSTAL_SQ, ITEM_SQ, dead);
    }

    @Test
    void globalRangeIncludesTheExactLimit() {
        TargetRules rules = rules(false, PLAYER, PEARL);
        assertTrue(rules.accepts(PLAYER, GLOBAL_SQ, false));
        assertFalse(rules.accepts(PLAYER, GLOBAL_SQ + 0.0001, false));
        assertTrue(rules.accepts(PEARL, GLOBAL_SQ, false));
    }

    @Test
    void crystalsUseTheirOwnRange() {
        TargetRules rules = rules(false, CRYSTAL, PLAYER);
        assertTrue(rules.accepts(CRYSTAL, CRYSTAL_SQ, false));
        assertFalse(rules.accepts(CRYSTAL, CRYSTAL_SQ + 0.5, false));
        assertFalse(rules.accepts(PLAYER, CRYSTAL_SQ, false));
    }

    @Test
    void itemsUseTheirOwnRange() {
        TargetRules rules = rules(false, ITEM);
        assertTrue(rules.accepts(ITEM, ITEM_SQ, false));
        assertFalse(rules.accepts(ITEM, ITEM_SQ + 1, false));
    }

    @Test
    void disabledTargetIsRejected() {
        TargetRules rules = rules(false, PLAYER);
        assertFalse(rules.accepts(ANIMAL, 1, false));
        assertFalse(rules.accepts(CRYSTAL, 1, false));
    }

    @Test
    void dyingNeedsDead() {
        assertFalse(rules(false, PLAYER).accepts(PLAYER, 1, true));
        assertTrue(rules(true, PLAYER).accepts(PLAYER, 1, true));
        assertTrue(rules(false, PLAYER).accepts(PLAYER, 1, false));
    }

    @Test
    void emptySetAcceptsNothing() {
        TargetRules rules = new TargetRules(Set.of(), GLOBAL_SQ, CRYSTAL_SQ, ITEM_SQ, true);
        for (ShaderTarget target : ShaderTarget.values()) {
            assertFalse(rules.accepts(target, 0, false));
        }
    }

    @Test
    void rulesKeepTheirOwnCopyOfTheSet() {
        Set<ShaderTarget> set = EnumSet.of(PLAYER);
        TargetRules rules = new TargetRules(set, GLOBAL_SQ, CRYSTAL_SQ, ITEM_SQ, false);
        set.clear();
        assertTrue(rules.accepts(PLAYER, 1, false));
    }
}
