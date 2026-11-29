package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Your armor with its durability, as a percentage, a bar or both. The percentage is drawn with the client font, so it
 * follows the Fonts module. Every slot keeps its place, worn or not, so the box does not jump around.
 */
@AutoService(Module.class)
public class ArmorHud extends Hud {

    public enum Layout { Horizontal, Vertical }

    public enum Durability { Percent, Bar, Both, Off }

    public final EnumSetting<Layout> layout = enm("Layout", "Side by side, or stacked.", Layout.Horizontal);
    public final EnumSetting<Durability> durability = enm("Durability", "How the durability shows.", Durability.Both);
    public final BooleanSetting reverse = bool("Reverse", "Boots first instead of the helmet.", false);
    public final NumberSetting itemScale = num("Item Scale", "The armor icons' size.", 0.5f, 2.0f, 1.0f);
    public final NumberSetting textScale = num("Text Scale", "The percentage's size.", () -> showsText(), 0.3f, 2.0f, 0.75f);
    public final BooleanSetting percentSign = bool("Percent Sign", "Shows the % after the number.", this::showsText, true);
    public final NumberSetting barWidth = num("Bar Width", "The bar's length, as times the icon's.", this::showsBar, 0.5f, 2.0f, 1.0f);
    public final NumberSetting barHeight = num("Bar Height", "The bar's thickness.", this::showsBar, 1.0f, 5.0f, 2.0f);
    public final BooleanSetting dynamicColor = bool("Dynamic Color", "Green when whole, red when nearly broken.", true);
    public final ColorSetting color = color("Color", "The durability's colour.", () -> !dynamicColor.get(), new Color(255, 255, 255), false);
    public final BooleanSetting hide100 = bool("HideAt100", "Hides the durability indicator when the piece is at full health", true);
    public final NumberSetting spacing = num("Spacing", "Room between the pieces.", 0, 10, 2);

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final int ICON = 16;
    private static final int GAP = 1;
    private static final int BAR_BACK = new Color(0, 0, 0, 160).getRGB();

    public ArmorHud() {
        super("ArmorHud", "Your armor and its durability", 70, 28);
    }

    private boolean showsText() {
        return durability.get() == Durability.Percent || durability.get() == Durability.Both;
    }

    private boolean showsBar() {
        return durability.get() == Durability.Bar || durability.get() == Durability.Both;
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.player == null) return;

        float icon = ICON * itemScale.getFloat();
        float bar = showsBar() ? icon * barWidth.getFloat() : 0f;
        float barH = showsBar() ? barHeight.getFloat() : 0f;
        float textH = showsText() ? textHeight() * textScale.getFloat() : 0f;
        float maxTextW = showsText() ? textWidth(percentSign.get() ? "100%" : "100") * textScale.getFloat() : 0f;
        float cellW = Math.max(icon, Math.max(bar, maxTextW));
        float cellH = icon + (barH > 0f ? GAP + barH : 0f) + (textH > 0f ? GAP + textH : 0f);
        float gap = spacing.getFloat();
        boolean horizontal = layout.get() == Layout.Horizontal;

        float x = getX();
        float y = getY();
        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = MC.player.getItemBySlot(SLOTS[reverse.get() ? SLOTS.length - 1 - i : i]);
            float cx = horizontal ? x + i * (cellW + gap) : x;
            float cy = horizontal ? y : y + i * (cellH + gap);
            if (!stack.isEmpty()) drawPiece(context, stack, cx, cy, cellW, icon, bar, barH);
        }

        setWidth(horizontal ? cellW * 4 + gap * 3 : cellW);
        setHeight(horizontal ? cellH : cellH * 4 + gap * 3);
    }

    private void drawPiece(GuiGraphicsExtractor context, ItemStack stack, float cellX, float cellY, float cellW, float icon, float bar, float barH) {
        context.pose().pushMatrix();
        context.pose().translate(cellX + (cellW - icon) / 2f, cellY);
        context.pose().scale(itemScale.getFloat(), itemScale.getFloat());
        context.item(stack, 0, 0);
        context.pose().popMatrix();

        if (!stack.isDamageableItem()) return;
        if (hide100.get() && stack.getDamageValue() == 0) return;
        float share = 1f - stack.getDamageValue() / (float) stack.getMaxDamage();
        int rgb = colorFor(share);
        float below = cellY + icon;

        if (barH > 0f) {
            float bx = cellX + (cellW - bar) / 2f;
            float by = below + GAP;
            RenderUtil.rect(context, bx, by, bx + bar, by + barH, BAR_BACK);
            RenderUtil.rect(context, bx, by, bx + bar * share, by + barH, rgb);
            below = by + barH;
        }

        if (showsText()) {
            String text = Math.round(share * 100f) + (percentSign.get() ? "%" : "");
            float scale = textScale.getFloat();
            float textW = textWidth(text) * scale;
            context.pose().pushMatrix();
            context.pose().translate(cellX + (cellW - textW) / 2f, below + GAP);
            context.pose().scale(scale, scale);
            drawText(context, text, 0, 0, rgb);
            context.pose().popMatrix();
        }
    }

    private int colorFor(float share) {
        if (!dynamicColor.get()) return color.get().getRGB() | 0xFF000000;
        return Color.HSBtoRGB(share / 3f, 0.85f, 1f);
    }
}
