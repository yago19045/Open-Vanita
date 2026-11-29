package vanita.client.impl.modules.categories.render.tooltips;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.event.events.AbstractContainerScreenRenderTooltipEvent;
import vanita.client.impl.modules.categories.render.Tooltips;

import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

public record ContainerTooltipComponent(List<ItemStack> items) implements ClientTooltipComponent {
    private static final MapRenderState SHARED_MAP_RENDER_STATE = new MapRenderState();

    @Override
    public int getHeight(Font font) {
        return 53;
    }

    @Override
    public int getWidth(Font font) {
        return 155;
    }

    @Override
    public void extractImage(Font font, int x, int y, int tooltipWidth, int tooltipHeight, GuiGraphicsExtractor graphics) {
        int column = 0;
        int row = 0;
        int mouseX = AbstractContainerScreenRenderTooltipEvent.mouseX;
        int mouseY = AbstractContainerScreenRenderTooltipEvent.mouseY;
        ItemStack hoveredItem = null;
        for (ItemStack item : this.items) {
            int itemX = x + 17 * column;
            int itemY = y + 17 * row;
            boolean markedCount = item.getCount() == 69;
            if (mouseX >= itemX && mouseX <= itemX + 17 && mouseY >= itemY && mouseY <= itemY + 17 && hoveredItem == null) {
                hoveredItem = item;
            }

            MapId mapIdData = item.get(DataComponents.MAP_ID);
            int mapId = mapIdData == null ? -1 : mapIdData.id();
            MapItemSavedData mapData = mapId == -1 || MC.level == null ? null : MapItem.getSavedData(mapIdData, MC.level);
            if (Tooltips.INSTANCE != null && Tooltips.INSTANCE.mapOverlay.get() && mapId != -1 && mapData != null) {
                renderMapOverlay(graphics, mapData, mapId, itemX + 1, itemY + 1);
                if (!Tooltips.isAltDown()) {
                    graphics.itemDecorations(font, item, itemX + 1, itemY + 1);
                }
            } else {
                graphics.item(item, itemX + 1, itemY + 1);
                String countLabel = markedCount ? ChatFormatting.RED + "0" : null;
                graphics.itemDecorations(font, item, itemX + 1, itemY + 1, countLabel);
            }

            column++;
            if (column >= 9) {
                column = 0;
                row++;
            }
        }

        if (hoveredItem != null && !hoveredItem.is(Items.AIR)) {
            graphics.setTooltipForNextFrame(MC.font, hoveredItem, mouseX, mouseY);
        }
    }

    public static void renderMapOverlay(GuiGraphicsExtractor graphics, MapItemSavedData data, int id, float x, float y) {
        if (data == null || MC.level == null) return;
        Matrix3x2fStack poses = graphics.pose();
        poses.pushMatrix();
        poses.translate(x, y);
        poses.scale(0.125F, 0.125F);
        MapRenderer mapRenderer = MC.getMapRenderer();
        MapId mapId = new MapId(id);
        mapRenderer.extractRenderState(mapId, data, SHARED_MAP_RENDER_STATE);
        graphics.map(SHARED_MAP_RENDER_STATE);
        poses.popMatrix();
    }
}
