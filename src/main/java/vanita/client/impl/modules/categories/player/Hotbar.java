package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.setting.settings.ActionSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Keeps the hotbar laid out: each SlotN lists the items that belong in that slot, and whenever a slot holds something
 * else it gets one of them back, first from a hotbar slot where it is out of place, then from the main inventory.
 * Save takes the current hotbar as the layout. One swap click per move, never while you use an item or a screen is
 * open.
 */
@AutoService(Module.class)
public class Hotbar extends Module {
    public final NumberSetting delay = num("Delay", "Time between two moves", 0, 1000, 100, 10, null, null).withSuffix("ms");
    public final ActionSetting save = action("Save", "Takes your current hotbar as the layout", this::saveLayout);
    private final List<RegistryListSetting> slots = new ArrayList<>();

    private long lastMove;

    public Hotbar() {
        super("Hotbar", "Keeps the items of your hotbar in the slots you chose", Category.PLAYER);
        for (int i = 1; i <= Inventory.SELECTION_SIZE; i++) {
            slots.add(items("Slot" + i, "The items that belong in hotbar slot " + i + "; empty leaves the slot alone"));
        }
    }

    public RegistryListSetting slot(int index) {
        return slots.get(index);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || !player.isAlive() || player.isCreative()) return;
        if (MC.gui.screen() != null || player.isUsingItem() || HotbarSwap.pending()) return;
        if (System.currentTimeMillis() - lastMove < delay.getInt()) return;
        Inventory inventory = player.getInventory();
        String[] held = new String[Inventory.INVENTORY_SIZE];
        for (int i = 0; i < held.length; i++) held[i] = id(inventory.getItem(i));
        int[] move = nextMove(held, layout());
        if (move == null) return;
        if (InventoryActions.clickSwap(player, move[0], move[1], AntiCheat.grimInventory())) lastMove = System.currentTimeMillis();
    }

    private List<Set<String>> layout() {
        List<Set<String>> layout = new ArrayList<>(slots.size());
        for (RegistryListSetting slot : slots) layout.add(slot.get());
        return layout;
    }

    /** Save: every slot's list becomes the item in it now; an empty slot is left alone from then on. */
    private void saveLayout() {
        if (MC.player == null) return;
        Inventory inventory = MC.player.getInventory();
        for (int i = 0; i < slots.size(); i++) {
            RegistryListSetting slot = slots.get(i);
            slot.clear();
            String id = id(inventory.getItem(i));
            if (id != null) slot.add(id);
        }
        ChatUtil.sendInfo("Hotbar layout saved");
    }

    private static String id(ItemStack stack) {
        return stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /**
     * The next swap, as {from inventory slot, to hotbar slot}, or null when the hotbar is laid out. {@code held} is the
     * item id of each inventory slot (null for empty; 0-8 the hotbar), {@code layout} each hotbar slot's wanted ids. A
     * slot whose item is wanted there is never taken from, so every move fixes a slot for good.
     */
    static int[] nextMove(String[] held, List<Set<String>> layout) {
        for (int to = 0; to < layout.size(); to++) {
            Set<String> wanted = layout.get(to);
            if (wanted.isEmpty() || held[to] != null && wanted.contains(held[to])) continue;
            int from = source(held, layout, wanted, to);
            if (from >= 0) return new int[]{from, to};
        }
        return null;
    }

    /** A hotbar slot holding a wanted item out of place, else a main inventory slot holding one. -1 for none. */
    private static int source(String[] held, List<Set<String>> layout, Set<String> wanted, int to) {
        for (int from = 0; from < layout.size(); from++) {
            if (from == to || held[from] == null || !wanted.contains(held[from])) continue;
            if (!layout.get(from).contains(held[from])) return from;
        }
        for (int from = layout.size(); from < held.length; from++) {
            if (held[from] != null && wanted.contains(held[from])) return from;
        }
        return -1;
    }
}
