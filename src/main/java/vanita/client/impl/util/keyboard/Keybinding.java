package vanita.client.impl.util.keyboard;

import java.util.Locale;

/**
 * Immutable module bind, serialized as one int:
 * -1 = none, >= 0 = GLFW key code, <= -2 = mouse button (button = -code - 2).
 */
public final class Keybinding {

    public static final int NONE_CODE = -1;

    private static final Keybinding NONE = new Keybinding(NONE_CODE);

    private final int code;

    private Keybinding(int code) {
        this.code = code;
    }

    public static Keybinding none() {
        return NONE;
    }

    public static Keybinding ofCode(int code) {
        return code == NONE_CODE ? NONE : new Keybinding(code);
    }

    public static Keybinding ofKey(int glfwKey) {
        return glfwKey < 0 ? NONE : new Keybinding(glfwKey);
    }

    public static Keybinding ofMouse(int button) {
        return button < 0 ? NONE : new Keybinding(-button - 2);
    }

    public int code() {
        return code;
    }

    public boolean isNone() {
        return code == NONE_CODE;
    }

    public boolean isMouse() {
        return code <= -2;
    }

    public int mouseButton() {
        if (!isMouse()) throw new IllegalStateException("Not a mouse bind: " + code);
        return -code - 2;
    }

    public String displayName() {
        if (isNone()) return "NONE";
        if (isMouse()) return "MOUSE " + (mouseButton() + 1);
        String name = KeyCodes.name(code);
        return name != null ? name.toUpperCase(Locale.ROOT) : "KEY " + code;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Keybinding other && other.code == code;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(code);
    }

    @Override
    public String toString() {
        return "Keybinding[" + code + "]";
    }
}
