package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's ItemSaver: a tool at 10% durability or less stops mining and the hotbar moves on to the next safe slot. */
@AutoService(Module.class)
public class ItemSaver extends Module {
    public ItemSaver() {
        super("ItemSaver", "Keeps your tools from breaking", Category.PLAYER);
    }

    /** MixinMultiPlayerGameMode, start and continue mining: true holds the hit back after moving off the tool. */
    public static boolean blocksMining() {
        ItemSaver module = Manager.MODULE.get(ItemSaver.class);
        LocalPlayer player = MC.player;
        if (module == null || !module.isEnabled() || player == null || !MC.options.keyAttack.isDown()) return false;
        Inventory inventory = player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (safe(inventory.getItem(selected))) return false;
        for (int i = 1; i < Inventory.getSelectionSize(); i++) {
            int slot = (selected + i) % Inventory.getSelectionSize();
            if (safe(inventory.getItem(slot))) {
                inventory.setSelectedSlot(slot);
                break;
            }
        }
        return true;
    }

    public static boolean safe(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem() || stack.has(DataComponents.EQUIPPABLE) || stack.is(Items.ELYTRA)) return true;
        int max = stack.getMaxDamage();
        return (max - stack.getDamageValue()) * 100 / max > 10;
    }
}
