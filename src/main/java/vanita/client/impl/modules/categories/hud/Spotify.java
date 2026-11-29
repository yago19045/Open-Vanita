package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.gui.hud.HudEditorPage;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.media.SpotifyWatcher;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Spotify extends Hud {

    private static final String ICON = "🎶 ";

    private final BooleanSetting icon = bool("Icon", "Show the 🎶 before the song", true);

    public Spotify() {
        super("Spotify", "Shows the song playing on Spotify", 60, 9);
    }

    @Override
    public void onEnable() {
        SpotifyWatcher.start();
    }

    @Override
    public void onDisable() {
        SpotifyWatcher.stop();
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        // Paused or closed: nothing on screen, except a placeholder so it can still be dragged in the editor.
        String song = SpotifyWatcher.current()
                .orElse(HudEditorPage.editing() ? "Spotify" : null);
        if (song == null) {
            markEmpty();
            return;
        }

        String prefix = icon.get() ? ICON : "";
        float x = getX();
        float y = getY();
        HUD hud = HUD.getInstance();
        int accent = hud != null ? hud.getColor(0).getRGB() : (GUI.INSTANCE != null ? GUI.INSTANCE.theme.getRGB() : 0xFFFFFFFF);

        if (!prefix.isEmpty()) drawText(context, prefix, x, y, accent);
        drawText(context, song, x + textWidth(prefix), y, 0xFFFFFFFF);

        setWidth(segmentedTextWidth(prefix, song));
        setHeight(textHeight());
    }
}
