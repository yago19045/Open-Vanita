package vanita.client.impl.event.events;

import vanita.client.impl.event.CancellableEvent;

/**
 * Raw mouse button input for the game window, posted with or without a screen open.
 * button is the GLFW button (0 left, 1 right, 2 middle), converted from 26.3's SDL button at the boundary (see
 * KeyCodes); action is InputConstants.PRESS or RELEASE. Cancelling skips vanilla handling.
 */
public final class MouseInputEvent extends CancellableEvent {
    private final int button;
    private final int action;
    private final int modifiers;

    public MouseInputEvent(int button, int action, int modifiers) {
        this.button = button;
        this.action = action;
        this.modifiers = modifiers;
    }

    public int button() {
        return button;
    }

    public int action() {
        return action;
    }

    public int modifiers() {
        return modifiers;
    }
}
