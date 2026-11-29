package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.RotationMath;

import java.util.HashMap;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Picks the arrow for the shot (Mio's Arrows): harmful tipped arrows for the enemy in your crosshair, helpful ones for
 * yourself when you look straight up. The bow shoots the first arrow in the inventory, so the best one is swapped there
 * as you let go. AutoShoot shoots one helpful arrow up into yourself and turns off.
 */
@AutoService(Module.class)
public class Arrows extends Module {
    private static Arrows INSTANCE;

    /** Looking up past this pitch, the arrows are for you. */
    private static final float SELF_PITCH = -85f;
    /** An effect just shot is not counted again for this long, while the arrow flies. */
    private static final long SHOT_MS = 750L;
    /** AutoShoot pulls the bow this many ticks: a weak shot that falls back on you. */
    private static final int PULL_TICKS = 3;

    public final BooleanSetting autoShoot = bool("AutoShoot", "Shoots one helpful arrow up into yourself, then turns off", false);
    public final NumberSetting fov = num("Fov", "How far from your crosshair an enemy may be", () -> !autoShoot.get(), 10, 45, 20, 1, null, null).withSuffix("°");
    public final NumberSetting assumeDuration = num("AssumeDuration", "An effect with less than this share of an arrow's time left counts as gone", 0, 100, 50, 1, null, null).withSuffix("%");

    /** Effects shot and when, for SHOT_MS. */
    private final Map<MobEffect, Long> shot = new HashMap<>();
    /** AutoShoot: ticks the bow has been pulled, and the slot to go back to. */
    private int pulling = -1;
    private int previous;

    public Arrows() {
        super("Arrows", "Picks the right tipped arrow for each shot", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        pulling = -1;
        shot.clear();
    }

    @Override
    public void onDisable() {
        LocalPlayer player = MC.player;
        if (pulling >= 0 && player != null && MC.gameMode != null) {
            if (player.isUsingItem()) MC.gameMode.releaseUsingItem(player);
            HotbarSwap.select(previous);
        }
        pulling = -1;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null || !autoShoot.get()) return;
        if (pulling >= 0) {
            AimArbiter.request(this, AimArbiter.ARROWS, player.getYRot(), -90f);
            if (++pulling >= PULL_TICKS) {
                MC.gameMode.releaseUsingItem(player);
                HotbarSwap.select(previous);
                pulling = -1;
                disable();
            }
            return;
        }
        int best = best(player, player);
        if (best < 0 || score(player.getInventory().getItem(best), player) <= 0) {
            disable();
            return;
        }
        int bow = bow(player);
        if (bow < 0 || player.isUsingItem()) return;
        AimArbiter.request(this, AimArbiter.ARROWS, player.getYRot(), -90f);
        previous = player.getInventory().getSelectedSlot();
        HotbarSwap.select(bow);
        MC.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        pulling = 0;
    }

    /**
     * MultiPlayerGameMode.releaseUsingItem HEAD. Puts the best arrow first so the shot uses it. When every arrow would
     * help your target (or hurt you), the shot is held back instead: true cancels the release.
     */
    public static boolean beforeRelease(Player player) {
        Arrows module = INSTANCE;
        if (module == null || !module.isEnabled() || !(player instanceof LocalPlayer local) || MC.gameMode == null) return false;
        if (!(local.getUseItem().getItem() instanceof ProjectileWeaponItem)) return false;
        Player target = module.target(local);
        int best = module.best(local, target);
        if (best < 0) {
            if (target != local) return false;
            // Only arrows that would hurt you: a slot change ends the pull without a shot.
            int selected = local.getInventory().getSelectedSlot();
            HotbarSwap.select((selected + 1) % Inventory.SELECTION_SIZE);
            MC.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
            HotbarSwap.select(selected);
            local.stopUsingItem();
            return true;
        }
        int first = firstArrow(local);
        if (first >= 0 && first != best) module.swap(local, first, best);
        for (MobEffectInstance effect : effects(local.getInventory().getItem(first >= 0 ? first : best))) {
            module.shot.put(effect.getEffect().value(), System.currentTimeMillis());
        }
        return false;
    }

    /** The slot holding the best arrow for {@code target}, or -1 when none scores at or over 0. */
    private int best(LocalPlayer player, Player target) {
        long now = System.currentTimeMillis();
        shot.values().removeIf(time -> time + SHOT_MS < now);
        int best = -1;
        int bestScore = -1;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            int score = score(player.getInventory().getItem(slot), target);
            if (score >= 0 && score > bestScore) {
                best = slot;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * How good the arrow is on {@code target}: each effect they do not have yet adds its level when it helps a friend
     * (you) or hurts an enemy, and takes it away otherwise. A plain arrow is 1 on an enemy and -1 on a friend.
     */
    private int score(ItemStack stack, Player target) {
        if (!(stack.getItem() instanceof ArrowItem)) return -1;
        boolean friend = target == MC.player || Manager.FRIEND.contains(target.getGameProfile().name());
        Iterable<MobEffectInstance> effects = effects(stack);
        boolean plain = !effects.iterator().hasNext();
        int score = plain ? (friend ? -1 : 1) : 0;
        float scale = stack.getOrDefault(DataComponents.POTION_DURATION_SCALE, 1f);
        for (MobEffectInstance effect : effects) {
            Holder<MobEffect> type = effect.getEffect();
            MobEffectInstance has = target.getEffect(type);
            boolean active = has != null && (has.isInfiniteDuration()
                    || has.getDuration() * 100f >= Math.max(1f, effect.getDuration() * scale) * assumeDuration.getFloat());
            if (active || shot.containsKey(type.value())) continue;
            int level = (type.value().isInstantaneous() ? 0 : effect.getAmplifier()) + 1;
            if (beneficial(type) != friend) level = -level;
            score += level;
        }
        return score;
    }

    private static boolean beneficial(Holder<MobEffect> type) {
        return type != MobEffects.SLOW_FALLING && type.value().isBeneficial();
    }

    private static Iterable<MobEffectInstance> effects(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects();
    }

    /** You when you look up (or with AutoShoot), else the enemy closest to the crosshair inside Fov. */
    private Player target(LocalPlayer player) {
        if (autoShoot.get() || player.getXRot() < SELF_PITCH) return player;
        Player best = null;
        double bestAngle = Double.MAX_VALUE;
        Vec3 eye = player.getEyePosition();
        for (Player other : MC.level.players()) {
            if (other == player || Manager.FRIEND.contains(other.getGameProfile().name())) continue;
            Vec3 at = other.getBoundingBox().getCenter();
            float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, at.x, at.y, at.z);
            float yaw = Mth.degreesDifferenceAbs(player.getYRot(), aim[0]) - other.getBbWidth() * 0.5f;
            float pitch = Mth.degreesDifferenceAbs(player.getXRot(), aim[1]) - other.getBbHeight() * 0.5f;
            if (yaw > fov.getFloat() || pitch > fov.getFloat()) continue;
            double angle = Math.hypot(yaw, pitch);
            if (angle < bestAngle) {
                best = other;
                bestAngle = angle;
            }
        }
        return best != null ? best : player;
    }

    /** The slot the bow shoots from: the first arrow after the hands. */
    private static int firstArrow(LocalPlayer player) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (player.getInventory().getItem(slot).getItem() instanceof ArrowItem) return slot;
        }
        return -1;
    }

    private static int bow(LocalPlayer player) {
        for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
            if (player.getInventory().getItem(slot).is(Items.BOW)) return slot;
        }
        return -1;
    }

    /** Trades two inventory stacks with three clicks. */
    private void swap(LocalPlayer player, int a, int b) {
        int id = player.inventoryMenu.containerId;
        int from = InventoryActions.menuSlot(a);
        int to = InventoryActions.menuSlot(b);
        MC.gameMode.handleContainerInput(id, from, 0, ContainerInput.PICKUP, player);
        MC.gameMode.handleContainerInput(id, to, 0, ContainerInput.PICKUP, player);
        MC.gameMode.handleContainerInput(id, from, 0, ContainerInput.PICKUP, player);
    }
}
