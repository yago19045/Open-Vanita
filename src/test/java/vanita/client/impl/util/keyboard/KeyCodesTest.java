package vanita.client.impl.util.keyboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KeyCodesTest {

    @Test
    void knownKeysMapToTheirSdlScancodes() {
        assertEquals(4, KeyCodes.toSdl(65));     // A
        assertEquals(39, KeyCodes.toSdl(48));    // 0
        assertEquals(41, KeyCodes.toSdl(256));   // ESCAPE
        assertEquals(58, KeyCodes.toSdl(290));   // F1
        assertEquals(229, KeyCodes.toSdl(344));  // RSHIFT
        assertEquals(44, KeyCodes.toSdl(32));    // SPACE
        assertEquals(99, KeyCodes.toSdl(330));   // KP_DECIMAL: SDL_SCANCODE_KP_PERIOD
        assertEquals(84, KeyCodes.toSdl(331));   // KP_DIVIDE
        assertEquals(86, KeyCodes.toSdl(333));   // KP_SUBTRACT
        assertEquals(101, KeyCodes.toSdl(348));  // MENU: SDL_SCANCODE_APPLICATION
        assertEquals(100, KeyCodes.toSdl(162));  // WORLD_2 (Windows ISO key): SDL_SCANCODE_NONUSBACKSLASH
    }

    @Test
    void everyKeyRoundTrips() {
        for (int glfw = 0; glfw <= 348; glfw++) {
            int sdl = KeyCodes.toSdl(glfw);
            if (sdl >= 0) assertEquals(glfw, KeyCodes.toGlfw(sdl), "glfw " + glfw);
        }
        assertEquals(65, KeyCodes.toGlfw(4));
        assertEquals(344, KeyCodes.toGlfw(229));
    }

    @Test
    void unknownCodesAreMinusOne() {
        assertEquals(-1, KeyCodes.toSdl(-1));
        assertEquals(-1, KeyCodes.toSdl(314));   // F25, gone in SDL
        assertEquals(-1, KeyCodes.toGlfw(220));  // SDL_SCANCODE_KP_DECIMAL, not the numpad . key
        assertEquals(-1, KeyCodes.toSdl(100000));
        assertEquals(-1, KeyCodes.toGlfw(-1));
        assertEquals(-1, KeyCodes.toGlfw(0));
    }

    @Test
    void namesComeFromTheTable() {
        assertEquals("A", KeyCodes.name(65));
        assertEquals("RSHIFT", KeyCodes.name(344));
        assertNull(KeyCodes.name(-1));
    }

    @Test
    void mouseButtonsSwapRightAndMiddle() {
        assertEquals(1, KeyCodes.mouseToSdl(0)); // left
        assertEquals(3, KeyCodes.mouseToSdl(1)); // right
        assertEquals(2, KeyCodes.mouseToSdl(2)); // middle
        assertEquals(4, KeyCodes.mouseToSdl(3));
        assertEquals(8, KeyCodes.mouseToSdl(7));
        for (int b = 0; b <= 7; b++) assertEquals(b, KeyCodes.mouseToGlfw(KeyCodes.mouseToSdl(b)));
        assertEquals(-1, KeyCodes.mouseToSdl(-1));
        assertEquals(-1, KeyCodes.mouseToGlfw(0));
    }

    @Test
    void keybindingNamesNoLongerNeedGlfw() {
        assertEquals("A", Keybinding.ofKey(65).displayName());
        assertEquals("KEY 314", Keybinding.ofKey(314).displayName());
        assertEquals("MOUSE 4", Keybinding.ofMouse(3).displayName());
        assertEquals("NONE", Keybinding.none().displayName());
    }
}
