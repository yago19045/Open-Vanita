package vanita.client.impl.gui.spotify;

import java.util.function.LongSupplier;

/**
 * The change between the ClickGUI's pages, picked on the tab bar: the page being left slides a little away from the
 * new tab and fades out, then the new one slides in from the new tab's side and fades in. Only those two pages show,
 * one at a time, however far apart their tabs are. Turning around mid-change carries on from the opacity the page on
 * screen has.
 */
public final class PageTransition {

    public static final long DURATION_MS = 280;
    /** The share of the change the old page takes to leave; the new one comes in over the rest. */
    static final float OUT = 0.4f;
    /** How far the pages slide, as a share of the screen's width. */
    static final float SLIDE = 0.12f;

    /** The pages in the order of their tabs; Teams, without a tab, sits right after the configs. */
    public enum Page {
        MODULES(0), CONFIGS(1), TEAMS(1.5f), GAMES(2), HUDEDITOR(3), SEEDMAP(4), THEMES(4.5f), SPOTIFY(5);

        final float order;

        Page(float order) {
            this.order = order;
        }
    }

    private final LongSupplier clock;
    private Page page = Page.MODULES;
    private Page previous = Page.MODULES;
    private long startedAt;

    public PageTransition(LongSupplier clock) {
        this.clock = clock;
        this.startedAt = clock.getAsLong() - DURATION_MS;
    }

    /** The page being shown or changed to. */
    public Page page() {
        return page;
    }

    /** The page being left, while {@link #moving}. */
    public Page previous() {
        return previous;
    }

    public boolean onSpotify() {
        return page == Page.SPOTIFY;
    }

    public void go(Page target) {
        if (page == target) return;
        Page shown = shown();
        float opacity = alpha(shown);
        long now = clock.getAsLong();
        if (target == shown) {
            // Back to the page still leaving: it comes in again from the opacity it has.
            previous = target;
            page = target;
            startedAt = now - Math.round((OUT + (1f - OUT) * unease(opacity)) * DURATION_MS);
        } else {
            // The page on screen leaves from the opacity it has, so a change of mind does not flash it.
            previous = shown;
            page = target;
            startedAt = now - Math.round(OUT * unease(1f - opacity) * DURATION_MS);
        }
    }

    /** Shows {@code target} straight away. */
    public void jump(Page target) {
        page = target;
        previous = target;
        startedAt = clock.getAsLong() - DURATION_MS;
    }

    public boolean moving() {
        return clock.getAsLong() - startedAt < DURATION_MS;
    }

    /** 0..1 through the change. */
    public float progress() {
        return Math.clamp((clock.getAsLong() - startedAt) / (float) DURATION_MS, 0f, 1f);
    }

    /** The page drawn now: the one being left in the first part of the change, the new one after. */
    private Page shown() {
        return moving() && progress() < OUT ? previous : page;
    }

    /** The whole change eased, for the tab bar's highlight going from the old tab to the new one. */
    public float eased() {
        return ease(progress());
    }

    /** Cubic ease-out. */
    static float ease(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /** The {@code t} that {@link #ease} takes to {@code value}. */
    static float unease(float value) {
        return 1f - (float) Math.cbrt(1f - Math.clamp(value, 0f, 1f));
    }

    /** +1 when the new tab is right of the old one, -1 when left. */
    private float direction() {
        return page.order >= previous.order ? 1f : -1f;
    }

    /** How opaque {@code of} is drawn, 0..1. */
    public float alpha(Page of) {
        if (!moving()) return of == page ? 1f : 0f;
        float t = progress();
        if (t < OUT) return of == previous ? 1f - ease(t / OUT) : 0f;
        return of == page ? ease((t - OUT) / (1f - OUT)) : 0f;
    }

    /** How far right of its place {@code of} is drawn. */
    public float offset(Page of, float width) {
        if (!moving()) return 0f;
        float t = progress();
        float slide = width * SLIDE * direction();
        if (t < OUT) return of == previous ? -slide * ease(t / OUT) : 0f;
        return of == page ? slide * (1f - ease((t - OUT) / (1f - OUT))) : 0f;
    }

    /** Whether any of {@code of} is drawn. */
    public boolean visible(Page of) {
        return alpha(of) > 0.004f;
    }
}
