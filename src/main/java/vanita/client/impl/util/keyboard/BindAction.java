package vanita.client.impl.util.keyboard;

public enum BindAction {
    NONE,
    TOGGLE,
    ENABLE,
    DISABLE;

    /**
     * What a module bind does for one press or release. Key repeats must be filtered out by the caller.
     * Presses are ignored while a screen is open; a release still ends Hold and Reverse there, so the module never
     * sticks on (Hold) or off (Reverse).
     */
    public static BindAction decide(int moduleBind, BindMode mode, boolean enabled,
                                    int code, boolean pressed, boolean screenOpen) {
        if (moduleBind == Keybinding.NONE_CODE || moduleBind != code) return NONE;
        if (pressed) {
            if (screenOpen) return NONE;
            return switch (mode) {
                case Toggle -> TOGGLE;
                case Hold -> enabled ? NONE : ENABLE;
                case Reverse -> enabled ? DISABLE : NONE;
            };
        }
        return switch (mode) {
            case Toggle -> NONE;
            case Hold -> enabled ? DISABLE : NONE;
            case Reverse -> enabled ? NONE : ENABLE;
        };
    }
}
