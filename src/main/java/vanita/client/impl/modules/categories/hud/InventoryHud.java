package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.gui.hud.HudEditorPage;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.animation.Anim;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Inventory: the 27 main inventory slots (hotbar and armor left out) on a background and outline. With
 * HideEmpty the box fades out while those slots are empty.
 */
@AutoService(Module.class)
public class InventoryHud extends Hud {

    private static final int SLOT = 18;
    private static final int COLUMNS = 9;
    private static final int ROWS = 3;
    private static final int WIDTH = SLOT * COLUMNS;
    private static final int HEIGHT = SLOT * ROWS;
    /** The main inventory starts after the hotbar. */
    private static final int FIRST_SLOT = 9;

    public final ColorSetting background = color("Background", "Colour behind the items", new Color(10, 10, 10, 50), true).shade(Shade.DEEP);
    public final ColorSetting outline = color("Outline", "Colour of the border", new Color(10, 10, 10, 100), true);
    public final BooleanSetting hideEmpty = bool("HideEmpty", "Fades out while the inventory is empty", true);
    public final NumberSetting scale = num("Scale", "The box's size", 0.5f, 2.0f, 1.0f);

    private final Anim shown = new Anim(1f);

    public InventoryHud() {
        super("Inventory", "Your inventory's items", WIDTH, HEIGHT);
    }


    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        float s = scale.getFloat();
        setWidth(WIDTH * s);
        setHeight(HEIGHT * s);
        if (MC.player == null) return;
        Inventory inventory = MC.player.getInventory();

        boolean visible = !hideEmpty.get() || !isEmpty(inventory) || HudEditorPage.editing();
        float fade = shown.to(visible ? 1f : 0f, 15f);
        if (fade <= 0.01f) {
            markEmpty();
            return;
        }

        context.pose().pushMatrix();
        context.pose().translate(getX(), getY());
        context.pose().scale(s, s);
        // Outline: one pixel around the background, the way Mio draws it.
        context.fill(-1, -1, WIDTH + 1, HEIGHT + 1, faded(outline.get(), fade));
        context.fill(0, 0, WIDTH, HEIGHT, faded(background.get(), fade));
        if (visible) {
            for (int i = 0; i < COLUMNS * ROWS; i++) {
                ItemStack stack = inventory.getItem(FIRST_SLOT + i);
                int x = (i % COLUMNS) * SLOT + 1;
                int y = (i / COLUMNS) * SLOT + 1;
                context.item(stack, x, y);
                context.itemDecorations(Manager.FONT.activeFont(), stack, x, y);
            }
        }
        context.pose().popMatrix();
    }

    private static boolean isEmpty(Inventory inventory) {
        for (int i = 0; i < COLUMNS * ROWS; i++) {
            if (!inventory.getItem(FIRST_SLOT + i).isEmpty()) return false;
        }
        return true;
    }

    private static int faded(Color color, float fade) {
        int alpha = Math.round(color.getAlpha() * fade);
        return alpha << 24 | (color.getRGB() & 0xFFFFFF);
    }
}
