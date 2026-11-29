package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.gui.spotify.SpotifyDraw;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.Spotify;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.spotify.CoverCache;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.spotify.SpotifyJson.Playback;
import vanita.client.impl.spotify.SpotifyJson.Track;
import vanita.client.impl.spotify.SpotifyState;
import vanita.client.impl.spotify.meter.AudioCapture;
import vanita.client.impl.spotify.meter.MeterRenderer;
import vanita.client.impl.spotify.meter.Spectrum;
import vanita.client.impl.util.render.RenderUtil;

/** The song Spotify is playing: cover, name, artist and progress. Draws nothing without a song. */
@AutoService(Module.class)
public class SpotifyPlayer extends Hud {

    private static final float WIDTH = 180;
    private static final float HEIGHT = 32;

    public final BooleanSetting meter = bool("Meter", "Little music meter bars behind the player (needs Stereo Mix)", false);

    public SpotifyPlayer() {
        super("SpotifyPlayer", "Shows the song Spotify is playing", WIDTH, HEIGHT);
    }

    private static String clientId() {
        return Spotify.INSTANCE == null ? "" : Spotify.INSTANCE.clientId.get().trim();
    }


    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        setWidth(WIDTH);
        setHeight(HEIGHT);
        String id = clientId();
        if (id.isEmpty()) {
            markEmpty();
            return;
        }
        SpotifyState state = SpotifyState.get();
        state.ensureStarted(id);
        state.demandHud();
        Playback playback = state.playback();
        Track track = playback == null ? null : playback.track();
        if (track == null) {
            markEmpty();
            return;
        }

        float x = getX();
        float y = getY();
        Spotify settings = Spotify.INSTANCE;
        int accent = MeterRenderer.color(settings, track);
        if (meter.get()) {
            Spectrum.Frame frame = AudioCapture.get().frame(settings.input.current(), 24, settings.sensitivity.getFloat(), settings.smoothing.getFloat());
            MeterRenderer.mini(context, frame, x + 30, y + 2, WIDTH - 32, HEIGHT - 4, accent, 70);
        }
        if (!CoverCache.get().draw(context, track.smallImage(), x + 4, y + 4, 24, 255)) {
            RenderUtil.rect(context, x + 4, y + 4, x + 28, y + 28, 0x40FFFFFF);
        }
        Marquee.draw(context, track.name(), x + 32, y + 5, 140, true, (t, dx) -> drawText(context, t, dx, y + 5, 0xFFFFFFFF));
        Marquee.draw(context, track.artists(), x + 32, y + 15, 140, true, (t, dx) -> drawText(context, t, dx, y + 15, 0xFFAAAAAA));
        float barX = x + 32;
        float barW = WIDTH - 36;
        int duration = track.durationMs();
        float fill = duration <= 0 ? 0 : Math.min(1f, playback.progressAt(System.currentTimeMillis()) / (float) duration);
        RenderUtil.rect(context, barX, y + 26, barX + barW, y + 28, 0x40FFFFFF);
        RenderUtil.rect(context, barX, y + 26, barX + barW * fill, y + 28, 0xFF000000 | accent);
    }
}
