package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.ListMode;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.ExpRules;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.PacketOrder;
import vanita.client.impl.util.player.Swings;
import vanita.client.mixin.LocalPlayerAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.util.HashSet;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Throws a splash or lingering potion of the list at your feet. AutoDisable turns it off after that one; without it,
 * it throws one of each potion kind found and waits to be turned off. Like AutoExp, the aim is on the use packet, so
 * no other module's aim holds the throw back; with Grim the movement packet must look down first. A hotbar potion is
 * thrown from a Silent swap (only the server's hand changes); one in the main inventory from an Alt swap.
 */
@AutoService(Module.class)
public class AutoPot extends Module {
    /** How long the potion stays in hand after the throw: Grim flags a slot change right after a use. */
    private static final long HOLD_MS = 150L;
    /** Ticks to wait for the aim before giving up. */
    private static final int TIMEOUT = 40;
    private static final int OFFHAND = -2;
    private static final int NONE = -1;
    /** There is a potion, in the main inventory, but no click can go this tick. */
    private static final int WAIT = -3;

    public final EnumSetting<ListMode> mode = enm("Mode", "WhiteList: only the list; BlackList: every potion but the list", ListMode.WhiteList);
    public final RegistryListSetting potions = potions("Potions", "Potions for Mode");
    public final BooleanSetting autoDisable = bool("AutoDisable", "Turns off after one potion; otherwise one of each kind", true);
    public final BooleanSetting inventory = bool("Inventory", "Also takes potions from the main inventory (Alt swap)", true);

    /** Potion kinds already thrown this time. */
    private final Set<Holder<Potion>> thrown = new HashSet<>();
    private int ticks;

    public AutoPot() {
        super("AutoPot", "Throws the potions you pick at your feet", Category.COMBAT);
    }

    @Override
    public void onEnable() {
        thrown.clear();
        ticks = 0;
        if (MC.player != null && source(MC.player) == NONE) {
            ChatUtil.sendError("No throwable potion of the list");
            disable();
        }
    }

    @Override
    public void onDisable() {
        thrown.clear();
        HotbarSwap.release(this);
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || !player.isAlive()) return;
        if (AntiCheat.movementSync() && source(player) != NONE) AimArbiter.request(this, AimArbiter.AUTO_EXP, player.getYRot(), 90f);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        if (!player.isAlive() || player.isSpectator()) {
            disable();
            return;
        }
        // A throw holds the hand for a moment; the next one waits until it went back.
        if (HotbarSwap.heldBy(this)) return;
        if (autoDisable.get() && !thrown.isEmpty()) {
            disable();
            return;
        }
        int slot = source(player);
        if (slot == NONE) {
            // Every kind is thrown: without AutoDisable it only waits. None thrown: the potions are gone.
            if (thrown.isEmpty()) {
                ChatUtil.sendError("No throwable potion of the list");
                disable();
            }
            return;
        }
        if (++ticks > TIMEOUT) {
            ChatUtil.sendError("Could not throw a potion");
            disable();
            return;
        }
        if (slot == WAIT || player.isUsingItem() || player.containerMenu != player.inventoryMenu) return;
        LocalPlayerAccessor sent = (LocalPlayerAccessor) player;
        if (HotbarSwap.pending() || !ExpRules.aimReady(AntiCheat.movementSync(), true, sent.vanita$getXRotLast())) return;
        float yaw = sent.vanita$getYRotLast();
        float pitch = ExpRules.throwPitch(AntiCheat.movementSync(), sent.vanita$getXRotLast());
        Holder<Potion> potion = potionOf(slot == OFFHAND ? player.getOffhandItem() : player.getInventory().getItem(slot));
        boolean[] used = {false};
        if (slot == OFFHAND) {
            used[0] = throwWith(player, InteractionHand.OFF_HAND, yaw, pitch);
        } else {
            int selected = player.getInventory().getSelectedSlot();
            SwapMode swap = slot < Inventory.SELECTION_SIZE ? SwapMode.Silent : SwapMode.Alt;
            // Grim flags a slot change after an attack or a use in the same tick (PacketOrderE): try next tick.
            if (swap == SwapMode.Silent && slot != selected && !PacketOrder.canChangeSlot()) return;
            boolean serverOnly = swap == SwapMode.Silent && slot != selected;
            if (!HotbarSwap.runHeld(this, swap, slot, HOLD_MS, AntiCheat.grimInventory(),
                    () -> used[0] = serverOnly ? throwFromServerHand(yaw, pitch) : throwWith(player, InteractionHand.MAIN_HAND, yaw, pitch))) return;
            HotbarSwap.block(this);
        }
        if (!used[0]) return;
        if (potion != null) thrown.add(potion);
        ticks = 0;
    }

    /** The first slot with a splash or lingering potion of the list not thrown yet: OFFHAND, a slot, WAIT or NONE. */
    private int source(LocalPlayer player) {
        if (wanted(player.getOffhandItem())) return OFFHAND;
        Inventory inv = player.getInventory();
        if (wanted(inv.getItem(inv.getSelectedSlot()))) return inv.getSelectedSlot();
        for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
            if (wanted(inv.getItem(slot))) return slot;
        }
        if (!inventory.get()) return NONE;
        for (int slot = Inventory.SELECTION_SIZE; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (wanted(inv.getItem(slot))) return InventoryActions.canClick(player, AntiCheat.grimInventory()) ? slot : WAIT;
        }
        return NONE;
    }

    private boolean wanted(ItemStack stack) {
        if (!stack.is(Items.SPLASH_POTION) && !stack.is(Items.LINGERING_POTION)) return false;
        Holder<Potion> potion = potionOf(stack);
        return potion != null && !thrown.contains(potion) && mode.get().allows(potions.contains(potion));
    }

    private static Holder<Potion> potionOf(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents == null ? null : contents.potion().orElse(null);
    }

    /** useItem with the given rotation (see AutoExp.throwWith). */
    private static boolean throwWith(LocalPlayer player, InteractionHand hand, float throwYaw, float throwPitch) {
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        player.setYRot(throwYaw);
        player.setXRot(throwPitch);
        InteractionResult result;
        try {
            result = MC.gameMode.useItem(player, hand);
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
        if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            Swings.use(player, hand);
        }
        return result.consumesAction();
    }

    /** Silent: the potion is only in the server's hand, so the use packet goes out by itself (see AutoExp). */
    private static boolean throwFromServerHand(float yaw, float pitch) {
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level,
                sequence -> new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, sequence, yaw, pitch));
        return true;
    }
}
