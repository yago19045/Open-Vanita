package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import com.mojang.authlib.GameProfile;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.combat.CrystalDamage;
import vanita.client.impl.util.combat.CrystalMath;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.player.MaceUtil;
import vanita.client.mixin.LivingEntityAccessor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * A client-only player to test on. With Damage it takes your hits and nearby explosions the way the server would deal
 * them (spear jabs and charges too), and with Pop it pops totems instead of dying: the pop goes through the same packet path as a real one, so
 * every module that reacts to pops sees it. With Shield it holds a raised shield that blocks from the front the way a
 * player's does, and an axe hit disables it for a while, so KillAura's ShieldBreaker can be tried on it.
 */
@AutoService(Module.class)
public class FakePlayer extends Module {

    public final StringSetting name = str("Name", "The fake player's name; .fakeplayer <name> sets it", "FakePlayer");
    public final BooleanSetting damage = bool("Damage", "Takes damage from your hits, spear jabs and charges, and explosions.", false);
    public final BooleanSetting pop = bool("Pop", "Pops a totem instead of dying.", damage::get, true);
    public final BooleanSetting regen = bool("Regen", "Heals back like a totem's Regeneration II after a pop.", damage::get, true);
    public final BooleanSetting shield = bool("Shield", "Holds a raised shield: it blocks hits from the front, and an axe disables it.", false);
    public final BooleanSetting pearl = bool("Pearl", "Throws an ender pearl every so often, to try PearlCatch on.", false);
    public final NumberSetting pearlDelay = num("PearlDelay", "Time between throws", pearl::get, 1, 30, 3, 1, null, null).withSuffix("s");
    public final NumberSetting pearlPitch = num("PearlPitch", "How high it throws: negative looks up", pearl::get, -60, 20, -25, 5, null, null);

    private static final int ID = -1337;
    /** The pearls' IDs count down from here: the client gives a new entity none, and negative ones are never the server's. */
    private static final int FIRST_PEARL_ID = -2000;
    private static final int PEARL_IDS = 1000;
    private static final float HEALTH = 20f;
    private static final float START_ABSORPTION = 16f;
    /** A totem's Absorption II and how long it lasts; its Regeneration II heals 1 every 25 ticks for 900. */
    private static final float TOTEM_ABSORPTION = 8f;
    private static final int ABSORPTION_TICKS = 100;
    private static final int REGEN_TICKS = 900;
    private static final int REGEN_EVERY = 25;
    /** LivingEntity's invulnerability after a hit: in its first half only damage above the last hit's lands. */
    private static final int INVULNERABLE_TICKS = 20;
    /** A vanilla throw: ThrowableItemProjectile's power for an ender pearl. */
    private static final float PEARL_SPEED = 1.5f;
    /** A pearl that has not landed by now is dropped; a landed one is dropped as soon as it stops. */
    private static final int PEARL_LIFE = 100;
    private static final double PEARL_STOPPED = 0.01;

    private RemotePlayer fakePlayer;
    /** Explosions, from the network thread to the client thread. */
    private final Queue<ClientboundExplodePacket> explosions = new ConcurrentLinkedQueue<>();
    private int invulnerable;
    private float lastHurt;
    private int regenLeft;
    private int absorptionLeft;
    /** Ticks left before a shield an axe disabled goes back up. */
    private int shieldCooldown;
    private int pearlTimer;
    /** A spear charge going on, and the ticks before it may stab the fake player again (the charge's contact cooldown). */
    private boolean charging;
    private int stabCooldown;
    /** An odd number of offhand swaps went out this tick: the server has your offhand item in the main hand. */
    private boolean handsSwapped;
    /** The hotbar slot the server has in hand: a Silent swap changes only this one. -1 until a slot goes out. */
    private int serverSlot = -1;
    private int nextPearl;
    /** The pearls thrown, which the client would keep stuck where they landed: only the server removes a landed one. */
    private final List<Flight> flights = new ArrayList<>();

    private static final class Flight {
        final ThrownEnderpearl pearl;
        Vec3 last;
        int age;

        Flight(ThrownEnderpearl pearl) {
            this.pearl = pearl;
            this.last = pearl.position();
        }
    }

