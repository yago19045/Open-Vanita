package vanita.client.impl.util.keyboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BindActionTest {

    private static final int KEY_R = 82;
    private static final int KEY_F = 70;
    private static final int MOUSE_4 = Keybinding.ofMouse(3).code();

    private static BindAction press(int bind, BindMode mode, boolean enabled, int code, boolean screenOpen) {
        return BindAction.decide(bind, mode, enabled, code, true, screenOpen);
    }

    private static BindAction release(int bind, BindMode mode, boolean enabled, int code, boolean screenOpen) {
        return BindAction.decide(bind, mode, enabled, code, false, screenOpen);
    }

    @Test
    void noBindNeverActs() {
        assertEquals(BindAction.NONE, press(-1, BindMode.Toggle, false, -1, false));
        assertEquals(BindAction.NONE, release(-1, BindMode.Hold, true, -1, false));
    }

    @Test
    void otherCodeNeverActs() {
        assertEquals(BindAction.NONE, press(KEY_R, BindMode.Toggle, false, KEY_F, false));
        assertEquals(BindAction.NONE, release(KEY_R, BindMode.Hold, true, KEY_F, false));
    }

    @Test
    void togglePressWithoutScreenToggles() {
        assertEquals(BindAction.TOGGLE, press(KEY_R, BindMode.Toggle, false, KEY_R, false));
        assertEquals(BindAction.TOGGLE, press(KEY_R, BindMode.Toggle, true, KEY_R, false));
    }

    @Test
    void togglePressWithScreenOpenDoesNothing() {
        assertEquals(BindAction.NONE, press(KEY_R, BindMode.Toggle, false, KEY_R, true));
    }

    @Test
    void toggleReleaseDoesNothing() {
        assertEquals(BindAction.NONE, release(KEY_R, BindMode.Toggle, true, KEY_R, false));
    }

    @Test
    void holdPressEnablesWhenDisabled() {
        assertEquals(BindAction.ENABLE, press(KEY_R, BindMode.Hold, false, KEY_R, false));
    }

    @Test
    void holdPressWhenAlreadyEnabledDoesNothing() {
        assertEquals(BindAction.NONE, press(KEY_R, BindMode.Hold, true, KEY_R, false));
    }

    @Test
    void holdPressWithScreenOpenDoesNothing() {
        assertEquals(BindAction.NONE, press(KEY_R, BindMode.Hold, false, KEY_R, true));
    }

    @Test
    void holdReleaseDisablesEvenWithScreenOpen() {
        assertEquals(BindAction.DISABLE, release(KEY_R, BindMode.Hold, true, KEY_R, false));
        assertEquals(BindAction.DISABLE, release(KEY_R, BindMode.Hold, true, KEY_R, true));
    }

    @Test
    void holdReleaseWhenDisabledDoesNothing() {
        assertEquals(BindAction.NONE, release(KEY_R, BindMode.Hold, false, KEY_R, false));
    }

    @Test
    void mouseBindsFollowTheSameRules() {
        assertEquals(BindAction.TOGGLE, press(MOUSE_4, BindMode.Toggle, false, MOUSE_4, false));
        assertEquals(BindAction.DISABLE, release(MOUSE_4, BindMode.Hold, true, MOUSE_4, true));
    }

    @Test
    void reversePressTurnsTheModuleOff() {
        assertEquals(BindAction.DISABLE, press(KEY_R, BindMode.Reverse, true, KEY_R, false));
        assertEquals(BindAction.NONE, press(KEY_R, BindMode.Reverse, false, KEY_R, false));
    }

    @Test
    void reverseIgnoresPressesOverAScreen() {
        assertEquals(BindAction.NONE, press(KEY_R, BindMode.Reverse, true, KEY_R, true));
    }

    @Test
    void reverseReleaseTurnsItBackOnEvenOverAScreen() {
        assertEquals(BindAction.ENABLE, release(KEY_R, BindMode.Reverse, false, KEY_R, false));
        assertEquals(BindAction.ENABLE, release(KEY_R, BindMode.Reverse, false, KEY_R, true));
        assertEquals(BindAction.NONE, release(KEY_R, BindMode.Reverse, true, KEY_R, false));
    }

    @Test
    void modesCycleToggleHoldReverse() {
        assertEquals(BindMode.Hold, BindMode.Toggle.next());
        assertEquals(BindMode.Reverse, BindMode.Hold.next());
        assertEquals(BindMode.Toggle, BindMode.Reverse.next());
    }
}
