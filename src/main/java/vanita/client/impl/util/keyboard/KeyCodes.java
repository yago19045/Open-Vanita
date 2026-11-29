package vanita.client.impl.util.keyboard;

import java.util.HashMap;
import java.util.Map;

/**
 * GLFW key codes, the format binds are stored in (shared with the 1.21.11 branch), against the SDL scancodes that
 * 26.3 delivers (InputConstants.KEY_*), and GLFW mouse buttons (0 left, 1 right, 2 middle) against SDL ones
 * (1 left, 2 middle, 3 right, then 4 and up). The SDL values are SDL3's SDL_scancode.h, which InputConstants only
 * partly names: numpad . is SDL_SCANCODE_KP_PERIOD (99, not KP_DECIMAL 220), numpad / and - are 84 and 86, MENU is
 * APPLICATION (101) and WORLD_2 (the ISO key next to left shift, as GLFW names it on Windows) is NONUSBACKSLASH
 * (100). F25 and WORLD_1 have no SDL scancode of their own.
 */
public final class KeyCodes {

    private static final Map<Integer, Integer> TO_SDL = new HashMap<>();
    private static final Map<Integer, Integer> TO_GLFW = new HashMap<>();
    private static final Map<Integer, String> NAMES = new HashMap<>();

    static {
        key(32, 44, "SPACE");
        key(39, 52, "APOSTROPHE");
        key(44, 54, "COMMA");
        key(45, 45, "MINUS");
        key(46, 55, "PERIOD");
        key(47, 56, "SLASH");
        key(48, 39, "0");
        key(49, 30, "1");
        key(50, 31, "2");
        key(51, 32, "3");
        key(52, 33, "4");
        key(53, 34, "5");
        key(54, 35, "6");
        key(55, 36, "7");
        key(56, 37, "8");
        key(57, 38, "9");
        key(59, 51, "SEMICOLON");
        key(61, 46, "EQUALS");
        key(65, 4, "A");
        key(66, 5, "B");
        key(67, 6, "C");
        key(68, 7, "D");
        key(69, 8, "E");
        key(70, 9, "F");
        key(71, 10, "G");
        key(72, 11, "H");
        key(73, 12, "I");
        key(74, 13, "J");
        key(75, 14, "K");
        key(76, 15, "L");
        key(77, 16, "M");
        key(78, 17, "N");
        key(79, 18, "O");
        key(80, 19, "P");
        key(81, 20, "Q");
        key(82, 21, "R");
        key(83, 22, "S");
        key(84, 23, "T");
        key(85, 24, "U");
        key(86, 25, "V");
        key(87, 26, "W");
        key(88, 27, "X");
        key(89, 28, "Y");
        key(90, 29, "Z");
        key(91, 47, "LBRACKET");
        key(92, 49, "BACKSLASH");
        key(93, 48, "RBRACKET");
        key(96, 53, "GRAVE");
        key(162, 100, "WORLD2");
        key(256, 41, "ESCAPE");
        key(257, 40, "RETURN");
        key(258, 43, "TAB");
        key(259, 42, "BACKSPACE");
        key(260, 73, "INSERT");
        key(261, 76, "DELETE");
        key(262, 79, "RIGHT");
        key(263, 80, "LEFT");
        key(264, 81, "DOWN");
        key(265, 82, "UP");
        key(266, 75, "PAGEUP");
        key(267, 78, "PAGEDOWN");
        key(268, 74, "HOME");
        key(269, 77, "END");
        key(280, 57, "CAPSLOCK");
        key(281, 71, "SCROLLLOCK");
        key(282, 83, "NUMLOCK");
        key(283, 70, "PRINTSCREEN");
        key(284, 72, "PAUSE");
        key(290, 58, "F1");
        key(291, 59, "F2");
        key(292, 60, "F3");
        key(293, 61, "F4");
        key(294, 62, "F5");
        key(295, 63, "F6");
        key(296, 64, "F7");
        key(297, 65, "F8");
        key(298, 66, "F9");
        key(299, 67, "F10");
        key(300, 68, "F11");
        key(301, 69, "F12");
        key(302, 104, "F13");
        key(303, 105, "F14");
        key(304, 106, "F15");
        key(305, 107, "F16");
        key(306, 108, "F17");
        key(307, 109, "F18");
        key(308, 110, "F19");
        key(309, 111, "F20");
        key(310, 112, "F21");
        key(311, 113, "F22");
        key(312, 114, "F23");
        key(313, 115, "F24");
        key(320, 98, "NUMPAD0");
        key(321, 89, "NUMPAD1");
        key(322, 90, "NUMPAD2");
        key(323, 91, "NUMPAD3");
        key(324, 92, "NUMPAD4");
        key(325, 93, "NUMPAD5");
        key(326, 94, "NUMPAD6");
        key(327, 95, "NUMPAD7");
        key(328, 96, "NUMPAD8");
        key(329, 97, "NUMPAD9");
        key(330, 99, "NUMPADCOMMA");
        key(331, 84, "DIVIDE");
        key(332, 85, "MULTIPLY");
        key(333, 86, "SUBTRACT");
        key(334, 87, "ADD");
        key(335, 88, "NUMPADENTER");
        key(336, 103, "NUMPADEQUALS");
        key(340, 225, "LSHIFT");
        key(341, 224, "LCONTROL");
        key(342, 226, "LALT");
        key(343, 227, "LSUPER");
        key(344, 229, "RSHIFT");
        key(345, 228, "RCONTROL");
        key(346, 230, "RALT");
        key(347, 231, "RSUPER");
        key(348, 101, "MENU");
    }

    private KeyCodes() {
    }

    private static void key(int glfw, int sdl, String name) {
        TO_SDL.put(glfw, sdl);
        TO_GLFW.put(sdl, glfw);
        NAMES.put(glfw, name);
    }

    /** The SDL scancode of a GLFW key, or -1. */
    public static int toSdl(int glfwKey) {
        return TO_SDL.getOrDefault(glfwKey, -1);
    }

    /** The GLFW key of an SDL scancode, or -1. */
    public static int toGlfw(int sdlKey) {
        return TO_GLFW.getOrDefault(sdlKey, -1);
    }

    /** The key's name as GLFW spells its constant ("A", "RSHIFT"), or null. */
    public static String name(int glfwKey) {
        return NAMES.get(glfwKey);
    }

    public static int mouseToSdl(int glfwButton) {
        if (glfwButton < 0) return -1;
        return switch (glfwButton) {
            case 0 -> 1;
            case 1 -> 3;
            case 2 -> 2;
            default -> glfwButton + 1;
        };
    }

    public static int mouseToGlfw(int sdlButton) {
        if (sdlButton < 1) return -1;
        return switch (sdlButton) {
            case 1 -> 0;
            case 3 -> 1;
            case 2 -> 2;
            default -> sdlButton - 1;
        };
    }
}
