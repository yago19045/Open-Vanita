package vanita.client.impl.modules.categories.render.tooltips;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundSelectBundleItemPacket;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.apache.commons.lang3.math.Fraction;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.event.events.AbstractContainerScreenRenderTooltipEvent;
import vanita.client.impl.modules.categories.render.Tooltips;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

public record BundleTooltipComponent(List<BundleEntry> entries, BundleContents bundleContents, Slot slot)
        implements ClientTooltipComponent {
    private static final int CELL_SIZE = 20;
    private static final int MAX_COLUMNS = 6;
    private static final FloatAnimation weightWidthAnimation = new FloatAnimation();
    private static final FloatAnimation weightAlphaAnimation = new FloatAnimation();

    public static BundleTooltipComponent fromSlot(Slot slot) {
        if (slot == null || slot.getItem().isEmpty()) {
            return null;
        }
        BundleContents contents = slot.getItem().get(DataComponents.BUNDLE_CONTENTS);
        if (contents == null) {
            return null;
        }
        List<BundleEntry> entries = new ArrayList<>();
        int index = 0;
        int selectedIndex = contents.getSelectedItemIndex();
        for (ItemStackTemplate item : contents.items()) {
            entries.add(new BundleEntry(item.create(), selectedIndex == index));
            index++;
        }
        return new BundleTooltipComponent(entries, contents, slot);
    }

    @Override
    public void extractImage(Font font, int x, int y, int tooltipWidth, int tooltipHeight, GuiGraphicsExtractor graphics) {
        int columns = this.columns();
        x += Math.max((tooltipWidth - this.getWidth(font)) / 2, 0);
        int mouseX = AbstractContainerScreenRenderTooltipEvent.mouseX;
        int mouseY = AbstractContainerScreenRenderTooltipEvent.mouseY;
        ItemStack hoveredItem = null;

        for (int index = 0; index < this.entries.size(); index++) {
            BundleEntry entry = this.entries.get(index);
            int itemX = x + index % columns * CELL_SIZE;
            int itemY = y + index / columns * CELL_SIZE;
            if (mouseX >= itemX && mouseX < itemX + 20 && mouseY >= itemY && mouseY < itemY + 20) {
                hoveredItem = entry.item();
                if (BundleItem.getSelectedItemIndex(this.slot.getItem()) != index) {
                    BundleItem.toggleSelectedItem(this.slot.getItem(), index);
                    if (MC.getConnection() != null) {
                        MC.getConnection().send(new ServerboundSelectBundleItemPacket(this.slot.index, index));
                    }
                }
            }
            this.renderEntry(font, graphics, entry.item(), itemX, itemY);
            if (entry.selected()) {
                this.renderSelection(graphics, font, itemX, itemY);
            }
        }

        this.renderWeightBar(graphics, x, y + (int) Math.ceil((double) this.entries.size() / columns) * CELL_SIZE);
        if (hoveredItem != null && !hoveredItem.isEmpty()) {
            graphics.setTooltipForNextFrame(MC.font, hoveredItem, mouseX, mouseY);
        }
    }

    private void renderEntry(Font font, GuiGraphicsExtractor graphics, ItemStack item, int x, int y) {
        MapId mapIdComponent = item.get(DataComponents.MAP_ID);
        int mapId = mapIdComponent == null ? -1 : mapIdComponent.id();
        MapItemSavedData mapData = mapId == -1 || MC.level == null ? null : MapItem.getSavedData(mapIdComponent, MC.level);
        if (Tooltips.INSTANCE != null && Tooltips.INSTANCE.mapOverlay.get() && mapData != null) {
            ContainerTooltipComponent.renderMapOverlay(graphics, mapData, mapId, x + 1, y + 1);
            if (!Tooltips.isAltDown()) {
                graphics.itemDecorations(font, item, x + 1, y + 1);
            }
        } else {
            graphics.item(item, x + 2, y + 2);
            graphics.itemDecorations(font, item, x + 2, y + 2);
        }
    }

    private void renderSelection(GuiGraphicsExtractor graphics, Font font, int x, int y) {
        float progress = (System.currentTimeMillis() % 2000L) / 1000.0F;
        if (progress >= 1.0F) {
            progress = 2.0F - progress;
        }
        Color color = blend(Color.RED, Color.RED.darker(), progress);
        graphics.nextStratum();
        Matrix3x2fStack poses = graphics.pose();
        poses.pushMatrix();
        try {
            graphics.text(font, "x", x + 3, y + 1, color.getRGB(), true);
        } finally {
            poses.popMatrix();
        }
    }

    private static Color blend(Color c1, Color c2, float ratio) {
        float iRatio = 1.0f - ratio;
        float r = c1.getRed() * iRatio + c2.getRed() * ratio;
        float g = c1.getGreen() * iRatio + c2.getGreen() * ratio;
        float b = c1.getBlue() * iRatio + c2.getBlue() * ratio;
        float a = c1.getAlpha() * iRatio + c2.getAlpha() * ratio;
        return new Color(r / 255.0f, g / 255.0f, b / 255.0f, a / 255.0f);
    }

    private static Color darken(Color color, float factor) {
        return new Color(Math.max((int) (color.getRed() * (1 - factor)), 0),
                Math.max((int) (color.getGreen() * (1 - factor)), 0),
                Math.max((int) (color.getBlue() * (1 - factor)), 0),
                color.getAlpha());
    }

    private void renderWeightBar(GuiGraphicsExtractor graphics, int x, int y) {
        int barWidth = this.columns() * CELL_SIZE - 2;
        Fraction weight = this.bundleContents.weight().result().orElse(Fraction.ZERO);
        int filledWidth = Mth.mulAndTruncate(weight, barWidth);
        weightWidthAnimation.setTarget(filledWidth, 150L);
        int animatedWidth = (int) weightWidthAnimation.getValue();
        weightAlphaAnimation.setTarget(filledWidth != 0, 250L);
        float alpha = weightAlphaAnimation.getValue();
        int color = ARGB.color(alpha, this.slot.getItem().getBarColor());
        Color barColor = new Color(color, true);
        graphics.fill(x + 4, y + 2, x + 4 + barWidth, y + 8, darken(barColor, 0.3F).getRGB());
        graphics.fill(x + 2, y, x + 2 + animatedWidth, y + 6, color);
    }

    private int columns() {
        return this.entries.size() > 16 ? MAX_COLUMNS : 5;
    }

    @Override
    public int getHeight(Font font) {
        return (int) Math.ceil((double) this.entries.size() / this.columns()) * CELL_SIZE + 12;
    }

    @Override
    public int getWidth(Font font) {
        return this.columns() * CELL_SIZE + 2;
    }

    public record BundleEntry(ItemStack item, boolean selected) {}
}