    public FakePlayer() {
        super("FakePlayer", "Spawns fakeplayer for testing", Category.PLAYER);
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public void onEnable() {
        if (MC.level == null || MC.player == null) {
            toggle();
            return;
        }

        GameProfile profile = new GameProfile(UUID.randomUUID(), name.get().isBlank() ? "FakePlayer" : name.get());
        fakePlayer = new RemotePlayer((ClientLevel) MC.level, profile);

        fakePlayer.snapTo(MC.player.getX(), MC.player.getY(), MC.player.getZ(), MC.player.getYRot(), MC.player.getXRot());
        fakePlayer.setYHeadRot(MC.player.getYHeadRot());
        fakePlayer.setYBodyRot(MC.player.yBodyRot);

        fakePlayer.setId(ID);
        fakePlayer.setHealth(HEALTH);
        fakePlayer.setAbsorptionAmount(START_ABSORPTION);

        fakePlayer.getInventory().clearContent();
        fakePlayer.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD));

        fakePlayer.setItemSlot(EquipmentSlot.HEAD, wornOr(EquipmentSlot.HEAD, Items.NETHERITE_HELMET));
        fakePlayer.setItemSlot(EquipmentSlot.CHEST, wornOr(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE));
        fakePlayer.setItemSlot(EquipmentSlot.LEGS, wornOr(EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS));
        fakePlayer.setItemSlot(EquipmentSlot.FEET, wornOr(EquipmentSlot.FEET, Items.NETHERITE_BOOTS));
        fakePlayer.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));

        invulnerable = 0;
        lastHurt = 0f;
        regenLeft = 0;
        absorptionLeft = 0;
        shieldCooldown = 0;
        pearlTimer = 0;
        charging = false;
        stabCooldown = 0;
        explosions.clear();

        MC.level.addEntity(fakePlayer);
        updateShield();
    }

    /** A copy of what you wear in the slot, enchantments and wear included; the fallback for an empty slot. */
    private static ItemStack wornOr(EquipmentSlot slot, Item fallback) {
        ItemStack worn = MC.player.getItemBySlot(slot);
        return worn.isEmpty() ? new ItemStack(fallback) : worn.copy();
    }

    @Override
    public void onDisable() {
        clearPearls();
        if (MC.level != null && fakePlayer != null) {
            MC.level.removeEntity(fakePlayer.getId(), Entity.RemovalReason.DISCARDED);
        }
        fakePlayer = null;
        explosions.clear();
    }

    @Override
    public void onTick() {
        if (fakePlayer == null || MC.level == null) {
            explosions.clear();
            return;
        }
        handsSwapped = false;
        if (shieldCooldown > 0) shieldCooldown--;
        updateShield();
        tickPearl();
        tickCharge();
        for (ClientboundExplodePacket packet; (packet = explosions.poll()) != null; ) {
            if (!damage.get() || blocking(packet.center()) != null) continue;
            hurt(CrystalDamage.explosion(fakePlayer, packet.center(), packet.radius(), MC.level));
        }
        if (invulnerable > 0) invulnerable--;
        if (absorptionLeft > 0 && --absorptionLeft == 0) fakePlayer.setAbsorptionAmount(0f);
        if (regenLeft > 0) {
            regenLeft--;
            if (regen.get() && regenLeft % REGEN_EVERY == 0) {
                fakePlayer.setHealth(Math.min(HEALTH, fakePlayer.getHealth() + 1f));
            }
        }
    }

    // ---- Pearl ----

    /** Throws a pearl every PearlDelay seconds, and drops the ones that landed. */
    private void tickPearl() {
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight flight = flights.get(i);
            Vec3 now = flight.pearl.position();
            boolean landed = ++flight.age > 1 && now.distanceTo(flight.last) < PEARL_STOPPED;
            flight.last = now;
            if (flight.pearl.isRemoved()) {
                flights.remove(i);
            } else if (landed || flight.age > PEARL_LIFE) {
                flight.pearl.discard();
                flights.remove(i);
            }
        }
        if (!pearl.get()) {
            pearlTimer = 0;
            return;
        }
        if (++pearlTimer < pearlDelay.getInt() * 20) return;
        pearlTimer = 0;
        ThrownEnderpearl thrown = new ThrownEnderpearl(MC.level, fakePlayer, new ItemStack(Items.ENDER_PEARL));
        thrown.setId(FIRST_PEARL_ID - nextPearl);
        nextPearl = (nextPearl + 1) % PEARL_IDS;
        thrown.shootFromRotation(fakePlayer, pearlPitch.getFloat(), fakePlayer.getYRot(), 0f, PEARL_SPEED, 0f);
        MC.level.addEntity(thrown);
        flights.add(new Flight(thrown));
    }

    private void clearPearls() {
        for (Flight flight : flights) flight.pearl.discard();
        flights.clear();
        pearlTimer = 0;
    }

    // ---- Damage ----

    /** Client thread: the attack packet goes out before the swing resets the cooldown. */
    private void onSend(PacketEvent.Send event) {
        if (event.packet() instanceof ServerboundSetCarriedItemPacket carried) serverSlot = carried.getSlot();
        if (event.packet() instanceof ServerboundPlayerActionPacket swap && swap.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
            handsSwapped = !handsSwapped;
        }
        if (fakePlayer == null || (!damage.get() && !shield.get()) || MC.player == null) return;
        if (event.packet() instanceof ServerboundPlayerActionPacket action && action.getAction() == ServerboundPlayerActionPacket.Action.STAB) {
            // A spear jab: it hits everything along the spear's reach, no entity in the packet.
            if (!inReach(MC.player.getMainHandItem())) return;
            if (!blocked() && damage.get()) hurt(jabDamage());
            return;
        }
        if (!EntityIds.isAttackPacket(event.packet())) return;
        if (((ServerboundAttackPacket) event.packet()).entityId() != ID) return;
        if (!blocked() && damage.get()) hurt(meleeDamage());
    }

    /** The shield took the hit coming from you: it clangs, or an axe lowers it. */
    private boolean blocked() {
        BlocksAttacks blocks = blocking(MC.player.position());
        if (blocks == null) return false;
        block(blocks);
        return true;
    }

    /** PiercingWeapon / KineticWeapon: the fake player is along the reach of {@code weapon}, not behind a block. */
    private boolean inReach(ItemStack weapon) {
        return ProjectileUtil.getHitEntitiesAlong(MC.player, MC.player.getAttackRangeWith(weapon), entity -> entity == fakePlayer,
                ClipContext.Block.COLLIDER).map(block -> false, hits -> !hits.isEmpty());
    }

    // ---- Spear ----

    /** Player.stabAttack for a jab: the attack attribute and Sharpness, scaled by the cooldown, then armor. */
    private float jabDamage() {
        float strength = MC.player.getAttackStrengthScale(0.5f);
        float base = (float) MC.player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float dealt = base * (0.2f + strength * strength * 0.8f) + sharpness(MC.player.getMainHandItem()) * strength;
        return defended(dealt);
    }

    /**
     * KineticWeapon.damageEntities, every tick of a charge: past its delay, the fake player in reach and not stabbed
     * within the contact cooldown, the damage conditions on your speed along your look decide the hit; it deals 1 plus
     * that speed times the spear's multiplier, Sharpness unscaled as the spear is in use.
     */
    private void tickCharge() {
        LocalPlayer player = MC.player;
        KineticWeapon kinetic = player != null && player.isUsingItem() ? player.getUseItem().get(DataComponents.KINETIC_WEAPON) : null;
        if (kinetic == null) {
            charging = false;
            return;
        }
        if (!charging) {
            // A new charge forgets what the last one stabbed.
            charging = true;
            stabCooldown = 0;
        }
        if (stabCooldown > 0) {
            stabCooldown--;
            return;
        }
        if (!damage.get() && !shield.get()) return;
        ItemStack spear = player.getUseItem();
        int used = player.getTicksUsingItem() - kinetic.delayTicks();
        if (used < 0 || !inReach(spear)) return;
        stabCooldown = kinetic.contactCooldownTicks();
        Vec3 look = player.getLookAngle();
        double speed = look.dot(player.position().subtract(player.xo, player.yo, player.zo).scale(20.0));
        double target = look.dot(fakePlayer.position().subtract(fakePlayer.xo, fakePlayer.yo, fakePlayer.zo).scale(20.0));
        double relative = Math.max(0.0, speed - target);
        boolean hits = kinetic.damageConditions().map(c -> c.test(used, speed, relative, 1.0)).orElse(false);
        if (!hits || blocked() || !damage.get()) return;
        float dealt = (float) player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + Mth.floor(relative * kinetic.damageMultiplier())
                + sharpness(spear);
        kinetic.makeLocalHitSound(player);
        hurt(defended(dealt));
    }

    /** Network thread: only queues the explosion; onTick deals it. */
    private void onReceive(PacketEvent.Receive event) {
        if (fakePlayer != null && event.packet() instanceof ClientboundExplodePacket packet) explosions.add(packet);
    }

    // ---- Shield ----

    /** Raises the shield in the main hand while Shield is on and no axe has disabled it; the sword comes back otherwise. */
    private void updateShield() {
        boolean up = shield.get() && shieldCooldown == 0;
        boolean holding = fakePlayer.getMainHandItem().is(Items.SHIELD);
        if (up == (holding && fakePlayer.isUsingItem())) return;
        LivingEntityAccessor flags = (LivingEntityAccessor) fakePlayer;
        if (up) {
            fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
            // The synced flag makes the client side start using what is in the hand, as for a real player.
            flags.vanita$setLivingEntityFlag(1, true);
        } else {
            flags.vanita$setLivingEntityFlag(1, false);
            if (!shield.get() && holding) fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_SWORD));
        }
    }

    /**
     * LivingEntity.applyItemBlocking: the shield is up past its delay and {@code source} is within its blocking angle
     * of where the body looks. The shield's component, or null when the hit goes through.
     */
    private BlocksAttacks blocking(Vec3 source) {
        if (!fakePlayer.isBlocking()) return null;
        BlocksAttacks blocks = fakePlayer.getUseItem().get(DataComponents.BLOCKS_ATTACKS);
        if (blocks == null) return null;
        Vec3 look = fakePlayer.calculateViewVector(0.0F, fakePlayer.getYHeadRot());
        Vec3 to = source.subtract(fakePlayer.position());
        to = new Vec3(to.x, 0.0, to.z).normalize();
        double angle = Math.acos(Math.max(-1.0, Math.min(1.0, to.dot(look))));
        for (BlocksAttacks.DamageReduction reduction : blocks.damageReductions()) {
            if (angle <= Math.toRadians(reduction.horizontalBlockingAngle())) return blocks;
        }
        return null;
    }

    /** A blocked hit: a weapon that disables shields (an axe) lowers it for its time, anything else just clangs. */
    private void block(BlocksAttacks blocks) {
        Weapon weapon = MC.player.getMainHandItem().get(DataComponents.WEAPON);
        int ticks = weapon == null ? 0 : Math.round(weapon.disableBlockingForSeconds() * blocks.disableCooldownScale() * 20f);
        if (ticks > 0) {
            shieldCooldown = ticks;
            updateShield();
            blocks.disableSound().ifPresent(sound -> play(sound.value()));
        } else {
            blocks.blockSound().ifPresent(sound -> play(sound.value()));
        }
    }

    private void play(SoundEvent sound) {
        MC.level.playLocalSound(fakePlayer.getX(), fakePlayer.getY(), fakePlayer.getZ(), sound, SoundSource.PLAYERS, 1f, 1f, false);
    }

    /**
     * Player.attack's damage with the item the server has in hand: the attack attribute scaled by the cooldown, plus
     * the item's own bonus (a mace's smash, by your fall, with Density), a crit, Sharpness scaled by the cooldown,
     * then armor (less with Breach). The item is the one the server holds: after a Silent swap the client still shows
     * its own, so its attack modifier is traded for the weapon's.
     */
    private float meleeDamage() {
        LocalPlayer player = MC.player;
        ItemStack held = handsSwapped ? player.getOffhandItem() : player.getMainHandItem();
        ItemStack weapon = handsSwapped || serverSlot < 0 || serverSlot >= 9 ? held : player.getInventory().getItem(serverSlot);
        float strength = player.getAttackStrengthScale(0.5f);
        double attack = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (weapon != held) attack += attackModifier(weapon) - attackModifier(held);
        float base = (float) attack * (0.2f + strength * strength * 0.8f);
        base += weapon.getItem().getAttackDamageBonus(fakePlayer, base, player.damageSources().playerAttack(player));
        // The client skips Density (it needs a ServerLevel): half a point per level per block fallen.
        if (weapon.getItem() instanceof MaceItem && MaceItem.canSmashAttack(player)) {
            base += 0.5f * MaceUtil.level(weapon, Enchantments.DENSITY) * (float) player.fallDistance;
        }
        boolean crit = strength > 0.9f && player.fallDistance > 0.0 && !player.onGround()
                && !player.onClimbable() && !player.isInWater() && !player.isPassenger();
        if (crit) base *= 1.5f;
        return defended(base + sharpness(weapon) * strength, MaceUtil.level(weapon, Enchantments.BREACH));
    }

    /** What the item adds to the attack damage in the main hand. */
    private static double attackModifier(ItemStack stack) {
        double[] sum = new double[1];
        stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY)
                .forEach(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
                    if (attribute.value() == Attributes.ATTACK_DAMAGE.value() && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) sum[0] += modifier.amount();
                });
        return sum[0];
    }

    /** What is left of a hit after the fake player's armor and Protection. */
    private float defended(float dealt) {
        return defended(dealt, 0);
    }

    /** {@link #defended(float)} for a weapon with Breach at {@code breach}. */
    private float defended(float dealt, int breach) {
        dealt = CrystalMath.afterArmor(dealt, fakePlayer.getArmorValue(), (float) fakePlayer.getAttributeValue(Attributes.ARMOR_TOUGHNESS), breach);
        return CrystalMath.afterProtection(dealt, protection());
    }

    private static float sharpness(ItemStack stack) {
        ItemEnchantments enchantments = stack.getEnchantments();
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            if (holder.is(Enchantments.SHARPNESS)) return 0.5f * enchantments.getLevel(holder) + 0.5f;
        }
        return 0f;
    }

    /** Protection's EPF against a hit: 1 per level over the armor. */
    private int protection() {
        int epf = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemEnchantments enchantments = fakePlayer.getItemBySlot(slot).getEnchantments();
            for (Holder<Enchantment> holder : enchantments.keySet()) {
                if (holder.is(Enchantments.PROTECTION)) epf += enchantments.getLevel(holder);
            }
        }
        return epf;
    }

    /** LivingEntity.hurt: the invulnerability window, absorption first, then a pop or a reset at zero health. */
    private void hurt(float amount) {
        if (amount <= 0f) return;
        if (invulnerable > INVULNERABLE_TICKS / 2) {
            if (amount <= lastHurt) return;
            float extra = amount - lastHurt;
            lastHurt = amount;
            amount = extra;
        } else {
            lastHurt = amount;
            invulnerable = INVULNERABLE_TICKS;
            fakePlayer.animateHurt(0f);
            MC.level.playLocalSound(fakePlayer.getX(), fakePlayer.getY(), fakePlayer.getZ(), SoundEvents.PLAYER_HURT,
                    SoundSource.PLAYERS, 1f, 1f, false);
        }

        float absorption = fakePlayer.getAbsorptionAmount();
        float soaked = Math.min(absorption, amount);
        fakePlayer.setAbsorptionAmount(absorption - soaked);
        float health = fakePlayer.getHealth() - (amount - soaked);
        if (health > 0f) {
            fakePlayer.setHealth(health);
            return;
        }
        if (pop.get()) {
            popTotem();
        } else {
            // No totem: it "respawns" at full health instead of dying, so the test can go on.
            fakePlayer.setHealth(HEALTH);
            fakePlayer.setAbsorptionAmount(START_ABSORPTION);
            regenLeft = 0;
            absorptionLeft = 0;
        }
    }

    /** What a totem does, then the pop packet through the receive event and the client's own handler. */
    private void popTotem() {
        fakePlayer.setHealth(1f);
        fakePlayer.setAbsorptionAmount(TOTEM_ABSORPTION);
        absorptionLeft = ABSORPTION_TICKS;
        regenLeft = REGEN_TICKS;
        ClientPacketListener connection = MC.getConnection();
        ClientboundEntityEventPacket packet = new ClientboundEntityEventPacket(fakePlayer, EntityEvent.PROTECTED_FROM_DEATH);
        if (Events.post(new PacketEvent.Receive(packet)).isCancelled() || connection == null) return;
        packet.handle(connection);
    }
}
