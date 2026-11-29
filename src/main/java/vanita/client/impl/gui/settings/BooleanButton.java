package vanita.client.impl.gui.settings;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.paint.GuiPainter;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.animation.Anim;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.Color;

public class BooleanButton extends Button {

    private final BooleanSetting setting;
    private final Anim onAnim = new Anim(0f);

    public BooleanButton(BooleanSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float t, int alpha) {
        float on = onAnim.to(setting.get() ? 1f : 0f, 25f);
        GuiPainter painter = ClientThemeStore.active().painter();
        if (!painter.toggle(ctx, getX(), getY(), getX() + getWidth(), getY() + getHeight(), on, alpha) && on > 0.001f) {
            Color theme = GUI.INSTANCE.theme.get();
            RenderUtil.rect(ctx, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                    new Color(theme.getRed(), theme.getGreen(), theme.getBlue(),
                            (int) (theme.getAlpha() * on * (alpha / 255f))).getRGB());
        }
        renderHover(ctx, mx, my, alpha);

        // The name stops short of the children's marker.
        boolean hovered = isHovering(mx, my);
        float room = textRight() - textLeft()
                - (setting.hasChildren() ? width("+") + 2 : 0) - painter.toggleRoom();
        if (GUI.INSTANCE.text.get() == GUI.Text.Separate) {
            int c = setting.get() ? 255 : 128;
            drawLabel(ctx, (setting.get() ? "" : "\u00a77") + setting.getName(), textLeft(), getY(), room,
                    new Color(c, c, c, alpha).getRGB(), alpha, hovered);
        } else {
            drawLabel(ctx, setting.getName(), textLeft(), getY(), room, new Color(255, 255, 255, alpha).getRGB(), alpha, hovered);
        }
        if (setting.hasChildren()) {
            String marker = setting.isExpanded() ? "-" : "+";
            float right = textRight() - width(marker) - painter.toggleRoom();
            drawString(ctx, marker, right, getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
        }
    }

    /** Left click toggles the value; right click opens the children, when there are any. */
    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (!isHovering(mx, my)) return;
        if (btn == InputConstants.MOUSE_BUTTON_LEFT) setting.setValue(!setting.get());
        else if (btn == InputConstants.MOUSE_BUTTON_RIGHT && setting.hasChildren()) setting.setExpanded(!setting.isExpanded());
    }

    @Override
    public int getTotal() {
        return getHeight();
    }
}