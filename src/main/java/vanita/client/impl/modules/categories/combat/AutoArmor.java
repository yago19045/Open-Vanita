package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.misc.ChestSwap;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.world.Holes;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Wears the best armor you carry (Mio's AutoArmor): armor and toughness first, then Protection (Blast Protection with
 * Blast, and always on the leggings), with Preferences for elytras, turtle shells, Thorns and going without a helmet.
 */
@AutoService(Module.class)
public class AutoArmor extends Module {
    /** Head to feet, with the inventory menu slot of each. */
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final double NONE = -1.0;
    /** A preferred piece beats any other. */
    private static final double PREFERRED = 9999.0;

    public final NumberSetting delay = num("Delay", "Time between two moves", 0, 500, 50, 5, null, null).withSuffix("ms");
    public final GroupSetting preferences = group("Preferences");
    public final BooleanSetting bindingCurse = bool("BindingCurse", "Also wears pieces with Curse of Binding", false).in(preferences);
    public final BooleanSetting blast = bool("Blast", "Blast Protection over Protection", true).in(preferences);
    public final BooleanSetting thorns = bool("Thorns", "Does not count Thorns against a piece", false).in(preferences);
    public final BooleanSetting elytra = bool("Elytra", "An elytra over a chestplate", false).in(preferences);
    public final BooleanSetting turtleShell = bool("TurtleShell", "A turtle shell over a helmet", false).in(preferences);
    public final BooleanSetting noHelmet = bool("NoHelmet", "Takes the helmet off", false).in(preferences);
    public final BooleanSetting onlySafe = bool("OnlySafe", "Only while you stand in a hole", () -> noHelmet.get(), false).in(preferences);
    public final BooleanSetting safe = bool("Safe", "Leaves pieces with little durability left alone", false);
    public final NumberSetting safeAmount = num("SafeAmount", "Durability a piece needs", 1, 100, 5, 1, null, null).withSuffix("%").in(safe);
    public final BooleanSetting inRange = bool("InRange", "Only with a player near", false);
    public final NumberSetting range = num("Range", "How near", 1, 16, 8, 0.5, null, null).withSuffix("m").in(inRange);
    public final BooleanSetting allowFriends = bool("AllowFriends", "Friends nearby do not count", true).in(inRange);

    private long lastMove;
    private long lastGlide;
    private boolean wasInHole;
    private long holeSince;

    public AutoArmor() {
        super("AutoArmor", "Wears the best armor in your inventory", Category.COMBAT);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || player.isCreative()) return;
        long now = System.currentTimeMillis();
        boolean inHole = Holes.inHole(MC.level, player);
        if (inHole != wasInHole) holeSince = now;
        wasInHole = inHole;
        if (!screenAllows(MC.gui.screen()) || now - lastMove < delay.getInt()) return;
        if (player.isFallFlying()) lastGlide = now;
        // An elytra just put on in the air goes on gliding.
        if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && !player.isFallFlying() && !player.onGround()
                && now - lastMove < 300 && now - lastGlide < 500) {
            MC.getConnection().send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            player.startFallFlying();
        }
        if (inRange.get() && !someoneNear(player)) return;
        for (int i = 0; i < ARMOR.length; i++) {
            EquipmentSlot slot = ARMOR[i];
            // The chest is ChestSwap's while it wears the elytra, and while the chestplate it put back stays on.
            if (slot == EquipmentSlot.CHEST && ChestSwap.ownsChest(player)) continue;
            ItemStack worn = player.getItemBySlot(slot);
            if (level(worn, Enchantments.BINDING_CURSE) > 0) continue;
            double bestScore = score(worn, slot);
            int best = -1;
            for (int inv = 0; inv < Inventory.INVENTORY_SIZE; inv++) {
                double score = score(player.getInventory().getItem(inv), slot);
                if (score > bestScore) {
                    bestScore = score;
                    best = inv;
                }
            }
            if (best >= 0 && bestScore != NONE) {
                if (InventoryActions.swapMenu(player, InventoryActions.menuSlot(best), armorMenu(i), AntiCheat.grimInventory())) lastMove = now;
                return;
            }
        }
        if (helmetOff()) {
            ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
            if (helmet.isEmpty() || level(helmet, Enchantments.BINDING_CURSE) > 0) return;
            if (InventoryActions.quickMove(player, armorMenu(0), AntiCheat.grimInventory())) lastMove = now;
        }
    }

    /** Inventory menu slot of ARMOR[i]: 5 the head to 8 the feet. */
    private static int armorMenu(int i) {
        return 5 + i;
    }

    private double score(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) return NONE;
        if (safe.get() && stack.isDamageableItem() && durability(stack) < safeAmount.getInt()) return NONE;
        if (!bindingCurse.get() && level(stack, Enchantments.BINDING_CURSE) > 0) return NONE;
        if (stack.is(Items.ELYTRA)) {
            if (slot != EquipmentSlot.CHEST || stack.getDamageValue() >= stack.getMaxDamage() - 1 || durability(stack) <= 1) return NONE;
            double score = elytra.get() ? PREFERRED : 1.0;
            return score + level(stack, Enchantments.UNBREAKING) + level(stack, Enchantments.MENDING);
        }
        if (MC.player.getEquipmentSlotForItem(stack) != slot) return NONE;
        if (slot == EquipmentSlot.HEAD && helmetOff()) return NONE;
        double armor = 0;
        double toughness = 0;
        for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (entry.attribute().is(Attributes.ARMOR)) armor += entry.modifier().amount();
            else if (entry.attribute().is(Attributes.ARMOR_TOUGHNESS)) toughness += entry.modifier().amount();
        }
        double score = (turtleShell.get() && stack.is(Items.TURTLE_HELMET) ? PREFERRED : 0) + armor * 10 + (int) toughness * 10;
        ResourceKey<Enchantment> protection = slot == EquipmentSlot.LEGS || blast.get() ? Enchantments.BLAST_PROTECTION : Enchantments.PROTECTION;
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : stack.getEnchantments().entrySet()) {
            Holder<Enchantment> enchantment = entry.getKey();
            if (enchantment.is(EnchantmentTags.CURSE)) continue;
            score += enchantment.is(protection) ? entry.getIntValue() * 3 : entry.getIntValue() * 0.1;
            if (enchantment.is(Enchantments.THORNS) && !thorns.get()) score -= entry.getIntValue();
        }
        return score;
    }

    private boolean helmetOff() {
        if (!noHelmet.get()) return false;
        return !onlySafe.get() || (wasInHole && System.currentTimeMillis() - holeSince >= 500);
    }

    private boolean someoneNear(LocalPlayer player) {
        for (Player other : MC.level.players()) {
            if (other == player || other.distanceTo(player) > range.getDouble()) continue;
            if (!allowFriends.get() || !Manager.FRIEND.contains(other.getGameProfile().name())) return true;
        }
        return false;
    }

    /** No screen, your own inventory, or a screen that is not a container. */
    private static boolean screenAllows(Screen screen) {
        return screen == null || !(screen instanceof AbstractContainerScreen<?>) || screen instanceof InventoryScreen;
    }

    private static float durability(ItemStack stack) {
        if (!stack.isDamageableItem()) return 100f;
        return (stack.getMaxDamage() - stack.getDamageValue()) * 100f / stack.getMaxDamage();
    }

    private static int level(ItemStack stack, ResourceKey<Enchantment> key) {
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : stack.getEnchantments().entrySet()) {
            if (entry.getKey().is(key)) return entry.getIntValue();
        }
        return 0;
    }
}
