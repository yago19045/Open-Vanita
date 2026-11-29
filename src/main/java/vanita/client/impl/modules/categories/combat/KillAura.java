package vanita.client.impl.modules.categories.combat;

import vanita.client.impl.modules.categories.misc.MultiTask;
import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Phase;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AuraMath;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.TargetCircle;
import vanita.client.mixin.LivingEntityAccessor;

import java.awt.Color;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Hits the best target in reach. The target and the aim are picked in aiStep, the movement packet sent after it
 * carries the aim (AimArbiter), and the hit goes at the end of LocalPlayer.tick.
 */
@AutoService(Module.class)
public class KillAura extends Module {
    private static KillAura INSTANCE;

    /** Targets are picked this far past the reach, so the aim is already on them when they step in. */
    private static final double SEARCH_SLACK = 0.5;
    /** Vanilla's own adjustment when it reads the attack charge. */
    private static final float CHARGE_ADJUST = 0.5f;
    /** A mace hit only smashes past this fall. */
    private static final double SMASH_FALL = 3.0;
    /** Weak mobs are hit without waiting for the charge. */
    private static final float WEAK_HEALTH = 1.0f;
    private static final float WEAK_MAX_HEALTH = 4.0f;
    private static final long FADE_MS = 250L;
    private static final int TPS_SAMPLES = 5;
    /** The body heights, as a share of the box, that Range checks for a clear line. */
    private static final double[] SIGHT_HEIGHTS = {0.0, 0.5, 1.0};

    public enum Sorting { Distance, Crosshair, Health }
    public enum Weapon { None, Require, Swap }
    public enum Swap { Normal, SwapBack, Silent }
    public enum Mace { None, Breach, Density, Smart }
    public enum Style { Box, Circle }

    public final EnumSetting<Sorting> sorting = enm("Sorting", "Which target goes first: the closest, the nearest to your crosshair, or the weakest", Sorting.Distance);
    public final NumberSetting fov = num("Fov", "Only targets this many degrees off your own look", 10, 180, 180, 5, null, null).withSuffix("°");
    public final NumberSetting delay = num("Delay", "Attack charge to wait for; 1 is a full hit", 0.1, 1, 1, 0.05, null, null);
    public final NumberSetting range = num("Range", "Reach to targets you can see", 1, 6, 3, 0.1, null, null).withSuffix("b");
    public final NumberSetting wallRange = num("WallRange", "Reach to targets behind blocks", 0, 6, 3, 0.1, null, null).withSuffix("b");
    public final BooleanSetting tpsSync = bool("TPSSync", "Waits longer for the charge when the server lags", false);
    public final BooleanSetting rotate = bool("Rotate", "Faces the target in the packets only; the camera and movement stay yours", true);
    public final NumberSetting limit = num("Limit", "Rotate: starts facing the target only from this share of Delay", () -> this.rotate.get(), 0, 1, 0, 0.05, "None", null);

    public final GroupSetting weapons = group("Weapons");
    public final EnumSetting<Weapon> weapon = enm("Weapon", "Require: only with a weapon in hand. Swap: takes a sword or axe from the hotbar", Weapon.None).in(weapons);
    public final EnumSetting<Swap> swap = enm("Swap", "Normal keeps the weapon, SwapBack returns when there is no target, Silent returns right after the hit", () -> this.weapon.get() == Weapon.Swap, Swap.Normal).in(weapons);
    public final EnumSetting<Mace> mace = enm("Mace", "Hits armored targets with a mace from the hotbar: Breach, Density while falling, or Smart picks", Mace.None).in(weapons);
    public final BooleanSetting pauseEating = bool("PauseEating", "Silent swap: waits while you eat instead of swapping", true).in(weapons);
    public final BooleanSetting whileEating = bool("WhileEating", "Allows attacks while using an item with either hand", false);
    public final BooleanSetting shieldBreaker = bool("ShieldBreaker", "Breaks a raised shield with an axe from anywhere in the inventory, swapping only for that hit", false).in(weapons);
    public final BooleanSetting pingMargin = bool("PingMargin", "ShieldBreaker: counts a shield still raising as up if it will be by the time your hit arrives", shieldBreaker::get, true).in(weapons);

