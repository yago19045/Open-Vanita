package vanita.client.impl.util.world;

import vanita.client.impl.util.player.HotbarSwap.SwapMode;

import java.util.ArrayList;
import java.util.List;

/** The packets of a Speedmine break, in the order they go out while the tool is swapped in. */
public final class BreakSequence {

    public enum Step { ROTATE, SWING, STOP, ABORT, RESTOP, START, ABORT_FAR }

    private BreakSequence() {
    }

    /**
     * The swap a break uses. On pvp.fish a slot packet while mining gets the STOP turned down, even at full time, and a
     * swap through the inventory does not, so Silent goes that way, as Mio and Future do.
     */
    public static SwapMode swap(SwapMode mode) {
        return mode == SwapMode.Silent ? SwapMode.Alt : mode;
    }

    /**
     * {@link #swap(SwapMode)}, but while eating with the main hand and the tool in the hotbar, Silent and Alt swap
     * through the hotbar: the server leaves an inventory swap undone then (the pickaxe went back to its slot and the
     * STOP went out with the food, 19 of 19 times). The slot packet stops the eat; MultiTask starts it over.
     */
    public static SwapMode swap(SwapMode mode, boolean eatingHotbarTool) {
        if (eatingHotbarTool && (mode == SwapMode.Silent || mode == SwapMode.Alt)) return SwapMode.Silent;
        return swap(mode);
    }

    /**
     * {@link #swap(SwapMode, boolean)}, but with Speedmine's EatSwap on Instant the tool goes in through the inventory
     * and back within the break's tick: Future's way, which kept 15 of 19 eats going in fightlog 17-27-43 (an eat every
     * 35.6 ticks against 47.8 with the slot packet a tick early). Swap None stays None.
     */
    public static SwapMode swap(SwapMode mode, boolean eatingHotbarTool, boolean instantEat) {
        if (eatingHotbarTool && instantEat && mode != SwapMode.None) return SwapMode.Alt;
        return swap(mode, eatingHotbarTool);
    }

    /**
     * Eating, the tool goes in by slot packet, and the server counts its Efficiency only from its next tick with the
     * tool in hand: a slot packet and the STOP in one tick are judged at about a quarter of the speed and the block
     * stays. So the tool goes in a tick first and the break follows while it is still held. True when this tick only
     * swaps; {@code toolHeld} is Speedmine's own hold of the tool from the tick before.
     */
    public static boolean swapFirst(SwapMode mode, boolean eatingHotbarTool, boolean toolHeld) {
        return eatingHotbarTool && mode == SwapMode.Silent && !toolHeld;
    }

    /**
     * @param rotate the break carries its own rotation (Rotate Packet)
     * @param grim   an ABORT far above the block follows the STOP
     * @param grimV3 a swing before the STOP: Grim's FastBreak takes the break speed from the item held at the START
     *               and at each swing or move after it, so a silent swap only at the STOP is judged with the item it
     *               replaced, and the STOP is turned down as too fast
     * @param wave   Mio's and Future's break: after the STOP come ABORT, STOP, START, ABORT, with a swing before them
     */
    public static List<Step> of(boolean rotate, boolean grim, boolean grimV3, boolean wave) {
        List<Step> steps = new ArrayList<>();
        if (rotate) steps.add(Step.ROTATE);
        if (grimV3 || wave) steps.add(Step.SWING);
        steps.add(Step.STOP);
        if (wave) steps.addAll(List.of(Step.ABORT, Step.RESTOP, Step.START, Step.ABORT));
        if (grim) steps.add(Step.ABORT_FAR);
        steps.add(Step.SWING);
        return steps;
    }
}
