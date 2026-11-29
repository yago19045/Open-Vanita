package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.gui.hud.HudEditorPage;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.CrystalRules;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** One warning line once any armor piece you wear is at Percent durability or less, showing the lowest piece's percent. */
@AutoService(Module.class)
public class ArmorAlert extends Hud {

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public final NumberSetting percent = num("Percent", "Warns once a piece is at this durability or less", 1, 100, 20, 1, null, null).withSuffix("%");
    public final ColorSetting textColor = color("Color", "The warning's colour", new Color(255, 85, 85));

    public ArmorAlert() {
        super("ArmorAlert", "Warns when your armor is low", 120, 9);
    }


    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.player == null) return;
        int lowest = -1;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = MC.player.getItemBySlot(slot);
            if (stack.isEmpty() || !stack.isDamageableItem()) continue;
            int left = (int) CrystalRules.armorPercent(true, stack.getMaxDamage(), stack.getDamageValue());
            if (low(left, percent.getInt()) && (lowest < 0 || left < lowest)) lowest = left;
        }
        // Nothing low: a sample so it can still be dragged in the editor.
        if (lowest < 0 && HudEditorPage.editing()) lowest = percent.getInt();
        if (lowest < 0) markEmpty();

        int width = 0;
        if (lowest >= 0) {
            String line = line(lowest);
            drawText(context, line, getX(), getY(), textColor.getRGB());
            width = textWidth(line);
        }
        setWidth(Math.max(width, 20));
        setHeight(textHeight());
    }

    static boolean low(int left, int percent) {
        return left <= percent;
    }

    static String line(int left) {
        return "Armor is low! " + left + "%";
    }
}
