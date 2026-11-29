package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import vanita.client.impl.event.events.KeyInputEvent;
import vanita.client.impl.event.events.MouseInputEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.combat.MainHandRules.Input;
import vanita.client.impl.modules.categories.combat.MainHandRules.Step;
import vanita.client.impl.modules.categories.combat.MainHandRules.Want;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.keyboard.Keybinding;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.PacketOrder;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Hachimi's MainHand. With Totem, hotbar TotemSlot keeps a totem, selected when you are in danger (health under
 * Health, a crystal bringing you there with Lethal, a deadly fall with Fall); SwitchBack gives you your slot back
 * once safe. TotemGap turns the slot into a gapple while you hold use on it (Always: even in danger). SwordGap and
 * PickaxeGap select a hotbar gapple while you hold use on a sword or a pickaxe; Crapple prefers a golden apple with
 * Absorption. GapSwitch selects a hotbar golden apple instead while you hold use on the totem slot and selects the
 * totem slot again when you let go. The Chorus bind puts a chorus fruit in the slot and selects it until you eat it. It runs after AutoTotem
 * and only moves an item once the offhand has what AutoTotem wants. Items only come from the main inventory, so the
 * rest of the hotbar stays as you set it.
 */
@AutoService(Module.class)
public class MainHand extends Module {
    public final BooleanSetting totem = bool("Totem", "Keeps a totem in your mainhand slot", false);
    public final NumberSetting health = num("Health", "The health to fall below before selecting the totem", 0, 36, 14, 0.5, null, null).withSuffix("hp");
    public final BooleanSetting crapple = bool("Crapple", "Uses a normal golden apple if Absorption is present", true);
    public final BooleanSetting swordGap = bool("SwordGap", "Selects a golden apple while you hold use on a sword", false);
    public final BooleanSetting pickaxeGap = bool("PickaxeGap", "Selects a golden apple while you hold use on a pickaxe", false);
    public final BooleanSetting switchBack = bool("SwitchBack", "Selects your old slot again once safe", true);
    public final BooleanSetting lethal = bool("Lethal", "Counts the damage of the crystals near you", false);
    public final BooleanSetting fall = bool("Fall", "Counts a deadly fall", false);
    public final NumberSetting totemSlot = num("TotemSlot", "The hotbar slot for the mainhand totem", totem::get, 1, 9, 1, 1, null, null);
    public final BooleanSetting totemGap = bool("TotemGap", "Puts a golden apple in the slot while you hold use on it", totem::get, true);
    public final BooleanSetting always = bool("Always", "TotemGap even in danger", () -> totem.get() && totemGap.get(), true);
    public final BooleanSetting gapSwitch = bool("GapSwitch", "Holding use on the totem slot selects a golden apple in your hotbar, and the totem slot again once you let go",
            () -> totem.get() && totemGap.get(), true);
    public final NumberSetting delay = num("Delay", "Time between two moves", 0, 2000, 150, 10, null, null).withSuffix("ms");
    public final BindSetting chorus = register(new BindSetting("Chorus", "Puts a chorus fruit in the slot and selects it", Keybinding.NONE_CODE));

    private Want want;
    private boolean gapMode;
    private boolean chorusMode;
    /** The slot to select again once safe, -1 for none. */
    private int previous = -1;
    private long lastMove;
    /** GapSwitch selected a golden apple: the totem slot to select again, -1 for none. */
    private int gapReturn = -1;

    public MainHand() {
        super("MainHand", "Automatically replenishes the item in your main hand", Category.COMBAT);
        listen(KeyInputEvent.class, event -> {
            if (event.action() == InputConstants.PRESS) onBind(Keybinding.ofKey(event.key()).code());
        });
        listen(MouseInputEvent.class, event -> {
            if (event.action() == InputConstants.PRESS) onBind(Keybinding.ofMouse(event.button()).code());
        });
    }

    private void onBind(int code) {
        if (chorus.getKey() == Keybinding.NONE_CODE || code != chorus.getKey() || MC.gui.screen() != null) return;
        chorusMode = !chorusMode;
    }

    @Override
    public void onEnable() {
        want = null;
        gapMode = false;
        chorusMode = false;
        previous = -1;
        gapReturn = -1;
    }

