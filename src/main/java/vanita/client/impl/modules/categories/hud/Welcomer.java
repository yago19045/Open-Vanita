package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.EntryPoint;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.StringSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Welcomer extends Hud {

    public enum WelcomerMode { WELCOME, WELCOMETO, HI, HELLO, CUSTOM }

    public EnumSetting<WelcomerMode> mode = enm("Mode", WelcomerMode.WELCOME);
    public StringSetting customText = str("CustomText", "Welcome to " + EntryPoint.name());
    public BooleanSetting showName = bool("ShowName", true);
    public BooleanSetting smiley = bool("Smiley", true);
    public BooleanSetting center = bool("Center", true);

    public Welcomer() {
        super("Welcomer", "Displays a welcome message", 100, 100);
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.player == null || MC.level == null) return;

        String username = MC.getUser().getName();
        String prefix = switch (mode.get()) {
            case WELCOME -> "Welcome ";
            case WELCOMETO -> "Welcome to " + EntryPoint.name() + " ";
            case HI -> "hi ";
            case HELLO -> "Hello ";
            case CUSTOM -> customText.get();
        };

        String name = (mode.get() == WelcomerMode.CUSTOM && !showName.get()) ? "" : username;
        String smile = smiley.get() ? " <3" : "";
        int textWidth = segmentedTextWidth(prefix, name, smile);
        int y = (int) getY();
        float x = center.get()
                ? centeredTextX(MC.getWindow().getGuiScaledWidth(), textWidth)
                : getX();

        int accent = GUI.INSTANCE != null ? GUI.INSTANCE.theme.getRGB() : 0xFFA387FF;

        x = draw(context, prefix, x, y, accent);
        x = draw(context, name, x, y, 0xFFFFFFFF);
        draw(context, smile, x, y, accent);

        setWidth(textWidth);
        setHeight(textHeight() + 2);
    }

    @Override
    protected float drawnX() {
        return center.get() ? centeredTextX(MC.getWindow().getGuiScaledWidth(), (int) getWidth()) : getX();
    }

    private float draw(GuiGraphicsExtractor context, String text, float x, int y, int color) {
        if (text.isEmpty()) return x;
        drawText(context, text, x, y, color);
        return x + textWidth(text);
    }
}
