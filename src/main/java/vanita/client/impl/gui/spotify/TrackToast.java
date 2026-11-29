package vanita.client.impl.gui.spotify;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.spotify.CoverCache;
import vanita.client.impl.spotify.SpotifyJson.Playback;
import vanita.client.impl.spotify.SpotifyJson.Track;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.util.render.RenderUtil;

/** A card that slides in at the top right for three seconds when the song changes. */
public final class TrackToast {

    static final long IN_MS = 250;
    static final long SHOW_MS = 3000;
    static final long OUT_MS = 250;
    private static final float W = 170;
    private static final float H = 34;

    private String lastUri;
    private Track shown;
    private long shownAt;

    /** {@code suppressed}: the Spotify page is open, so the change is seen there and no toast comes. */
    public void render(GuiGraphicsExtractor g, Playback playback, long now, boolean suppressed) {
        Track track = playback == null ? null : playback.track();
        if (track != null && !track.uri().equals(lastUri)) {
            // The first song seen is not a change.
            if (lastUri != null && !suppressed) {
                shown = track;
                shownAt = now;
            }
            lastUri = track.uri();
        }
        if (shown == null) return;
        float slide = slide(now - shownAt);
        if (slide <= 0f) {
            if (now - shownAt >= SHOW_MS) shown = null;
            return;
        }
        float x = g.guiWidth() - (W + 8) * slide;
        float y = 8;
        RenderUtil.rect(g, x, y, x + W, y + H, 0xB4000000);
        RenderUtil.rect(g, x, y, x + 2, y + H, GUI.INSTANCE.theme.get().getRGB() | 0xFF000000);

        if (!CoverCache.get().draw(g, shown.smallImage(), x + 5, y + 5, 24, 255)) {
            RenderUtil.rect(g, x + 5, y + 5, x + 29, y + 29, 0x40FFFFFF);
        }
        Marquee.draw(g, shown.name(), x + 35, y + 7, W - 42, true, (t, dx) -> Manager.FONT.draw(g, t, dx, y + 7, 0xFFFFFFFF, true));
        Marquee.draw(g, shown.artists(), x + 35, y + 19, W - 42, true, (t, dx) -> Manager.FONT.draw(g, t, dx, y + 19, 0xFFAAAAAA, true));
    }

    /** 0 = hidden, 1 = fully in, {@code t} ms after the change. */
    static float slide(long t) {
        if (t < 0 || t >= SHOW_MS) return 0f;
        if (t < IN_MS) return ease(t / (float) IN_MS);
        if (t > SHOW_MS - OUT_MS) return ease((SHOW_MS - t) / (float) OUT_MS);
        return 1f;
    }

    private static float ease(float x) {
        float inverse = 1 - x;
        return 1 - inverse * inverse * inverse;
    }
}
