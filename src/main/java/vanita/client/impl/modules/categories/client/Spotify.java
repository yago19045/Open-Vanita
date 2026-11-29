package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.gui.spotify.TrackToast;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ChoiceSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.spotify.SpotifyClientIdFile;
import vanita.client.impl.spotify.SpotifyState;
import vanita.client.impl.spotify.meter.AudioCapture;
import vanita.client.impl.spotify.meter.MeterRenderer;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Settings of the Spotify page (the arrow on the right of the ClickGUI). Enabled, it also shows a toast in the top
 * right corner when the song changes.
 */
@AutoService(Module.class)
public class Spotify extends Module {

    public static Spotify INSTANCE;

    public enum ColorMode { Fixed, Theme, Cover }

    public final StringSetting clientId = str("Client ID", "Client ID of your app at developer.spotify.com (the Spotify page asks for it)", "");
    public final BooleanSetting toast = bool("Track Toast", "Shows the new song in the top right corner when it changes", true);
    public final BooleanSetting meter = bool("Meter", "Music meter behind the Spotify page, from what the PC plays", true);
    public final EnumSetting<MeterRenderer.Mode> mode = enm("Mode", "How the meter draws", () -> meter.get(), MeterRenderer.Mode.Bars);
    public final ChoiceSetting input = register(new ChoiceSetting("Input", "Recording device the meter listens to; Auto finds Stereo Mix",
            () -> meter.get(), AudioCapture::inputs));
    public final NumberSetting sensitivity = num("Sensitivity", "How tall the meter goes", 0.5, 3.0, 1.2, 0.05);
    public final NumberSetting smoothing = num("Smoothing", "How slowly the meter falls", 0.0, 0.95, 0.6, 0.05);
    public final NumberSetting bars = num("Bars", "How many bands the meter shows", 16, 128, 64, 1);
    public final NumberSetting opacity = num("Opacity", "How strong the meter shows", 0.0, 1.0, 0.5, 0.05);
    public final EnumSetting<ColorMode> colorMode = enm("Color Mode", "Fixed: the Color below. Theme: the GUI accent. Cover: the album cover",
            () -> meter.get(), ColorMode.Theme);
    public final ColorSetting color = color("Color", "Meter colour in Fixed mode", () -> meter.get() && colorMode.get() == ColorMode.Fixed,
            new Color(30, 215, 96), false);

    private final TrackToast trackToast = new TrackToast();
    /** What the Client ID file holds; null until it is first read. */
    private String storedId;

    public Spotify() {
        super("Spotify", "Spotify page in the ClickGUI; enabled, a toast shows each new song", Category.CLIENT);
        INSTANCE = this;
    }

    /**
     * The Client ID, kept in its own file: the config loses it (the HUD's Spotify module shares this one's name).
     * An empty setting takes the file's; a new non-empty one is written to the file.
     */
    public String clientId() {
        String id = clientId.get().trim();
        if (storedId == null) {
            storedId = SpotifyClientIdFile.standard().load();
            if (id.isEmpty() && !storedId.isEmpty()) {
                clientId.set(storedId);
                return storedId;
            }
        }
        if (!id.isEmpty() && !id.equals(storedId)) {
            SpotifyClientIdFile.standard().save(id);
            storedId = id;
        }
        return id;
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        GuiGraphicsExtractor g = event.context();
        String id = clientId();
        if (g == null || !toast.get() || id.isEmpty()) return;
        SpotifyState state = SpotifyState.get();
        state.ensureStarted(id);
        state.demandHud();
        boolean pageOpen = MC.gui.screen() instanceof GUIScreen gui && gui.onSpotifyPage();
        trackToast.render(g, state.playback(), System.currentTimeMillis(), pageOpen);
    }
}
