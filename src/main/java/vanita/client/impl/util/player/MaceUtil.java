package vanita.client.impl.util.player;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** What AutoMace and MaceSpoof share: finding the weapon, reach, and the hit. Client thread only. */
public final class MaceUtil {
    public enum Swap { None, Normal, Silent }

    /** A weapon and its inventory slot (0-8 the hotbar, 9-35 the main inventory). */
    public record Weapon(int slot, ItemStack stack, boolean holding) {}

    private MaceUtil() {}

    public static int level(ItemStack stack, ResourceKey<Enchantment> key) {
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : stack.getEnchantments().entrySet()) {
            if (entry.getKey().is(key)) return entry.getIntValue();
        }
        return 0;
    }

    public static boolean isMace(ItemStack stack) {
        return stack.is(Items.MACE);
    }

    public static boolean isAxe(ItemStack stack) {
        return stack.is(ItemTags.AXES);
    }

    /** The held item if it fits, else the first match the mode can reach; null when there is none. */
    public static Weapon find(LocalPlayer player, Predicate<ItemStack> wanted, Swap mode) {
        Inventory inventory = player.getInventory();
        if (wanted.test(player.getMainHandItem())) return new Weapon(inventory.getSelectedSlot(), player.getMainHandItem(), true);
        if (mode == Swap.None) return null;
        int end = mode == Swap.Normal ? Inventory.getSelectionSize() : Inventory.INVENTORY_SIZE;
        for (int slot = 0; slot < end; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (wanted.test(stack)) return new Weapon(slot, stack, false);
        }
        return null;
    }

    public static boolean holdingShield(Entity target) {
        return target instanceof LivingEntity living
                && (living.getMainHandItem().is(Items.SHIELD) || living.getOffhandItem().is(Items.SHIELD));
    }

    public static Vec3 clampToBox(Vec3 point, AABB box) {
        return new Vec3(Mth.clamp(point.x, box.minX, box.maxX), Mth.clamp(point.y, box.minY, box.maxY), Mth.clamp(point.z, box.minZ, box.maxZ));
    }

    public static double reach(Vec3 eye, AABB box) {
        return eye.distanceTo(clampToBox(eye, box));
    }

    /** The move ends next tick or the one after, or next tick's eye is about to leave Range: hit now. */
    public static boolean lastChance(LocalPlayer player, Entity target, double range) {
        Vec3 velocity = player.getDeltaMovement();
        double dy1 = velocity.y;
        double dy2 = dy1 + (dy1 - 0.08) * 0.98;
        AABB self = player.getBoundingBox();
        if (!MC.level.noCollision(player, self.move(velocity.x, dy1, velocity.z))
                || !MC.level.noCollision(player, self.move(velocity.x * 1.9, dy2, velocity.z * 1.9))) return true;
        Vec3 eye = player.getEyePosition().add(velocity.x, dy1, velocity.z);
        AABB box = target.getBoundingBox().move(target.getX() - target.xo, target.getY() - target.yo, target.getZ() - target.zo);
        return reach(eye, box) > range - 0.45;
    }

    /**
     * The hit: the aim goes first in its own packet, then the swap, then the attack, all before this tick's movement
     * packet. With {@code requireClear}, no hit without a clear line to a point of the box within reach.
     */
    public static boolean strike(LocalPlayer player, Entity target, Weapon weapon, Swap mode, boolean rotate, boolean swing, double maxReach, boolean requireClear) {
        Vec3 eye = player.getEyePosition();
        Vec3 point = clearAimPoint(player, eye, target.getBoundingBox(), maxReach);
        if (point == null) {
            if (requireClear) return false;
            point = clampToBox(eye, target.getBoundingBox().deflate(0.05));
        }
        if (rotate) {
            float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, point.x, point.y, point.z);
            AimArbiter.sendSilent(aim[0], aim[1]);
        }
        boolean[] sent = new boolean[1];
        Runnable hit = () -> {
            MC.gameMode.attack(player, target);
            if (swing) Swings.attack(player);
            sent[0] = true;
        };
        if (weapon.holding() || mode == Swap.None) {
            hit.run();
        } else if (mode == Swap.Normal) {
            HotbarSwap.select(weapon.slot());
            hit.run();
        } else {
            HotbarSwap.run(weapon.slot() < Inventory.getSelectionSize() ? HotbarSwap.SwapMode.Silent : HotbarSwap.SwapMode.Alt, weapon.slot(), hit);
        }
        return sent[0];
    }

    /** The closest point of a 5x5x5 grid over the box, within reach and with a clear line; null when there is none. */
    public static Vec3 clearAimPoint(LocalPlayer player, Vec3 eye, AABB box, double maxReach) {
        AABB shrunk = box.deflate(0.05);
        double limit = maxReach + 0.05;
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int x = 0; x <= 4; x++) {
            for (int y = 0; y <= 4; y++) {
                for (int z = 0; z <= 4; z++) {
                    Vec3 point = new Vec3(Mth.lerp(x / 4.0, shrunk.minX, shrunk.maxX), Mth.lerp(y / 4.0, shrunk.minY, shrunk.maxY), Mth.lerp(z / 4.0, shrunk.minZ, shrunk.maxZ));
                    double distance = eye.distanceTo(point);
                    if (distance <= limit && distance < bestDistance && clear(player, eye, point)) {
                        bestDistance = distance;
                        best = point;
                    }
                }
            }
        }
        return best;
    }

    /** A clear line from {@code eye} to the box's axis at 20%, 55% or 90% of its height. */
    public static boolean visible(LocalPlayer player, Vec3 eye, AABB box) {
        double x = (box.minX + box.maxX) * 0.5;
        double z = (box.minZ + box.maxZ) * 0.5;
        for (double share : new double[]{0.2, 0.55, 0.9}) {
            if (clear(player, eye, new Vec3(x, Mth.lerp(share, box.minY, box.maxY), z))) return true;
        }
        return false;
    }

    private static boolean clear(LocalPlayer player, Vec3 eye, Vec3 point) {
        BlockHitResult hit = MC.level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getLocation().distanceToSqr(eye) >= point.distanceToSqr(eye) - 1.0E-4;
    }
}
