package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.CrystalDamage;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Disconnects you when a fight turns bad (Mio's AutoLog): low health (with Totems, only once you are out of them),
 * a crystal or a primed TNT minecart that would kill you, a player in render distance, a worn-out elytra or a low Y.
 * AutoReconnect is turned off so you stay out.
 */
@AutoService(Module.class)
public class AutoLog extends Module {
    /** Crystals within this distance (squared) are checked. */
    private static final double CRYSTAL_SQR = 128.0;
    private static final double TNT_RANGE = 4.0;

    public final NumberSetting health = num("Health", "Health at or under which you leave", 1, 20, 12, 1, null, null).withSuffix("hp");
    public final NumberSetting invincTimeout = num("InvincTimeout", "Waits this long after joining or respawning", 0.0, 4.0, 0.0, 0.1, null, null).withSuffix("s");
    public final BooleanSetting autoDisable = bool("AutoDisable", "Turns itself off once it disconnects you", true);
    public final BooleanSetting gearedOnly = bool("GearedOnly", "Only while you wear armor", false);
    public final BooleanSetting unfocusedOnly = bool("UnfocusedOnly", "Health only counts while the game is not focused", false);
    public final BooleanSetting onRender = bool("OnRender", "Leaves when a player who is not a friend is in render distance", false);
    public final BooleanSetting crystal = bool("Crystal", "Leaves when a crystal nearby would kill you", false);
    public final BooleanSetting tntMinecart = bool("TNTMinecart", "Leaves when a primed TNT minecart is next to you", false);
    public final BooleanSetting totems = bool("Totems", "Health only counts once you are down to TotemCount totems", false);
    public final NumberSetting totemCount = num("TotemCount", "Totems left", 0, 16, 1, 1, null, null).in(totems);
    public final BooleanSetting elytra = bool("Elytra", "Leaves when your elytra is about to break", false);
    public final NumberSetting durability = num("Durability", "Elytra durability", 1, 100, 5, 1, null, null).withSuffix("%").in(elytra);
    public final BooleanSetting assumeInventory = bool("AssumeInventory", "Not while a good elytra is in your inventory", false).in(elytra);
    public final BooleanSetting yLevel = bool("YLevel", "Leaves under a height", false);
    public final NumberSetting y = num("Y", "The height", -64, 320, 64, 1, null, null).in(yLevel);

    public AutoLog() {
        super("AutoLog", "Disconnects you when you are about to die", Category.COMBAT);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.getConnection() == null || player.isSpectator() || player.isCreative()) return;
        if (gearedOnly.get() && !armored(player)) return;
        if (elytra.get() && elytraWorn(player)) {
            leave("Your elytra is about to break!");
            return;
        }
        if (yLevel.get() && player.getY() < y.getDouble()) {
            leave("You are below Y " + y.getInt() + "!");
            return;
        }
        if (player.tickCount / 20.0 < invincTimeout.getDouble()) return;
        if (onRender.get()) {
            for (Player other : MC.level.players()) {
                if (other != player && !Manager.FRIEND.contains(other.getGameProfile().name())) {
                    leave(other.getGameProfile().name() + " entered your render distance!");
                    return;
                }
            }
        }
        float hp = player.getHealth() + player.getAbsorptionAmount();
        if (tntMinecart.get() && !MC.level.getEntitiesOfClass(MinecartTNT.class, player.getBoundingBox().inflate(TNT_RANGE), MinecartTNT::isPrimed).isEmpty()) {
            leave("A TNT minecart is about to blow you up!");
            return;
        }
        if (crystal.get()) {
            for (EndCrystal placed : MC.level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(12.0))) {
                if (player.distanceToSqr(placed) > CRYSTAL_SQR) continue;
                if (CrystalDamage.damage(player, player.getBoundingBox(), placed.position(), MC.level) >= hp) {
                    leave("A crystal is about to blow you up!");
                    return;
                }
            }
        }
        if (player.isRemoved() || (int) hp == 0) return;
        if (unfocusedOnly.get() && MC.isWindowActive()) return;
        if (totems.get() && totemCount(player) > totemCount.getInt()) return;
        if ((int) hp <= health.getInt()) leave("Your health is too low! (" + (int) hp + ")");
    }

    private void leave(String reason) {
        if (autoDisable.get()) disable();
        Module reconnect = Manager.MODULE.getModuleByName("AutoReconnect");
        if (reconnect != null) reconnect.disable();
        Connection connection = MC.getConnection().getConnection();
        connection.disconnect(Component.literal("[AutoLog] ").withStyle(ChatFormatting.RED)
                .append(Component.literal(reason).withStyle(ChatFormatting.GRAY)));
    }

    private static int totemCount(LocalPlayer player) {
        int count = player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) ? player.getOffhandItem().getCount() : 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(Items.TOTEM_OF_UNDYING)) count += stack.getCount();
        }
        return count;
    }

    /** The worn elytra is at or under Durability, and with AssumeInventory no better one is carried. */
    private boolean elytraWorn(LocalPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.is(Items.ELYTRA) || !chest.isDamageableItem() || percent(chest) > durability.getInt()) return false;
        if (!assumeInventory.get()) return true;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(Items.ELYTRA) && (!stack.isDamageableItem() || percent(stack) > durability.getInt())) return false;
        }
        return true;
    }

    private static float percent(ItemStack stack) {
        return (stack.getMaxDamage() - stack.getDamageValue()) * 100f / stack.getMaxDamage();
    }

    private static boolean armored(Player player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.isArmor() && !player.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }
}
