package vanita.client.impl.gui.themes;

/**
 * The theme wheel's motion: a position along a ring of cards that springs towards a target card. Steps and drags
 * move the target; {@link #update} eases the position after it without overshooting. Positions are in cards and
 * unbounded: they wrap only when read.
 */
public final class ThemeWheel {
    /** How stiff the spring is: higher settles faster. */
    private static final float OMEGA = 14f;

    private final int count;
    private float position, velocity, target;

    public ThemeWheel(int count, int selected) {
        this.count = Math.max(1, count);
        this.position = selected;
        this.target = selected;
    }

    /** Moves the target by {@code delta} cards. */
    public void step(int delta) {
        target = Math.round(target) + delta;
    }

    /** While dragging: the wheel follows by {@code cards}, with no spring. */
    public void dragBy(float cards) {
        position += cards;
        target = position;
        velocity = 0f;
    }

    /** The drag ends: the target snaps to the nearest card. */
    public void release() {
        target = Math.round(position);
    }

    /** Critically damped spring towards the target over {@code dt} seconds. */
    public void update(float dt) {
        if (dt <= 0f) return;
        float x = position - target;
        float c = velocity + OMEGA * x;
        float e = (float) Math.exp(-OMEGA * dt);
        position = target + (x + c * dt) * e;
        velocity = (velocity - OMEGA * c * dt) * e;
        if (settled()) {
            position = target;
            velocity = 0f;
        }
    }

    public float position() {
        return position;
    }

    /** The card nearest the middle. */
    public int centre() {
        return Math.floorMod(Math.round(position), count);
    }

    /** How far card {@code index} is from the middle, in cards, by the short way round. */
    public float offset(int index) {
        float d = index - position;
        return d - count * Math.round(d / count);
    }

    public boolean settled() {
        return Math.abs(position - target) < 0.001f && Math.abs(velocity) < 0.001f;
    }
}
