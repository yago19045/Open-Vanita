package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;

import java.util.function.Consumer;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's InventoryTweaks. FastMove: hold shift and the left button and drag the mouse over slots to shift-click
 * each. FastArmor: shift right-click armor to wear it, swapping out what you had on. XCarryTweaks: shift right-click
 * moves the stack into the crafting grid, for XCarry.
 */
@AutoService(Module.class)
public class InventoryTweaks extends Module {
    public final BooleanSetting fastMove = bool("FastMove", "Shift and drag over slots to move them all", true);
    public final BooleanSetting onlyContainer = bool("OnlyContainer", "FastMove only in chests and shulkers", false).in(fastMove);
    public final BooleanSetting fastArmor = bool("FastArmor", "Shift right-click swaps armor on", false);
    public final BooleanSetting xCarryTweaks = bool("XCarryTweaks", "Shift right-click puts the stack in the crafting grid", true);

    private Slot lastSlot;

    public InventoryTweaks() {
        super("InventoryTweaks", "Modifies your inventory actions", Category.PLAYER);
    }

    private static InventoryTweaks active() {
        InventoryTweaks module = Manager.MODULE.get(InventoryTweaks.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** MixinAbstractContainerScreen, mouseClicked: vanilla moves the clicked slot, the drag must not move it again. */
    public static void onScreenClick(Slot clicked) {
        InventoryTweaks module = active();
        if (module != null) module.lastSlot = clicked;
    }

    /**
     * MixinAbstractContainerScreen, mouseDragged: shift and left button dragged over a slot shift-click it once,
     * through the screen's own slotClicked so the creative inventory handles it too. Slots are told apart by
     * identity: the creative inventory's slots all have index 0.
     */
    public static boolean onScreenDrag(AbstractContainerScreen<?> screen, MouseButtonEvent event, Slot hovered, Consumer<Slot> quickMove) {
        InventoryTweaks module = active();
        LocalPlayer player = MC.player;
        if (module == null || player == null || !module.fastMove.get() || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        boolean shift = event.hasShiftDown() || InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        if (!shift) return false;
        if (module.onlyContainer.get() && !(screen instanceof ContainerScreen) && !(screen instanceof ShulkerBoxScreen)) return false;
        if (!screen.getMenu().getCarried().isEmpty()) return false;
        if (hovered == null || hovered == module.lastSlot || !hovered.hasItem()) return true;
        quickMove.accept(hovered);
        module.lastSlot = hovered;
        return true;
    }

    /** MixinMultiPlayerGameMode, handleContainerInput HEAD: true when the click was done another way. */
    public static boolean beforeClick(int containerId, int slot, int button, ContainerInput type, Player player) {
        InventoryTweaks module = active();
        if (module == null || MC.gameMode == null || player != MC.player || button != 1 || type != ContainerInput.QUICK_MOVE) return false;
        AbstractContainerMenu menu = player.containerMenu;
        if (!(menu instanceof InventoryMenu inventory) || slot < 0 || slot >= menu.slots.size()) return false;
        ItemStack stack = menu.getSlot(slot).getItem();
        if (module.fastArmor.get()) {
            EquipmentSlot equipment = player.getEquipmentSlotForItem(stack);
            if (equipment.isArmor() || stack.is(Items.ELYTRA)) {
                int armor = 8 - equipment.getIndex();
                if (armor != slot) {
                    swap(containerId, slot, armor, player);
                    return true;
                }
            }
        }
        if (module.xCarryTweaks.get() && slot > 4) {
            for (int i = 0; i < 4; i++) {
                if (!inventory.getCraftSlots().getItems().get(i).isEmpty()) continue;
                MC.gameMode.handleContainerInput(containerId, slot, 0, ContainerInput.PICKUP, player);
                MC.gameMode.handleContainerInput(containerId, i + 1, 0, ContainerInput.PICKUP, player);
                return true;
            }
        }
        return false;
    }

    private static void swap(int containerId, int a, int b, Player player) {
        MC.gameMode.handleContainerInput(containerId, a, 0, ContainerInput.PICKUP, player);
        MC.gameMode.handleContainerInput(containerId, b, 0, ContainerInput.PICKUP, player);
        if (!player.containerMenu.getCarried().isEmpty()) MC.gameMode.handleContainerInput(containerId, a, 0, ContainerInput.PICKUP, player);
    }
}
