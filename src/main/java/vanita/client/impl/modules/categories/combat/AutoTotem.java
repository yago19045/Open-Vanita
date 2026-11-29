package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.event.Priority;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.CrystalDamage;
import vanita.client.impl.util.combat.CrystalSpots;
import vanita.client.impl.util.combat.TotemRules;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Keeps the offhand filled: a totem in danger (low health, a lethal crystal, a lethal fall), a golden apple while you
 * hold use with a chosen item (a sword, a pickaxe or a crystal), otherwise the Mode item. The first TickEvent listener, so nothing else has acted this tick
 * and Grim's packet order rules leave the offhand swap free.
 */
@AutoService(Module.class)
public class AutoTotem extends Module {
    /** Enemies this close make the possible crystal spots count. */
    private static final double ENEMY_RANGE = 12.0;
    /** How far a base can be from you, and from an enemy's eye, for its crystal to count. */
    private static final double ENEMY_REACH = 6.0;
    /** Gliding: ticks of the current motion checked for a crash. */
    private static final int ELYTRA_TICKS = 5;
    /**
     * After a lethal crystal or a pop the totem stays this long, even once the crystal is gone. Future's is a few ticks
     * (fight log: the crystal is back 3-5 ticks after each totem swap, and it never stays in for a second): a longer
     * hold left no offhand crystal to place for one to five seconds after every hit.
     */
    static final long HOLD_MS = 200;
    /** How long a sent swap may go unconfirmed before it counts as lost, on top of the round trip. */
    static final long CONFIRM_MS = 400;
    /** Vanilla's EntityEvent for a totem pop. */
    private static final byte TOTEM_POP = 35;

    public final EnumSetting<TotemRules.Kind> mode = enm("Mode", "The item kept in the offhand out of danger", TotemRules.Kind.Totem);
    public final BooleanSetting gappleBind = bool("GappleBind", "Holding use with a chosen item in the main hand puts a golden apple in the offhand", true);
    public final BooleanSetting bindCrystal = bool("Crystal", "While you hold an end crystal", false).in(gappleBind);
    public final BooleanSetting bindPickaxe = bool("Pickaxe", "While you hold a pickaxe", false).in(gappleBind);
    public final BooleanSetting swapBack = bool("SwapBack", "The offhand item comes back once you let go of use; off, the golden apple stays until a totem is needed", true).in(gappleBind);
    public final BooleanSetting bindSword = bool("Sword", "While you hold a sword", true).in(gappleBind);
    public final BooleanSetting health = bool("Health", "Danger when health, without absorption, is at or under SafeHealth", true);
    public final NumberSetting safeHealth = num("SafeHealth", "Health that counts as danger; absorption does not count", 1, 36, 16, 0.5, null, null).in(health);
    public final BooleanSetting crystal = bool("Crystal", "Danger when a placed crystal would kill you", true);
    public final BooleanSetting predict = bool("Predict", "Also danger when a crystal an enemy could place would kill you; off, like Future, the crystal stays in the offhand until a lethal one is really placed", false).in(crystal);
    public final BooleanSetting fall = bool("Fall", "Danger when a fall or an elytra crash would kill you", true);
    public final NumberSetting delay = num("Delay", "Ticks between swaps to a crystal or a gapple; a totem swap never waits", 0, 20, 0, 1, null, null);
    public final NumberSetting hotbarSlot = num("HotbarSlot", "Keeps a totem in this hotbar slot while you stand still, so it can reach the offhand while you move", 0, 9, 0, 1, "Off", null);

    private static AutoTotem INSTANCE;

    /** Ticks left before a swap to a crystal or a gapple. */
    private int wait;
    /** What the offhand should hold, as of this tick's act. */
    private TotemRules.Kind wanted;
    /** Until when the totem is held after a lethal crystal or a pop (see HOLD_MS). */
    private long holdUntil;
    /** Until when the last swap is on its way (see confirmDeadline). */
    private long confirmUntil;
    /** SwapBack off: the GappleBind golden apple stays in the offhand after use is let go. */
    private boolean keepGapple;

    public AutoTotem() {
        super("AutoTotem", "Keeps a totem or your chosen item in the offhand", Category.COMBAT);
        listen(TickEvent.class, Priority.HIGHEST, e -> act(true));
        listen(PacketEvent.Receive.class, this::onReceive);
        INSTANCE = this;
    }

