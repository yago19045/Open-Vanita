package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Lets go of the bow once it has been pulled for Delay ticks, then sends another use so the server starts the next
 * pull while the button stays down. As in Mio, a crossbow that is still loading is left alone.
 */
@AutoService(Module.class)
public class AutoBowRelease extends Module {
    /** A bow pulled for fewer than 3 ticks fires nothing. */
    public final NumberSetting delay = num("Delay", "Ticks the bow is pulled before it shoots", 3, 20, 5, 1, null, null);

    public AutoBowRelease() {
        super("AutoBowRelease", "Shoots your bow automatically", Category.COMBAT);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        if (!player.isUsingItem() || player.getTicksUsingItem() < delay.getInt()) return;
        ItemStack using = player.getUseItem();
        if (!(using.getItem() instanceof ProjectileWeaponItem) || !hasArrows(player)) return;
        if (using.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(using)) return;
        // Stopping clears the used hand: read it first, or an offhand bow would send the main hand.
        InteractionHand hand = player.getUsedItemHand();
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        MC.gameMode.releaseUsingItem(player);
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level,
                sequence -> new ServerboundUseItemPacket(hand, sequence, yaw, pitch));
    }

    private static boolean hasArrows(LocalPlayer player) {
        if (player.getOffhandItem().getItem() instanceof ArrowItem) return true;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (inventory.getItem(slot).getItem() instanceof ArrowItem) return true;
        }
        return false;
    }
}
