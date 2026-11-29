package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import vanita.client.impl.gui.kits.KitRoomScreen;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.kits.KitList;
import vanita.client.impl.management.managers.KitManager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ActionSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.player.RegearPlan;
import vanita.client.mixin.AbstractContainerScreenAccessor;

import java.util.List;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Fills the inventory to the active kit (.kit save/load) from an open shulker box or chest: items already in the
 * inventory go to their kit slots first, then the container tops up what is missing. Runs on its own when a shulker
 * box opens (Auto), or from the Regear button beside the container.
 */
@AutoService(Module.class)
public class AutoRegear extends Module {
    /** A container menu ends with the 27 main inventory slots and the 9 hotbar slots. */
    private static final int PLAYER_SLOTS = KitList.SLOTS;

    public final BooleanSetting auto = bool("Auto", "Regears as soon as a shulker box opens", true);
    public final BooleanSetting grim = bool("Grim", "Safe transaction pacing for Grim anticheat", true);
    public final BooleanSetting quickMove = bool("QuickMove", "Uses Shift-Click when possible", true);
    public final BooleanSetting autoClose = bool("AutoClose", "Closes container when regear finishes", false);
    public final NumberSetting delay = num("Delay", "Time between moves", 0, 500, 60, 5, null, null).withSuffix("ms");
    public final ActionSetting kitRoom = action("KitRoom", "Build or edit kits without having the items",
            () -> MC.gui.setScreen(new KitRoomScreen(MC.gui.screen())));

    private enum Stage { IDLE, PLACING, RETURNING }
    private Stage stage = Stage.IDLE;
    private RegearPlan.Move currentMove;

    /** The menu being regeared; null when idle. */
    private AbstractContainerMenu running;
    private long lastMove;

    public AutoRegear() {
        super("AutoRegear", "Fills your inventory to the active .kit from a shulker", Category.PLAYER);
        ScreenEvents.AFTER_INIT.register(this::onScreenInit);
    }

    private void onScreenInit(Minecraft client, Screen screen, int width, int height) {
        if (!isEnabled() || !(screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen)) return;
        AbstractContainerScreen<?> container = (AbstractContainerScreen<?>) screen;
        AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) container;
        Screens.getWidgets(screen).add(Button.builder(Component.literal("Regear"), b -> start(container.getMenu()))
                .bounds(panel.vanita$leftPos() + panel.vanita$imageWidth() + 4, panel.vanita$topPos(), 50, 16).build());
        if (auto.get() && screen instanceof ShulkerBoxScreen) start(container.getMenu());
    }

    private void start(AbstractContainerMenu menu) {
        if (Manager.KIT.activeSlots().isEmpty()) {
            ChatUtil.sendError("No kit loaded: build your inventory and " + Manager.COMMAND.getPrefix() + "kit save <name>");
            return;
        }
        running = menu;
    }

    @Override
    public void onDisable() {
        running = null;
        stage = Stage.IDLE;
        currentMove = null;
    }

    @Override
    public void onTick() {
        if (running == null) return;
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null || player.containerMenu != running) {
            running = null;
            stage = Stage.IDLE;
            currentMove = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastMove < delay.getInt()) return;

        int id = running.containerId;

        if (grim.get()) {
            if (stage == Stage.PLACING && currentMove != null) {
                MC.gameMode.handleContainerInput(id, currentMove.to(), 0, ContainerInput.PICKUP, player);
                if (!running.getCarried().isEmpty()) {
                    stage = Stage.RETURNING;
                } else {
                    stage = Stage.IDLE;
                    currentMove = null;
                }
                lastMove = now;
                return;
            } else if (stage == Stage.RETURNING && currentMove != null) {
                MC.gameMode.handleContainerInput(id, currentMove.from(), 0, ContainerInput.PICKUP, player);
                stage = Stage.IDLE;
                currentMove = null;
                lastMove = now;
                return;
            }
        }

        if (!running.getCarried().isEmpty()) return;

        Optional<List<String>> kit = Manager.KIT.activeSlots();
        int size = running.slots.size() - PLAYER_SLOTS;
        if (kit.isEmpty() || size <= 0) {
            running = null;
            stage = Stage.IDLE;
            currentMove = null;
            return;
        }
        RegearPlan.Stack[] container = new RegearPlan.Stack[size];
        for (int i = 0; i < size; i++) container[i] = stack(running.getSlot(i).getItem());
        RegearPlan.Stack[] inventory = new RegearPlan.Stack[PLAYER_SLOTS];
        for (int i = 0; i < PLAYER_SLOTS; i++) inventory[i] = stack(player.getInventory().getItem(i));
        RegearPlan.Move move = RegearPlan.next(kit.get(), inventory, container);
        if (move == null) {
            running = null;
            stage = Stage.IDLE;
            currentMove = null;
            ChatUtil.sendInfo("regear", "Regeared to " + ChatFormatting.AQUA + Manager.KIT.active().orElse("?"));
            if (autoClose.get()) {
                player.closeContainer();
            }
            return;
        }

        if (grim.get()) {
            if (quickMove.get() && move.from() < size) {
                MC.gameMode.handleContainerInput(id, move.from(), 0, ContainerInput.QUICK_MOVE, player);
                lastMove = now;
            } else {
                currentMove = move;
                stage = Stage.PLACING;
                MC.gameMode.handleContainerInput(id, move.from(), 0, ContainerInput.PICKUP, player);
                lastMove = now;
            }
        } else {
            MC.gameMode.handleContainerInput(id, move.from(), 0, ContainerInput.PICKUP, player);
            MC.gameMode.handleContainerInput(id, move.to(), 0, ContainerInput.PICKUP, player);
            if (!running.getCarried().isEmpty()) MC.gameMode.handleContainerInput(id, move.from(), 0, ContainerInput.PICKUP, player);
            lastMove = now;
        }
    }

    private static RegearPlan.Stack stack(ItemStack stack) {
        if (stack.isEmpty()) return RegearPlan.Stack.EMPTY;
        return new RegearPlan.Stack(KitManager.key(stack), ItemStack.hashItemAndComponents(stack), stack.getCount(), stack.getMaxStackSize());
    }
}