    /**
     * MainHand: the offhand has what AutoTotem wants (or AutoTotem is off), so a totem may go elsewhere. The offhand
     * always comes first.
     */
    public static boolean offhandSettled(LocalPlayer player) {
        AutoTotem module = INSTANCE;
        if (module == null || !module.isEnabled()) return true;
        return module.wanted == null || matches(player.getOffhandItem(), module.wanted);
    }

    /** A crystal or a fall would kill you now (MainHand's Lethal). */
    public static boolean lethal(LocalPlayer player) {
        float hp = player.getHealth() + player.getAbsorptionAmount();
        return fallLethal(player, hp) || crystalLethal(player, hp, true);
    }

    /** The most a placed crystal within 12 blocks would deal you now (Hachimi's MainHand Lethal). */
    public static float crystalDamage(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        float most = 0;
        for (EndCrystal placed : MC.level.getEntitiesOfClass(EndCrystal.class, box.inflate(12))) {
            if (!placed.isAlive() || player.distanceToSqr(placed) > 144) continue;
            most = Math.max(most, CrystalDamage.damage(player, box, placed.position(), MC.level));
        }
        return most;
    }

    /** The fall, or an elytra crash, would kill you now (MainHand's Fall). */
    public static boolean fallKills(LocalPlayer player) {
        return fallLethal(player, player.getHealth() + player.getAbsorptionAmount());
    }

    @Override
    public void onEnable() {
        wait = 0;
        holdUntil = 0L;
        confirmUntil = 0L;
        keepGapple = false;
    }

    /**
     * Network thread. Like Mio, a pop or a lethal crystal spawning does not wait for the next tick: the swap is queued
     * for the client thread at once, ahead of the packet's own handling.
     */
    private void onReceive(PacketEvent.Receive event) {
        switch (event.packet()) {
            case ClientboundEntityEventPacket pop when pop.getEventId() == TOTEM_POP -> MC.execute(() -> popped(pop));
            case ClientboundAddEntityPacket add when add.getType() == EntityTypes.END_CRYSTAL ->
                    MC.execute(() -> crystalSpawned(new Vec3(add.getX(), add.getY(), add.getZ())));
            case ClientboundContainerSetSlotPacket slot when slot.getContainerId() == 0 && slot.getSlot() == InventoryMenu.SHIELD_SLOT ->
                    confirm(slot.getItem());
            case ClientboundContainerSetContentPacket content when content.containerId() == 0 ->
                    confirm(content.items().get(InventoryMenu.SHIELD_SLOT));
            default -> {
            }
        }
    }

    /** The server's offhand holds what was asked for, so the swap landed. */
    private void confirm(ItemStack offhand) {
        MC.execute(() -> {
            if (wanted != null && matches(offhand, wanted)) confirmUntil = 0L;
        });
    }

    /** Our totem popped: the slot update is still on its way, so the used totem goes now and a new one follows. */
    private void popped(ClientboundEntityEventPacket pop) {
        LocalPlayer player = MC.player;
        if (!isEnabled() || player == null || MC.level == null || pop.getEntity(MC.level) != player) return;
        if (player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) player.getOffhandItem().shrink(1);
        else if (player.getMainHandItem().is(Items.TOTEM_OF_UNDYING)) player.getMainHandItem().shrink(1);
        // The pop used up the server's offhand: whatever was on its way has landed, and a new totem has to go.
        confirmUntil = 0L;
        hold();
        act(false);
    }

    /** A crystal that would kill you appeared: the totem goes in before it is hit. */
    private void crystalSpawned(Vec3 center) {
        LocalPlayer player = MC.player;
        if (!isEnabled() || !crystal.get() || player == null || MC.level == null) return;
        if (center.distanceToSqr(player.position()) > CrystalSpots.EXPLOSION_REACH * CrystalSpots.EXPLOSION_REACH) return;
        float hp = player.getHealth() + player.getAbsorptionAmount();
        if (!TotemRules.lethal(CrystalDamage.damage(player, player.getBoundingBox(), center, MC.level), hp)) return;
        hold();
        act(false);
    }

    private void hold() {
        holdUntil = System.currentTimeMillis() + HOLD_MS;
    }

