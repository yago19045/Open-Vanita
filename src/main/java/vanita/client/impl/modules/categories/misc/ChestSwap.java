package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.player.InventoryActions;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * On: wears an elytra in place of the chestplate. Off: the chestplate goes back on. The swap waits for a tick it can
 * click in (MixinMinecraft runs it before the modules' TickEvent, so AutoArmor does not take the tick first), and
 * AutoArmor leaves the chest to whatever ChestSwap put there.
 */
@AutoService(Module.class)
public class ChestSwap extends Module {
    private static ChestSwap INSTANCE;

    /** The chest's inventory menu slot. */
    private static final int CHEST_MENU = 6;

    private enum Target { ELYTRA, CHESTPLATE }


    /** The swap still to make; null once done. */
    private Target target;
    /** A chestplate ChestSwap put back on: AutoArmor leaves it on until the chest holds something else. */
    private boolean keepsChestplate;

    public ChestSwap() {
        super("ChestSwap", "Swaps your chestplate for an elytra, and back when turned off", Category.MISC);
        INSTANCE = this;
    }

    /** On means wearing the elytra now: a config must not bring it back on with a chestplate worn. */
    @Override
    public boolean restoresEnabled() {
        return false;
    }

    @Override
    public void onEnable() {
        keepsChestplate = false;
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && bestElytra(player) < 0) {
            ChatUtil.sendError("ChestSwap: no elytra in your inventory");
            disable();
            return;
        }
        target = Target.ELYTRA;
        tick();
    }

    @Override
    public void onDisable() {
        target = Target.CHESTPLATE;
        tick();
    }

    /** AutoArmor: the chest is ChestSwap's (its elytra while on, the chestplate it put back while off). */
    public static boolean ownsChest(LocalPlayer player) {
        ChestSwap module = INSTANCE;
        if (module == null) return false;
        if (module.isEnabled() || module.target != null) return true;
        if (module.keepsChestplate) {
            ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
            module.keepsChestplate = !chest.isEmpty() && !chest.is(Items.ELYTRA);
        }
        return module.keepsChestplate;
    }

    /** MixinMinecraft, start of every tick, on or off: makes the pending swap once a click can go. */
    public static void tick() {
        ChestSwap module = INSTANCE;
        LocalPlayer player = MC.player;
        if (module == null || module.target == null) return;
        if (player == null || MC.gameMode == null || player.isCreative()) {
            module.target = null;
            return;
        }
        boolean wearsElytra = player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
        if (module.target == Target.ELYTRA) {
            if (wearsElytra) {
                module.target = null;
                return;
            }
            int slot = bestElytra(player);
            if (slot < 0) {
                module.target = null;
                return;
            }
            if (InventoryActions.swapMenu(player, InventoryActions.menuSlot(slot), CHEST_MENU, AntiCheat.grimInventory())) module.target = null;
        } else {
            if (!wearsElytra) {
                module.target = null;
                return;
            }
            int slot = bestChestplate(player);
            if (slot < 0) {
                ChatUtil.sendError("ChestSwap: no chestplate in your inventory");
                module.target = null;
                return;
            }
            if (InventoryActions.swapMenu(player, InventoryActions.menuSlot(slot), CHEST_MENU, AntiCheat.grimInventory())) {
                module.target = null;
                module.keepsChestplate = true;
            }
        }
    }

    /** The inventory slot of the elytra with the most durability left, not one about to break; -1 for none. */
    public static int bestElytra(LocalPlayer player) {
        int best = -1;
        int bestLeft = 1;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.is(Items.ELYTRA)) continue;
            int left = stack.getMaxDamage() - stack.getDamageValue();
            if (left > bestLeft) {
                best = slot;
                bestLeft = left;
            }
        }
        return best;
    }

    /** The inventory slot of the chestplate with the most armor and toughness, then durability; -1 for none. */
    public static int bestChestplate(LocalPlayer player) {
        int best = -1;
        double bestScore = 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.isEmpty() || stack.is(Items.ELYTRA) || player.getEquipmentSlotForItem(stack) != EquipmentSlot.CHEST) continue;
            double score = 1;
            for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
                if (entry.attribute().is(Attributes.ARMOR) || entry.attribute().is(Attributes.ARMOR_TOUGHNESS)) score += entry.modifier().amount() * 1000;
            }
            if (stack.isDamageableItem()) score += stack.getMaxDamage() - stack.getDamageValue();
            if (score > bestScore) {
                best = slot;
                bestScore = score;
            }
        }
        return best;
    }
}
