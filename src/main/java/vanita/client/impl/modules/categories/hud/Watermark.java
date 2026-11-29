package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.mixin.AbstractTextureAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Watermark extends Hud {

    private static final Identifier MOON = Identifier.fromNamespaceAndPath("vanita", "textures/client/icon/moon.png");
    private static final int MOON_SIZE = 64;
    private static final int ICON_GAP = 2;

    public final BooleanSetting icon = bool("Icon", "Vanita's blue moon in front of the name", true);
    public final NumberSetting iconScale = num("Scale", "Icon size against the text height", 0.5, 3.0, 1.2, 0.1).withSuffix("x").in(icon);

    /** The moon is drawn small, so it is sampled smoothly; set once it is loaded. */
    private boolean smoothed;

    public Watermark() {
        super("Watermark", "Client watermark", 40, 9);
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);

        String name = EntryPoint.name();
        String version = " " + EntryPoint.version();

        int x = (int) getX();
        int y = (int) getY();
        int textHeight = textHeight();

        // Icon and text are centred on each other; the taller one sets the box.
        int iconWidth = 0;
        int height = textHeight;
        int textY = y;
        boolean showIcon = icon.get();
        int size = 0;
        if (showIcon) {
            size = Math.max(4, Math.round(textHeight * iconScale.getFloat()));
            height = Math.max(textHeight, size);
            textY = y + (height - textHeight) / 2;
            iconWidth = size + ICON_GAP;
        }
        setWidth(iconWidth + segmentedTextWidth(name, version));
        setHeight(height);
        // The plate goes under everything, the moon included.
        ClientThemeStore.active().painter().hudPlate(context, x - 3, y - 2, x + getWidth() + 3, y + height + 2, 255);
        if (showIcon) drawMoon(context, x, y + (height - size) / 2, size);

        HUD editor = HUD.getInstance();
        int nameColor = editor != null ? editor.getColor(0).getRGB() : (GUI.INSTANCE != null ? GUI.INSTANCE.theme.getRGB() : new Color(255, 255, 255).getRGB());

        drawText(context, name, x + iconWidth, textY, nameColor);
        drawText(context, version, x + iconWidth + textWidth(name), textY, 0xFFFFFFFF);
    }

    private void drawMoon(GuiGraphicsExtractor context, int x, int y, int size) {
        if (!smoothed) {
            AbstractTexture texture = MC.getTextureManager().getTexture(MOON);
            if (texture instanceof AbstractTextureAccessor accessor) {
                accessor.setSampler(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                smoothed = true;
            }
        }
        context.blit(RenderPipelines.GUI_TEXTURED, MOON, x, y, 0f, 0f, size, size, MOON_SIZE, MOON_SIZE, MOON_SIZE, MOON_SIZE, 0xFFFFFFFF);
    }
}