    /**
     * Until when a swap sent at {@code now} is given time to be confirmed. The F-key swap trades both slots, so a
     * second one sent while the server's older "offhand empty" updates arrive takes the totem back out (fight log: four
     * swaps in 450 ms and a death with five totems left).
     */
    static long confirmDeadline(long now, int ping) {
        return now + CONFIRM_MS + 2L * Math.max(ping, 0);
    }

    /** The totem is still held from a recent lethal crystal or pop. */
    static boolean holding(long holdUntil, long now) {
        return now < holdUntil;
    }

    /**
     * Start of the tick, before every other TickEvent listener ({@code tick}), or at once on a pop or a lethal crystal
     * spawn. Only the tick counts Delay down.
     */
    private void act(boolean tick) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        // Like Replenish and AutoExp: Delay N leaves N whole ticks between two swaps.
        boolean delayed = wait > 0;
        if (delayed && tick) wait--;
        boolean bind = gappleBind.get() && MC.gui.screen() == null && MC.options.keyUse.isDown() && bindItem(player.getMainHandItem());
        if (bind) keepGapple = !swapBack.get();
        else if (keepGapple && gappleBind.get() && matches(player.getOffhandItem(), TotemRules.Kind.Gapple)) bind = true;
        else keepGapple = false;
        // With Mode Totem and no GappleBind hold the answer is a totem either way: skip the danger checks.
        boolean danger = (mode.get() != TotemRules.Kind.Totem || bind) && inDanger(player);
        // The hold keeps the totem over the Mode item, not over a GappleBind hold: eating after a pop stays possible.
        if (!danger && !bind && holding(holdUntil, System.currentTimeMillis())) danger = true;
        wanted = TotemRules.pick(danger, bind, mode.get(), available(player, TotemRules.Kind.Totem),
                available(player, TotemRules.Kind.Crystal), available(player, TotemRules.Kind.Gapple));
        if (wanted == null || matches(player.getOffhandItem(), wanted)) {
            if (!danger) stock(player);
            return;
        }
        // A totem never waits: after a pop you are often eating.
        boolean urgent = wanted == TotemRules.Kind.Totem;
        if (!urgent && (delayed || player.isUsingItem() || HotbarSwap.pending())) return;
        long now = System.currentTimeMillis();
        if (now < confirmUntil) return;
        if (move(player, wanted)) {
            wait = delay.getInt();
            confirmUntil = confirmDeadline(now, ping(player));
        }
    }

    /** GappleBind: the main hand holds one of the chosen items. */
    private boolean bindItem(ItemStack main) {
        return bindSword.get() && main.is(ItemTags.SWORDS)
                || bindPickaxe.get() && main.is(ItemTags.PICKAXES)
                || bindCrystal.get() && main.is(Items.END_CRYSTAL);
    }

    // ---- Danger ----

    private boolean inDanger(LocalPlayer player) {
        float hp = player.getHealth() + player.getAbsorptionAmount();
        if (health.get() && TotemRules.lowHealth(player.getHealth(), safeHealth.getFloat())) return true;
        if (fall.get() && fallLethal(player, hp)) return true;
        if (!crystal.get() || !crystalLethal(player, hp, predict.get())) return false;
        hold();
        return true;
    }

    /** A placed crystal kills, or, with {@code predict}, a base near you and an enemy would hold one that kills. */
    private static boolean crystalLethal(LocalPlayer player, float hp, boolean predict) {
        AABB box = player.getBoundingBox();
        for (EndCrystal placed : MC.level.getEntitiesOfClass(EndCrystal.class, box.inflate(CrystalSpots.EXPLOSION_REACH))) {
            if (TotemRules.lethal(CrystalDamage.damage(player, box, placed.position(), MC.level), hp)) return true;
        }
        if (!predict) return false;
        List<Vec3> eyes = enemyEyes(player);
        if (eyes.isEmpty()) return false;
        for (BlockPos base : CrystalSpots.bases(player, MC.level, ENEMY_REACH, e -> false)) {
            if (!reached(eyes, base)) continue;
            Vec3 center = CrystalSpots.crystalCenter(base);
            if (!TotemRules.lethal(CrystalDamage.maxDamage(player, box, center), hp)) continue;
            if (TotemRules.lethal(CrystalDamage.damage(player, box, center, MC.level), hp)) return true;
        }
        return false;
    }

    /** The eyes of the living enemies within ENEMY_RANGE: not you, not spectators, not friends. FakePlayer counts. */
    private static List<Vec3> enemyEyes(LocalPlayer player) {
        List<Vec3> eyes = new ArrayList<>();
        for (Player other : MC.level.players()) {
            if (other == player || !other.isAlive() || other.isSpectator()) continue;
            if (Manager.FRIEND.contains(other.getGameProfile().name()) || player.distanceTo(other) > ENEMY_RANGE) continue;
            eyes.add(other.getEyePosition());
        }
        return eyes;
    }

    /** Some enemy's eye is within ENEMY_REACH of the base block's closest point. */
    private static boolean reached(List<Vec3> eyes, BlockPos base) {
        AABB block = new AABB(base);
        for (Vec3 eye : eyes) {
            if (block.distanceToSqr(eye) <= ENEMY_REACH * ENEMY_REACH) return true;
        }
        return false;
    }

    /** The landing, or an elytra crash in the next ELYTRA_TICKS, kills. Slow Falling never counts. */
    private static boolean fallLethal(LocalPlayer player, float hp) {
        if (player.hasEffect(MobEffects.SLOW_FALLING)) return false;
        Vec3 motion = player.getDeltaMovement();
        if (player.isFallFlying()) {
            AABB box = player.getBoundingBox();
            for (int tick = 1; tick <= ELYTRA_TICKS; tick++) {
                if (MC.level.noBlockCollision(player, box.move(motion.scale(tick - 1)).expandTowards(motion))) continue;
                if (TotemRules.lethal(TotemRules.wallDamage(motion.horizontalDistance()), hp)) return true;
                return motion.y < 0 && landingLethal(player, hp);
            }
            return false;
        }
        return !player.onGround() && !player.onClimbable() && motion.y < 0 && landingLethal(player, hp);
    }

    /** The fall from here to the ground under the feet kills. Water or no ground below means no fall damage. */
    private static boolean landingLethal(LocalPlayer player, float hp) {
        BlockPos ground = ground(player);
        if (ground == null) return false;
        BlockState state = MC.level.getBlockState(ground);
        double top = ground.getY() + state.getCollisionShape(MC.level, ground).max(Direction.Axis.Y);
        double distance = player.fallDistance + (player.getY() - top);
        double multiplier = player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
        // SpeleothemBlock.fallOn: an upward tip adds 2.5 blocks to the fall and doubles the damage.
        if (state.is(Blocks.POINTED_DRIPSTONE) && state.getValue(SpeleothemBlock.TIP_DIRECTION) == Direction.UP
                && state.getValue(SpeleothemBlock.THICKNESS) == SpeleothemThickness.TIP) {
            distance += 2.5;
            multiplier *= 2.0;
        }
        float damage = TotemRules.fallDamage(distance, player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE), multiplier);
        return TotemRules.lethal(damage, hp);
    }

    /**
     * The first block under the feet whose collision top is not above them. Null when there is none or when you land
     * in water, which resets the fall: a water cell with no collision shape, or water rising over the landing block's
     * top. Lava does not reset it (it only halves the fall each tick, before the landing move), so the scan goes on.
     */
    private static BlockPos ground(LocalPlayer player) {
        BlockPos.MutableBlockPos pos = player.blockPosition().mutable();
        for (int bottom = MC.level.getMinY(); pos.getY() >= bottom; pos.move(Direction.DOWN)) {
            FluidState fluid = MC.level.getFluidState(pos);
            boolean water = fluid.is(FluidTags.WATER);
            VoxelShape shape = MC.level.getBlockState(pos).getCollisionShape(MC.level, pos);
            if (shape.isEmpty()) {
                if (water) return null;
                continue;
            }
            double top = pos.getY() + shape.max(Direction.Axis.Y);
            if (top > player.getY() + 1.0E-6) continue;
            // Entity checks fluids against its box deflated by 0.001: water must rise that far over the top to count.
            return water && pos.getY() + fluid.getHeight(MC.level, pos) > top + 0.001 ? null : pos.immutable();
        }
        return null;
    }

    // ---- Items and moves ----

    private static int ping(LocalPlayer player) {
        var info = MC.getConnection() == null ? null : MC.getConnection().getPlayerInfo(player.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    /**
     * Puts {@code wanted} in the offhand: a main inventory stack by one click when a click can go now (it keeps the
     * hotbar's stacks for when you move), otherwise a hotbar stack by the F-key swap. False when neither can go now.
     */
    private boolean move(LocalPlayer player, TotemRules.Kind wanted) {
        return InventoryActions.forTotem(() -> moveNow(player, wanted));
    }

    private boolean moveNow(LocalPlayer player, TotemRules.Kind wanted) {
        Inventory inventory = player.getInventory();
        int main = find(inventory, wanted, Inventory.SELECTION_SIZE, Inventory.INVENTORY_SIZE);
        int hotbar = find(inventory, wanted, 0, Inventory.SELECTION_SIZE);
        boolean grim = AntiCheat.grimInventory();
        // The server undid every click while you moved and ate (fight log): a hotbar totem goes by the F-key swap first.
        boolean clickRisky = player.isUsingItem() || !InventoryActions.still(player);
        if (wanted == TotemRules.Kind.Totem && clickRisky && hotbar >= 0 && InventoryActions.offhandSwap(player, hotbar)) return true;
        if (main >= 0 && InventoryActions.canClick(player, grim)) {
            stopUse(player, wanted);
            return InventoryActions.clickSwap(player, main, Inventory.SLOT_OFFHAND, grim);
        }
        if (hotbar < 0) return false;
        if (InventoryActions.offhandSwap(player, hotbar)) return true;
        // The F-key swap waits for a tick free of hits and places (PacketOrder); a click does not, so a hotbar
        // totem goes by click when one can go (always without AntiCheat Inventory Grim).
        if (!InventoryActions.canClick(player, grim)) return false;
        stopUse(player, wanted);
        return InventoryActions.clickSwap(player, hotbar, Inventory.SLOT_OFFHAND, grim);
    }

    /**
     * The server undid every totem click sent while you ate, so the client showed a totem the server never had and
     * you died on one pop. Releasing the use goes first; holding use starts eating again afterwards.
     */
    private static void stopUse(LocalPlayer player, TotemRules.Kind wanted) {
        if (TotemRules.stopUseFirst(wanted, player.isUsingItem())) MC.gameMode.releaseUsingItem(player);
    }

    /** HotbarSlot: while you stand still, a totem from the main inventory goes to that hotbar slot. */
    private void stock(LocalPlayer player) {
        int slot = hotbarSlot.getInt() - 1;
        if (slot < 0 || player.isUsingItem() || HotbarSwap.pending() || !InventoryActions.still(player)) return;
        Inventory inventory = player.getInventory();
        if (inventory.getItem(slot).is(Items.TOTEM_OF_UNDYING)) return;
        int main = first(inventory, Items.TOTEM_OF_UNDYING, Inventory.SELECTION_SIZE, Inventory.INVENTORY_SIZE);
        if (main >= 0) InventoryActions.clickSwap(player, main, slot, AntiCheat.grimInventory());
    }

    /** The offhand or any inventory slot holds {@code kind}. */
    private static boolean available(LocalPlayer player, TotemRules.Kind kind) {
        return matches(player.getOffhandItem(), kind) || find(player.getInventory(), kind, 0, Inventory.INVENTORY_SIZE) >= 0;
    }

    private static boolean matches(ItemStack stack, TotemRules.Kind kind) {
        return switch (kind) {
            case Totem -> stack.is(Items.TOTEM_OF_UNDYING);
            case Crystal -> stack.is(Items.END_CRYSTAL);
            case Gapple -> stack.is(Items.ENCHANTED_GOLDEN_APPLE) || stack.is(Items.GOLDEN_APPLE);
        };
    }

    /** The first slot in [from, to) holding {@code kind}; for Gapple an enchanted golden apple first. -1 for none. */
    private static int find(Inventory inventory, TotemRules.Kind kind, int from, int to) {
        return switch (kind) {
            case Totem -> first(inventory, Items.TOTEM_OF_UNDYING, from, to);
            case Crystal -> first(inventory, Items.END_CRYSTAL, from, to);
            case Gapple -> {
                int enchanted = first(inventory, Items.ENCHANTED_GOLDEN_APPLE, from, to);
                yield enchanted >= 0 ? enchanted : first(inventory, Items.GOLDEN_APPLE, from, to);
            }
        };
    }

    private static int first(Inventory inventory, Item item, int from, int to) {
        for (int slot = from; slot < to; slot++) {
            if (inventory.getItem(slot).is(item)) return slot;
        }
        return -1;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
