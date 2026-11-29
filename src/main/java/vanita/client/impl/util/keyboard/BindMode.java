package vanita.client.impl.util.keyboard;

/** How a module's bind drives it. */
public enum BindMode {
    /** Each press turns it on or off. */
    Toggle,
    /** On only while the bind is held. */
    Hold,
    /** On except while the bind is held. */
    Reverse;

    public BindMode next() {
        BindMode[] modes = values();
        return modes[(ordinal() + 1) % modes.length];
    }
}
