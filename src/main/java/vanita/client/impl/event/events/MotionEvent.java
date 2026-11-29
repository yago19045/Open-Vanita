package vanita.client.impl.event.events;

import vanita.client.impl.event.Event;

/**
 * LocalPlayer.sendPosition: Pre right before this tick's movement packet is built (an AimArbiter request made now still
 * turns it), Post once it is out.
 */
public final class MotionEvent implements Event {
    public enum Phase { Pre, Post }

    public static final MotionEvent PRE = new MotionEvent(Phase.Pre);
    public static final MotionEvent POST = new MotionEvent(Phase.Post);

    private final Phase phase;

    private MotionEvent(Phase phase) {
        this.phase = phase;
    }

    public Phase phase() {
        return phase;
    }

    public boolean pre() {
        return phase == Phase.Pre;
    }
}