    /** TickEvent, after AutoTotem's (HIGHEST). */
    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || player.isCreative() || !player.isAlive()) return;
        Inventory inventory = player.getInventory();
        int slot = totemSlot.getInt() - 1;
        // Chorus mode lasts until the fruit is eaten (its cooldown starts), or there is none to eat.
        if (chorusMode && (player.getCooldowns().isOnCooldown(new ItemStack(Items.CHORUS_FRUIT)) || !has(inventory, Items.CHORUS_FRUIT))) chorusMode = false;

        float hp = player.getHealth() + player.getAbsorptionAmount();
        boolean danger = MainHandRules.danger(hp, health.getFloat(), lethal.get(), lethal.get() ? AutoTotem.crystalDamage(player) : 0,
                fall.get() && AutoTotem.fallKills(player), fall.get());
        boolean useDown = MC.gui.screen() == null && MC.options.keyUse.isDown();
        ItemStack main = player.getMainHandItem();
        if (gapSwitch(player, slot, danger, useDown, main)) return;
        boolean toolGap = (main.is(ItemTags.PICKAXES) && pickaxeGap.get()) || (main.is(ItemTags.SWORDS) && swordGap.get());
        Step step = MainHandRules.decide(new Input(danger, totem.get(), chorusMode, useDown, totemGap.get(), always.get(),
                inventory.getSelectedSlot() == slot, toolGap, main.is(Items.TOTEM_OF_UNDYING), interactTarget(player), gapMode));
        gapMode = step.gapMode();
        if (step.want() != null) want = step.want();

        if (step.selectSlot()) selectSlot(player, slot, chorusMode ? Want.CHORUS : Want.TOTEM);
        if (step.selectGap()) {
            int gap = hotbar(inventory, item(player, Want.GAPPLE));
            int old = inventory.getSelectedSlot();
            if (gap >= 0 && gap != old && select(gap)) previous = old;
        }
        if (step.switchBack() && previous >= 0 && select(previous)) previous = -1;

        if (!totem.get() || want == null || System.currentTimeMillis() - lastMove < delay.getInt()) return;
        Item item = item(player, want);
        if (inventory.getItem(slot).is(item) || !AutoTotem.offhandSettled(player)) return;
        boolean[] holds = new boolean[Inventory.INVENTORY_SIZE];
        for (int i = 0; i < holds.length; i++) holds[i] = inventory.getItem(i).is(item);
        int from = MainHandRules.source(holds, Inventory.SELECTION_SIZE);
        if (from < 0) return;
        if (InventoryActions.forTotem(() -> InventoryActions.clickSwap(player, from, slot, AntiCheat.grimInventory()))) {
            lastMove = System.currentTimeMillis();
            want = null;
        }
    }

    /**
     * GapSwitch: while use is held on the totem slot a hotbar golden apple is selected, and the totem slot comes back
     * when you let go. True while it holds the hand, so nothing else moves this tick.
     */
    private boolean gapSwitch(LocalPlayer player, int slot, boolean danger, boolean useDown, ItemStack main) {
        Inventory inventory = player.getInventory();
        int gap = hotbarGap(player);
        boolean mainIsGap = main.is(Items.GOLDEN_APPLE) || main.is(Items.ENCHANTED_GOLDEN_APPLE);
        MainHandRules.GapSwitch step = MainHandRules.gapSwitch(totem.get() && totemGap.get() && gapSwitch.get() && !chorusMode,
                useDown, inventory.getSelectedSlot() == slot, gapReturn >= 0, mainIsGap, gap >= 0, danger, always.get(), interactTarget(player));
        switch (step) {
            case SELECT -> {
                if (select(gap)) gapReturn = slot;
                return true;
            }
            case KEEP -> {
                return true;
            }
            case RETURN -> {
                if (inventory.getSelectedSlot() == gapReturn || select(gapReturn)) gapReturn = -1;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** The hotbar golden apple to eat: the kind Crapple picks, else the other kind. -1 for none. */
    private int hotbarGap(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        Item first = item(player, Want.GAPPLE);
        int gap = hotbar(inventory, first);
        if (gap >= 0) return gap;
        return hotbar(inventory, first == Items.GOLDEN_APPLE ? Items.ENCHANTED_GOLDEN_APPLE : Items.GOLDEN_APPLE);
    }

    /** Danger or chorus: the slot is selected when it already holds what it should and the server holds another. */
    private void selectSlot(LocalPlayer player, int slot, Want wanted) {
        Inventory inventory = player.getInventory();
        Item item = item(player, wanted);
        int serverSlot = ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$carriedIndex();
        if (serverSlot == slot || player.getMainHandItem().is(item) || !inventory.getItem(slot).is(item)) return;
        int old = inventory.getSelectedSlot();
        if (select(slot) && wanted == Want.TOTEM && switchBack.get() && old != slot) previous = old;
    }

    private static boolean select(int slot) {
        if (HotbarSwap.pending() || !PacketOrder.canChangeSlot()) return false;
        HotbarSwap.select(slot);
        return true;
    }

    private Item item(LocalPlayer player, Want wanted) {
        return switch (wanted) {
            case TOTEM -> Items.TOTEM_OF_UNDYING;
            case CHORUS -> Items.CHORUS_FRUIT;
            case GAPPLE, CRAPPLE -> {
                Inventory inventory = player.getInventory();
                Want kind = MainHandRules.gapple(crapple.get(), has(inventory, Items.GOLDEN_APPLE),
                        has(inventory, Items.ENCHANTED_GOLDEN_APPLE), player.hasEffect(MobEffects.ABSORPTION));
                yield kind == Want.CRAPPLE ? Items.GOLDEN_APPLE : Items.ENCHANTED_GOLDEN_APPLE;
            }
        };
    }

    /** Use would open the block you look at (a chest, a door): no gapple for that. */
    private static boolean interactTarget(LocalPlayer player) {
        return !player.isShiftKeyDown() && MC.hitResult instanceof BlockHitResult hit
                && MC.level.getBlockState(hit.getBlockPos()).getMenuProvider(MC.level, hit.getBlockPos()) != null;
    }

    private static boolean has(Inventory inventory, Item item) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            if (inventory.getItem(i).is(item)) return true;
        }
        return false;
    }

    private static int hotbar(Inventory inventory, Item item) {
        for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
            if (inventory.getItem(i).is(item)) return i;
        }
        return -1;
    }
}
