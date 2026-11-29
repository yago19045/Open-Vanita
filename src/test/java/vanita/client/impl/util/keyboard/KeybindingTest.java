package vanita.client.impl.util.keyboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeybindingTest {

    @Test
    void noneHasCodeMinusOneAndName() {
        Keybinding none = Keybinding.none();

        assertEquals(-1, none.code());
        assertTrue(none.isNone());
        assertFalse(none.isMouse());
        assertEquals("NONE", none.displayName());
    }

    @Test
    void ofCodeMinusOneIsNone() {
        assertEquals(Keybinding.none(), Keybinding.ofCode(-1));
    }

    @Test
    void mouseButtonsAreEncodedBelowMinusOne() {
        Keybinding left = Keybinding.ofMouse(0);
        assertEquals(-2, left.code());
        assertTrue(left.isMouse());
        assertFalse(left.isNone());
        assertEquals(0, left.mouseButton());
        assertEquals("MOUSE 1", left.displayName());

        Keybinding side = Keybinding.ofMouse(4);
        assertEquals(-6, side.code());
        assertEquals(4, side.mouseButton());
        assertEquals("MOUSE 5", side.displayName());
    }

    @Test
    void codeRoundTrips() {
        for (int code : new int[]{-1, -2, -7, 32, 65, 344}) {
            assertEquals(code, Keybinding.ofCode(code).code());
        }
    }

    @Test
    void keysAreNotMouse() {
        Keybinding key = Keybinding.ofKey(65);

        assertEquals(65, key.code());
        assertFalse(key.isMouse());
        assertFalse(key.isNone());
        assertThrows(IllegalStateException.class, key::mouseButton);
    }

    @Test
    void negativeInputsMeanNone() {
        assertTrue(Keybinding.ofKey(-1).isNone());
        assertTrue(Keybinding.ofMouse(-1).isNone());
    }

    @Test
    void equalityIsByCode() {
        assertEquals(Keybinding.ofKey(65), Keybinding.ofCode(65));
        assertEquals(Keybinding.ofKey(65).hashCode(), Keybinding.ofCode(65).hashCode());
        assertEquals(Keybinding.ofMouse(3), Keybinding.ofCode(-5));
        assertNotEquals(Keybinding.ofKey(65), Keybinding.ofKey(66));
    }
}
