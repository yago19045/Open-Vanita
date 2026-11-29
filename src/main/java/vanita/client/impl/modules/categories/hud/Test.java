package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Test extends Hud {

    public Test() {
        super("Test", "Displays your name and fall distance", 100, 100);
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.player == null || MC.level == null) return;

        String name = MC.player.getGameProfile().name();
        double dist = MC.player.fallDistance;
        String text = name + (dist != 0.0 ? " " + dist : "");

        int color = GUI.INSTANCE != null ? GUI.INSTANCE.theme.getRGB() : 0xFFA387FF;

        drawText(context, text, getX(), getY(), color);

        setWidth(textWidth(text));
        setHeight(textHeight() + 2);
    }
}
