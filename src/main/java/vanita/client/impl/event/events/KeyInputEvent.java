package vanita.client.impl.event.events;

import vanita.client.impl.event.CancellableEvent;

/**
 * Raw keyboard input for the game window, posted with or without a screen open.
 * key is the GLFW key code, converted from 26.3's SDL scancode at the boundary (see KeyCodes); action is
 * InputConstants.PRESS, RELEASE or REPEAT. Cancelling skips vanilla handling.
 */
public final class KeyInputEvent extends CancellableEvent {
    private final int key;
    private final int scancode;
    private final int action;
    private final int modifiers;

    public KeyInputEvent(int key, int scancode, int action, int modifiers) {
        this.key = key;
        this.scancode = scancode;
        this.action = action;
        this.modifiers = modifiers;
    }

    public int key() {
        return key;
    }

    public int scancode() {
        return scancode;
    }

    public int action() {
        return action;
    }

    public int modifiers() {
        return modifiers;
    }
}
