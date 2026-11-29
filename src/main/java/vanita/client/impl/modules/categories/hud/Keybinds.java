package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.util.wrapper.Wrapper;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.*;

@AutoService(Module.class)
public class Keybinds extends Hud implements Wrapper {

    public Keybinds() {
        super("Keybinds", "Displays bound modules", 88, 14);
    }

    public ColorSetting cs = color("Accent", new Color(255, 255, 255));


    @Override
    public void render(GuiGraphicsExtractor context) {
        int currY = 10;
        int maxWidth = 88;
        int totalHeight = textHeight() + 11;
        boolean hasModules = false;

        for (Module m : Manager.MODULE.getModules()) {
            if (!m.bind.get().isNone() && m.isEnabled()) {
                totalHeight += textHeight();

                int requiredWidth = textWidth(m.getName()) + textWidth("[toggled]") + 8;
                if (requiredWidth > maxWidth) {
                    maxWidth = requiredWidth;
                }
                hasModules = true;
            }
        }

        if (!hasModules) {
            markEmpty();
            return;
        }

        setWidth(maxWidth);
        setHeight(totalHeight);

        context.fill((int) getX(), (int) getY(), (int) (getX() + getWidth()), (int) (getY() + 2), cs.getRGB());
        context.fill((int) getX(), (int) getY(), (int) (getX() + getWidth()), (int) (getY() + totalHeight + 2), new Color(0, 0, 0, 100).getRGB());

        drawText(context, "keybinds", getX() + (getWidth() - textWidth("keybinds")) / 2f, getY() + 5, Color.WHITE.getRGB());

        for (Module m : Manager.MODULE.getModules()) {
            if (!m.bind.get().isNone() && m.isEnabled()) {
                currY += textHeight();
                drawText(context, m.getName(), getX() + 2, getY() + currY, Color.WHITE.getRGB());
                drawText(context, "[toggled]", getX() + getWidth() - textWidth("[toggled]") - 2, getY() + currY, Color.WHITE.getRGB());
            }
        }
    }
}