    public final GroupSetting targets = group("Targets");
    public final BooleanSetting players = bool("Players", "Other players; friends are skipped", true).in(targets);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Skips players with no armor", false).in(targets);
    public final BooleanSetting animals = bool("Animals", "Passive mobs and villagers", false).in(targets);
    public final BooleanSetting hostiles = bool("Hostiles", "Hostile mobs, and neutral ones that are angry", true).in(targets);
    public final BooleanSetting neutrals = bool("Neutrals", "Neutral mobs and piglins, even calm", false).in(targets);
    public final BooleanSetting crystals = bool("Crystals", "End crystals", false).in(targets);
    public final BooleanSetting projectiles = bool("Projectiles", "Projectiles that can be hit, like fireballs", false).in(targets);
    public final BooleanSetting ignoreNamed = bool("IgnoreNamed", "Skips mobs with a name tag", false).in(targets);

    public final BooleanSetting render = bool("Render", "Draws on the target", true);
    public final EnumSetting<Style> style = enm("Style", "Box: a box around the target. Circle: a ring gliding up and down it", Style.Box).in(render);
    public final ColorSetting fill = color("Fill", "Box fill colour", () -> style.get() == Style.Box, new Color(167, 123, 234, 50), true).in(render);
    public final ColorSetting outline = color("Outline", "Box outline colour", () -> style.get() == Style.Box, new Color(167, 123, 234, 255), true).in(render);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width", () -> style.get() == Style.Box, 0.5, 5, 1.5, 0.1, null, null).in(render);
    public final TargetCircle circle = new TargetCircle(this::register, render, () -> render.get() && style.get() == Style.Circle);

    private Entity target;
    /** The last target, kept to fade the box out. */
    private Entity shown;
    private int groundTicks;
    /** SwapBack: the slot to return to once there is no target. */
    private int swapBack = -1;
    private float fade;
    private long fadeTime;

    /** Network thread: the time between world time packets. */
    private final double[] tpsSamples = new double[TPS_SAMPLES];
    private int tpsCount, tpsIndex;
    private long lastTimePacket;
    private volatile double tps = 20.0;

