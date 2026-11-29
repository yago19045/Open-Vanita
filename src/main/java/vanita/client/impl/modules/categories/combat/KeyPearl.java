package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.Swings;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Throws an ender pearl where you look and turns itself off (Mio's KeyPearl): bind it to a key. A pearl in the main
 * inventory is clicked into the hand and back. The PlaceModules with AutoDisable Pearl turn off as the pearl goes.
 */
@AutoService(Module.class)
public class KeyPearl extends Module {
    public final BooleanSetting noEntityTrace = bool("NoEntityTrace", "Does not throw while you look at an entity", true);
    public final BooleanSetting solid = bool("Solid", "Also throws while you look at a block", true);
    public final BooleanSetting disableOnElytra = bool("DisableOnElytra", "Does not throw while you fly with an elytra", false);
    public final BooleanSetting disableOnRiding = bool("DisableOnRiding", "Does not throw while you ride", false);

    public KeyPearl() {
        super("KeyPearl", "Throws an ender pearl", Category.COMBAT);
        drawn.set(false);
        listen(MotionEvent.class, this::onMotion);
    }

    @Override
    public void onEnable() {
        LocalPlayer player = MC.player;
        if (player == null) {
            disable();
            return;
        }
        boolean elytra = disableOnElytra.get() && !player.onGround() && player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
        if (elytra || (disableOnRiding.get() && player.getVehicle() != null)) disable();
    }

    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (!event.pre() || player == null || MC.gameMode == null) return;
        int slot = pearlSlot(player);
        boolean entity = noEntityTrace.get() && MC.hitResult instanceof EntityHitResult;
        if (slot < 0 || entity || player.isFallFlying() || player.getVehicle() != null) {
            disable();
            return;
        }
        if (!solid.get() && MC.hitResult instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS
                && !MC.level.getBlockState(hit.getBlockPos()).canBeReplaced()) {
            disable();
            return;
        }
        if (player.getCooldowns().isOnCooldown(player.getInventory().getItem(slot))) return;
        SwapMode mode = slot < Inventory.SELECTION_SIZE ? SwapMode.Silent : SwapMode.Alt;
        if (!HotbarSwap.run(mode, slot, () -> {
            MC.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            Swings.use(player, InteractionHand.MAIN_HAND);
        })) return;
        disable();
    }

    /** A hotbar pearl first, else one in the main inventory; -1 for none. */
    static int pearlSlot(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        if (player.getMainHandItem().is(Items.ENDER_PEARL)) return inventory.getSelectedSlot();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (inventory.getItem(slot).is(Items.ENDER_PEARL)) return slot;
        }
        return -1;
    }
}
