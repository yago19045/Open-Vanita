package vanita.client.impl.modules.categories.combat;

/** Hachimi's MainHand decisions, apart from the game so they can be tested. */
final class MainHandRules {
    enum Want { TOTEM, GAPPLE, CRAPPLE, CHORUS }

    /**
     * One tick's state: {@code onSlot} is the totem slot selected, {@code toolGap} use held on a pickaxe or sword
     * with its Gap setting, {@code interactTarget} use would open the block you look at, {@code gapMode} a gapple was
     * put in the slot and is still there to give back.
     */
    record Input(boolean danger, boolean totem, boolean chorus, boolean useDown, boolean totemGap, boolean always,
                 boolean onSlot, boolean toolGap, boolean mainIsTotem, boolean interactTarget, boolean gapMode) {}

    /**
     * {@code want} is what the slot should hold, null to keep the last one; {@code selectSlot} select the totem slot,
     * {@code selectGap} select a hotbar gapple, {@code switchBack} select the slot you had before.
     */
    record Step(Want want, boolean selectSlot, boolean selectGap, boolean switchBack, boolean gapMode) {}

    private MainHandRules() {}

    static Step decide(Input in) {
        Want want = null;
        boolean selectSlot = false;
        boolean selectGap = false;
        boolean switchBack = false;
        boolean gapMode = in.gapMode();
        if (in.danger() && in.totem() && !in.chorus()) {
            want = Want.TOTEM;
            selectSlot = true;
        }
        if (in.chorus()) {
            want = Want.CHORUS;
            selectSlot = true;
        } else if (!in.useDown() || !in.totemGap() || !in.totem() || !in.onSlot() || (in.danger() && !in.always())) {
            if (!in.danger()) {
                if (gapMode) {
                    gapMode = false;
                    want = Want.TOTEM;
                }
                if (!in.useDown() || !in.toolGap()) {
                    if (!in.useDown() || (in.totem() && in.mainIsTotem())) {
                        want = Want.TOTEM;
                        switchBack = true;
                    }
                } else {
                    selectGap = true;
                }
            }
        } else if (!in.interactTarget()) {
            want = Want.GAPPLE;
            gapMode = true;
        }
        return new Step(want, selectSlot, selectGap, switchBack, gapMode);
    }

    /** GapSwitch, one tick: SELECT a hotbar golden apple, KEEP it selected, RETURN to the totem slot, or NONE. */
    enum GapSwitch { NONE, SELECT, KEEP, RETURN }

    /**
     * GapSwitch: holding use on the totem slot selects a hotbar golden apple (Always: even in danger), and letting go,
     * or the apple running out, selects the totem slot again. {@code switched} the apple is selected by GapSwitch.
     */
    static GapSwitch gapSwitch(boolean enabled, boolean useDown, boolean onSlot, boolean switched, boolean mainIsGap,
                               boolean hotbarGap, boolean danger, boolean always, boolean interactTarget) {
        boolean allowed = enabled && useDown && (!danger || always);
        if (switched) return allowed && mainIsGap ? GapSwitch.KEEP : GapSwitch.RETURN;
        return allowed && onSlot && hotbarGap && !interactTarget ? GapSwitch.SELECT : GapSwitch.NONE;
    }

    /** Crapple: a golden apple while you have Absorption or no enchanted one; else the enchanted one. */
    static Want gapple(boolean crapple, boolean hasGolden, boolean hasEnchanted, boolean absorption) {
        return crapple && hasGolden && (absorption || !hasEnchanted) ? Want.CRAPPLE : Want.GAPPLE;
    }

    /**
     * Health plus absorption at or under {@code health}; with Lethal, a crystal would bring it there; with Fall, the
     * fall would kill.
     */
    static boolean danger(float hp, float health, boolean lethal, float crystalDamage, boolean fallKills, boolean fall) {
        return hp <= health || (lethal && hp - crystalDamage <= health) || (fall && fallKills);
    }

    /**
     * The inventory slot to take the item from: the main inventory only (9 to 35, the last first). The SWAP click puts
     * the slot's old item where the new one was, so a hotbar source would leave a totem or a gapple in another
     * hotbar slot each time the slot changes item. -1 for none.
     */
    static int source(boolean[] holds, int hotbarSize) {
        for (int i = holds.length - 1; i >= hotbarSize; i--) {
            if (holds[i]) return i;
        }
        return -1;
    }
}