    public KillAura() {
        super("KillAura", "Hits the entities around you", Category.COMBAT);
        INSTANCE = this;
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public void onEnable() {
        target = null;
        shown = null;
        groundTicks = 0;
        swapBack = -1;
        fade = 0f;
        fadeTime = System.currentTimeMillis();
        tpsCount = 0;
        tpsIndex = 0;
        lastTimePacket = 0L;
        tps = 20.0;
    }

    @Override
    public void onDisable() {
        LocalPlayer player = MC.player;
        if (player != null) returnSwap(player);
        target = null;
    }

    /** aiStep, before this tick's movement packet: picks the target and the aim the packet carries. */
    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) {
            target = null;
            return;
        }
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        boolean killed = target != null && !target.isAlive();
        if (killed || (weapon.get() == Weapon.Require && !holdsWeapon(player)) || player.containerMenu != player.inventoryMenu
                || (!whileEating.get() && player.isUsingItem()) || MultiTask.pausesAttacks(this)) {
            target = null;
            return;
        }
        target = find(player);
        if (target == null) {
            returnSwap(player);
            return;
        }
        shown = target;
        float needed = limit.getFloat() * delay.getFloat();
        if (rotate.get() && (needed <= 0f || charge(player) >= needed) && !AutoMace.engaged()) {
            float[] aim = aimAt(player, target);
            AimArbiter.request(this, AimArbiter.KILL_AURA, aim[0], aim[1]);
        }
    }

    /** KillAura while on, else null. */
    public static KillAura active() {
        KillAura module = INSTANCE;
        return module != null && module.isEnabled() ? module : null;
    }

    /** Whether KillAura would hit {@code entity} by its target settings, reach aside: AutoMace picks its dives with it. */
    public boolean accepts(LocalPlayer player, Entity entity) {
        return valid(player, entity);
    }

    /** MixinLocalPlayer, end of LocalPlayer.sendChanges: the aimed movement packet is out. */
    public static void afterTick() {
        KillAura module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        module.hit();
    }

    // ---- The hit ----

    private void hit() {
        LocalPlayer player = MC.player;
        if (target == null || player == null || MC.gameMode == null || Phase.aiming()) return;
        if (!whileEating.get() && player.isUsingItem()) return;
        // AutoMace is diving: its smash is the hit.
        if (AutoMace.engaged()) return;
        // AutoExp's bottle went out this tick: Grim cancels an attack after a use (PacketOrderI).
        if (AutoExp.threwThisTick()) return;
        // A higher-priority aim (Speedmine, AutoCrystal) is in this tick's packet: the hit would face the wrong way.
        if (rotate.get() && AimArbiter.outranked(this)) return;
        // The player moved this tick: the target has to still be valid and in reach.
        if (!valid(player, target) || reach(player, target) > (visible(player, target) ? range : wallRange).getDouble()) return;
        if (!ready(player, target)) return;
        // A shield takes the hit whatever it is: no point waiting for a crit.
        if (shieldBreak(player, target)) return;
        if (!critTiming(player, target)) return;

        Inventory inventory = player.getInventory();
        int original = inventory.getSelectedSlot();
        boolean silent = weapon.get() == Weapon.Swap && swap.get() == Swap.Silent;
        int weaponSlot = -1;
        if (weapon.get() == Weapon.Swap) {
            weaponSlot = weaponSlot(player);
            boolean eating = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
            if (weaponSlot != -1 && weaponSlot != original && eating && (!silent || pauseEating.get())) return;
            // Another module holds a swap (Speedmine): the hand is not KillAura's to change now.
            if (weaponSlot != -1 && weaponSlot != original && HotbarSwap.pending()) return;
            if (weaponSlot != -1 && weaponSlot != original) {
                HotbarSwap.select(weaponSlot);
                if (!silent) swapBack = original;
            }
        }

        int held = inventory.getSelectedSlot();
        int maceSlot = maceSlot(player);
        if (target instanceof LivingEntity living && !hasArmor(living)) maceSlot = -1;
        if (HotbarSwap.pending()) maceSlot = -1;

        // Unsprinted, so the hit can crit.
        boolean sprinting = player.isSprinting();
        if (sprinting) MC.getConnection().send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        if (maceSlot != -1) HotbarSwap.select(maceSlot);
        try {
            MC.gameMode.attack(player, target);
            Swings.attack(player);
        } finally {
            if (maceSlot != -1) HotbarSwap.select(held);
            if (silent && weaponSlot != -1) HotbarSwap.select(original);
            if (sprinting) MC.getConnection().send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        }
    }

    // ---- ShieldBreaker ----

    /**
     * Hits a shield that will block this hit with an axe, swapped in for the hit alone and swapped back right after:
     * a hotbar axe by selecting it, one in the inventory by the number-key swap. The shield is read now, at the hit,
     * so a shield lowered before it is hit with the usual weapon. True when the axe hit went out.
     */
    private boolean shieldBreak(LocalPlayer player, Entity entity) {
        if (!shieldBreaker.get() || !(entity instanceof Player other) || !blocks(player, other)) return false;
        if (player.getMainHandItem().is(ItemTags.AXES)) return false;
        int axe = axeSlot(player);
        if (axe == -1 || HotbarSwap.pending()) return false;
        if (player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND) return false;
        HotbarSwap.SwapMode mode = axe < Inventory.getSelectionSize() ? HotbarSwap.SwapMode.Silent : HotbarSwap.SwapMode.Alt;
        return HotbarSwap.run(mode, axe, () -> {
            MC.gameMode.attack(player, other);
            Swings.attack(player);
        });
    }

    /**
     * The target's shield will take a hit from where you stand when it reaches the server: raised (past its delay,
     * or with PingMargin past it by your ping's worth of ticks) and facing you within its blocking angle.
     */
    private boolean blocks(LocalPlayer player, Player other) {
        if (!other.isUsingItem()) return false;
        ItemStack used = other.getUseItem();
        BlocksAttacks blocking = used.get(DataComponents.BLOCKS_ATTACKS);
        if (blocking == null) return false;
        int margin = pingMargin.get() ? pingTicks(player) : 0;
        if (other.getTicksUsingItem() + margin < blocking.blockDelayTicks()) return false;
        // LivingEntity.applyItemBlocking: the angle between its look and you, flat, against the reduction's angle.
        Vec3 look = other.calculateViewVector(0.0F, other.getYHeadRot());
        Vec3 toYou = player.position().subtract(other.position());
        toYou = new Vec3(toYou.x, 0.0, toYou.z).normalize();
        double angle = Math.acos(Math.max(-1.0, Math.min(1.0, toYou.dot(look))));
        for (BlocksAttacks.DamageReduction reduction : blocking.damageReductions()) {
            if (angle <= Math.toRadians(reduction.horizontalBlockingAngle())) return true;
        }
        return false;
    }

    /** Your round trip in ticks, rounded up. */
    private static int pingTicks(LocalPlayer player) {
        if (MC.getConnection() == null) return 0;
        PlayerInfo info = MC.getConnection().getPlayerInfo(player.getUUID());
        return info == null ? 0 : (info.getLatency() + 49) / 50;
    }

    /** An axe in the hotbar first, then the main inventory; -1 when there is none. */
    private static int axeSlot(LocalPlayer player) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            if (player.getInventory().getItem(i).is(ItemTags.AXES)) return i;
        }
        return -1;
    }

    /** The charge is at Delay, or the target is a weak mob that dies to anything. */
    private boolean ready(LocalPlayer player, Entity entity) {
        if (!(entity instanceof Player) && entity instanceof LivingEntity living
                && health(living) <= WEAK_HEALTH && living.getMaxHealth() <= WEAK_MAX_HEALTH) {
            return true;
        }
        return charge(player) >= delay.getFloat();
    }

    /**
     * The charge of the item that makes the hit. Swapping to the weapon for the hit (Silent above all, where the
     * hand never keeps it) times the hit by the weapon's speed, not by whatever the hand holds.
     */
    private float charge(LocalPlayer player) {
        float adjust = CHARGE_ADJUST;
        if (tpsSync.get()) adjust -= (float) (20.0 - tps);
        int slot = weaponSlot(player);
        if (slot == -1 || slot == player.getInventory().getSelectedSlot()) return player.getAttackStrengthScale(adjust);
        double speed = AuraMath.swappedSpeed(player.getAttributeValue(Attributes.ATTACK_SPEED),
                attackSpeedBonus(player.getMainHandItem()), attackSpeedBonus(player.getInventory().getItem(slot)));
        return AuraMath.charge(((LivingEntityAccessor) player).vanita$attackStrengthTicker(), adjust, speed);
    }

    /** The item's flat attack speed bonus in the main hand; a sword's is -2.4. */
    private static double attackSpeedBonus(ItemStack stack) {
        double[] bonus = {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_SPEED) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                bonus[0] += modifier.amount();
            }
        });
        return bonus[0];
    }

    /** Swap: the sword or axe the hit is made with, or -1. */
    private int weaponSlot(LocalPlayer player) {
        if (weapon.get() != Weapon.Swap) return -1;
        return hotbar(player, s -> s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES));
    }

    /**
     * Holds the hit while going up in a jump, or on the tick of landing, so it lands as a crit on the way down.
     * Where a crit cannot happen (flying, water, ladders, levitation, not a mob) it never waits, nor with Criticals
     * Grim, which crits anywhere.
     */
    private boolean critTiming(LocalPlayer player, Entity entity) {
        if (player.getAbilities().flying || player.isFallFlying() || player.isInWater() || player.isInLava()
                || player.onClimbable() || player.hasEffect(MobEffects.LEVITATION) || !(entity instanceof LivingEntity)
                || Criticals.grim()) {
            return true;
        }
        boolean rising = player.fallDistance <= 0.0 && !player.onGround();
        boolean landing = player.onGround() && groundTicks <= 1;
        return player.isPassenger() || !(rising || landing);
    }

    // ---- Weapons ----

    /** Require: a weapon in the main hand; a pickaxe counts only when the hotbar has no sword or axe. */
    private static boolean holdsWeapon(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(Items.TRIDENT) || stack.is(Items.MACE)) return true;
        return stack.is(ItemTags.PICKAXES) && hotbar(player, s -> s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES)) == -1;
    }

    /** The mace to hit with, or -1. Silent weapon swaps never take the mace. */
    private int maceSlot(LocalPlayer player) {
        if (weapon.get() == Weapon.Swap && swap.get() == Swap.Silent) return -1;
        int slot = hotbar(player, s -> s.is(Items.MACE) && maceMatches(player, s));
        if (mace.get() == Mace.Smart && player.fallDistance > SMASH_FALL && slot == -1) slot = hotbar(player, s -> s.is(Items.MACE));
        return slot;
    }

    private boolean maceMatches(LocalPlayer player, ItemStack stack) {
        boolean falling = player.fallDistance > SMASH_FALL;
        return switch (mace.get()) {
            case None -> false;
            case Breach -> enchanted(stack, Enchantments.BREACH);
            case Density -> enchanted(stack, Enchantments.DENSITY) && falling;
            // Standing: Breach cuts armor. Falling: Density smashes.
            case Smart -> !falling && groundTicks > 1 ? enchanted(stack, Enchantments.BREACH) : enchanted(stack, Enchantments.DENSITY);
        };
    }

    private static boolean enchanted(ItemStack stack, ResourceKey<Enchantment> key) {
        for (Holder<Enchantment> holder : stack.getEnchantments().keySet()) {
            if (holder.is(key)) return true;
        }
        return false;
    }

    private void returnSwap(LocalPlayer player) {
        if (swapBack == -1 || HotbarSwap.pending()) return;
        if (weapon.get() == Weapon.Swap && swap.get() == Swap.SwapBack) HotbarSwap.select(swapBack);
        swapBack = -1;
    }

    private static int hotbar(LocalPlayer player, Predicate<ItemStack> filter) {
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (filter.test(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    // ---- Targets ----

    private Entity find(LocalPlayer player) {
        double seen = range.getDouble() + SEARCH_SLACK;
        double hidden = wallRange.getDouble() + SEARCH_SLACK;
        Entity best = null;
        double bestKey = Double.MAX_VALUE;
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (!valid(player, entity)) continue;
            double distance = reach(player, entity);
            if (distance > Math.max(seen, hidden)) continue;
            if (distance > Math.min(seen, hidden) && distance > (visible(player, entity) ? seen : hidden)) continue;
            float[] rotation = aimAt(player, entity);
            if (!inFov(player, rotation)) continue;
            double key = switch (sorting.get()) {
                case Distance -> player.distanceTo(entity);
                case Crosshair -> AuraMath.yawDistance(player.getYRot(), rotation[0]);
                case Health -> entity instanceof LivingEntity living ? health(living) : 2.0;
            };
            if (key < bestKey) {
                bestKey = key;
                best = entity;
            }
        }
        return best;
    }

    /** AutoCrystal's DamageSync: a target is picked and in reach (Range if seen, WallRange if not). */
    public boolean targetInReach() {
        LocalPlayer player = MC.player;
        Entity current = target;
        return player != null && current != null && valid(player, current)
                && reach(player, current) <= (visible(player, current) ? range : wallRange).getDouble();
    }

    private boolean valid(LocalPlayer player, Entity entity) {
        if (entity == player || !entity.isAlive()) return false;
        if (entity instanceof Player other) {
            if (!players.get() || other.isSpectator() || Manager.FRIEND.contains(other.getGameProfile().name())) return false;
            return !ignoreNakeds.get() || hasArmor(other);
        }
        if (ignoreNamed.get() && entity.hasCustomName()) return false;
        if (entity instanceof EndCrystal) return crystals.get();
        if (entity instanceof Projectile) {
            return projectiles.get() && entity.isAttackable() && !(entity instanceof ThrownExperienceBottle);
        }
        if (animals.get() && (entity instanceof AgeableMob || entity instanceof WaterAnimal)) return true;
        if (hostiles.get() && hostile(entity)) return true;
        return neutrals.get() && (entity instanceof NeutralMob || entity instanceof AbstractPiglin);
    }

    /** Hostile now: endermen and neutral mobs only while angry, piglins only while attacking. */
    private static boolean hostile(Entity entity) {
        if (entity instanceof Enderman enderman) return enderman.isCreepy();
        if (entity instanceof NeutralMob neutral) return neutral.isAngry();
        if (entity instanceof AbstractPiglin piglin) return piglin.isAggressive();
        return entity instanceof Enemy;
    }

    private boolean inFov(LocalPlayer player, float[] rotation) {
        float max = fov.getFloat();
        if (max >= 180f) return true;
        return AuraMath.yawDistance(rotation[0], player.getYRot()) <= max && Math.abs(player.getXRot() - rotation[1]) <= max;
    }

    private static boolean hasArmor(LivingEntity living) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.isArmor() && !living.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    private static float health(LivingEntity living) {
        return living.getHealth() + living.getAbsorptionAmount();
    }

    /** From the eye to the closest point of the hitbox; the dragon by its closest part. */
    private static double reach(LocalPlayer player, Entity entity) {
        Vec3 eye = player.getEyePosition();
        if (entity instanceof EnderDragon dragon) {
            double best = Double.MAX_VALUE;
            for (EnderDragonPart part : dragon.getSubEntities()) best = Math.min(best, boxDistance(eye, part.getBoundingBox()));
            return best;
        }
        return boxDistance(eye, entity.getBoundingBox());
    }

    private static double boxDistance(Vec3 eye, AABB box) {
        return AuraMath.boxDistance(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    /** A clear line from the eye to the centre or a corner of the box, at its feet, middle or top. */
    private static boolean visible(LocalPlayer player, Entity entity) {
        Vec3 eye = player.getEyePosition();
        AABB box = entity.getBoundingBox();
        double cx = (box.minX + box.maxX) / 2.0;
        double cz = (box.minZ + box.maxZ) / 2.0;
        double[][] columns = {{cx, cz}, {box.minX, box.minZ}, {box.maxX, box.minZ}, {box.minX, box.maxZ}, {box.maxX, box.maxZ}};
        for (double share : SIGHT_HEIGHTS) {
            double y = box.minY + (box.maxY - box.minY) * share;
            for (double[] column : columns) {
                Vec3 point = new Vec3(column[0], y, column[1]);
                if (MC.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Facing the closest point of the hitbox; its centre when the eye is inside it. */
    private static float[] aimAt(LocalPlayer player, Entity entity) {
        Vec3 eye = player.getEyePosition();
        AABB box = entity.getBoundingBox();
        double[] point = AuraMath.closestPoint(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        if (point[0] == eye.x && point[1] == eye.y && point[2] == eye.z) {
            Vec3 centre = box.getCenter();
            point = new double[]{centre.x, centre.y, centre.z};
        }
        return RotationMath.rotation(eye.x, eye.y, eye.z, point[0], point[1], point[2]);
    }

    // ---- TPSSync ----

    /** Network thread. */
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet() instanceof ClientboundSetTimePacket)) return;
        long now = System.currentTimeMillis();
        if (lastTimePacket != 0L) {
            tpsSamples[tpsIndex] = AuraMath.tps(now - lastTimePacket);
            tpsIndex = (tpsIndex + 1) % TPS_SAMPLES;
            tpsCount = Math.min(tpsCount + 1, TPS_SAMPLES);
            double sum = 0.0;
            for (int i = 0; i < tpsCount; i++) sum += tpsSamples[i];
            tps = sum / tpsCount;
        }
        lastTimePacket = now;
    }

    // ---- Render ----

    @Override
    public void onRender3D(Render3DEvent event) {
        long now = System.currentTimeMillis();
        float step = (now - fadeTime) / (float) FADE_MS;
        fadeTime = now;
        fade = target != null ? Math.min(1f, fade + step) : Math.max(0f, fade - step);
        circle.render(event, target);
        if (!render.get() || style.get() != Style.Box || fade <= 0f || shown == null) return;

        Vec3 lerped = shown.getPosition(event.getDelta());
        AABB box = shown.getBoundingBox().move(lerped.subtract(shown.position()));
        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            fills.box(box, faded(fill.get()));
        }
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            lines.box(box, faded(outline.get()), lineWidth.getFloat());
        }
    }

    private int faded(Color color) {
        int alpha = Math.round(color.getAlpha() * fade);
        return (alpha << 24) | (color.getRGB() & 0x00FFFFFF);
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getName().getString();
    }
}
