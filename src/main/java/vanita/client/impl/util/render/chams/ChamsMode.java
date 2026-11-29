package vanita.client.impl.util.render.chams;

/**
 * What Chams draws over one kind of target, as in Mio: Both is fill and wireframe, Fill and Line only one of them,
 * Plain neither (the target still gets Model, XQZ, Shine and Culling) and Off leaves the target alone. Pure.
 */
public enum ChamsMode {
    Both, Fill, Line, Plain, Off;

    public boolean on() {
        return this != Off;
    }

    /** {@code argb}, or the same colour fully transparent when this mode draws no fill. */
    public int fill(int argb) {
        return this == Both || this == Fill ? argb : argb & 0xFFFFFF;
    }

    /** {@code argb}, or the same colour fully transparent when this mode draws no wireframe. */
    public int line(int argb) {
        return this == Both || this == Line ? argb : argb & 0xFFFFFF;
    }
}
