package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.gui.hud.HudEditorPage;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.setting.settings.BooleanSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's Totems: a totem icon with how many you carry (offhand included), hidden when you have none. */
@AutoService(Module.class)
public class Totems extends Hud {

    private static final int ICON = 16;

    public final BooleanSetting white = bool("White", "White count instead of the HUD colour", false);

    public Totems() {
        super("Totems", "How many totems you have", ICON, ICON);
    }


    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        setWidth(ICON);
        setHeight(ICON);
        if (MC.player == null) return;
        int count = count(MC.player.getInventory());
        // Nothing to show, except a placeholder so it can still be dragged in the editor.
        if (count == 0 && !HudEditorPage.editing()) {
            markEmpty();
            return;
        }

        float x = getX();
        float y = getY();
        context.item(new ItemStack(Items.TOTEM_OF_UNDYING), (int) x, (int) y);
        if (count == 1) return;
        String text = String.valueOf(count);
        // Over the icon, like an item stack's count: Mio puts it at (17 - width, 9).
        drawText(context, text, x + 17 - textWidth(text), y + 9, white.get() ? 0xFFFFFFFF : color());
    }

    private static int count(Inventory inventory) {
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) count += stack.getCount();
        }
        return count;
    }

    private static int color() {
        HUD hud = HUD.getInstance();
        if (hud != null) return hud.getColor(0).getRGB();
        return GUI.INSTANCE != null ? GUI.INSTANCE.theme.getRGB() : 0xFFFFFFFF;
    }
}
