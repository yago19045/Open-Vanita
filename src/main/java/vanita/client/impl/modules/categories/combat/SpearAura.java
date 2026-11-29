package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.PacketOrder;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * While you hold a spear and fall, hits the nearest target with a mace swapped in for the hit, at most every half
 * second. A mace in the offhand is swapped in with the offhand swap for the hit. A spear being charged is let go for the hit and taken up again after it. Miss leaves targets that are not
 * right under you (WidthLimit across, HeightLimit down) alone, since the mace would miss them.
 */
@AutoService(Module.class)
public class SpearAura extends Module {
    private static final long INTERVAL_MS = 500;

    public final BooleanSetting miss = bool("Miss", "Only hits targets right under you", true);
    public final NumberSetting widthLimit = num("WidthLimit", "How far across a target may be", miss::get, 0, 4, 2, 0.1, null, null).withSuffix("b");
    public final NumberSetting heightLimit = num("HeightLimit", "How far below a target's eyes may be", miss::get, 0, 6, 3.5, 0.1, null, null).withSuffix("b");
    public final NumberSetting fallDistance = num("FallDistance", "How far you must have fallen", 0, 10, 2, 0.1, null, null).withSuffix("b");
    public final NumberSetting range = num("Range", "How far targets are hit", 0, 6, 3, 0.1, null, null).withSuffix("b");
    public final NumberSetting wallsRange = num("WallsRange", "How far targets behind blocks are hit", 0, 6, 3, 0.1, null, null).withSuffix("b");
    public final BooleanSetting rotate = bool("Rotate", "Looks at the target for the hit", true);
    public final EnumSetting<SwapMode> swap = enm("Swap", "How the mace gets into your hand", SwapMode.Silent);
    public final BooleanSetting inventory = bool("Inventory", "Also takes the mace from the main inventory, swapping with Alt", true);
    public final BooleanSetting players = bool("Players", "Hits players", true);
    public final BooleanSetting mobs = bool("Mobs", "Hits hostile mobs", false);
    public final BooleanSetting animals = bool("Animals", "Hits animals", false);
    public final BooleanSetting ignoreNamed = bool("IgnoreNamed", "Leaves mobs with a name tag alone", false);

    private long lastHit;
    private Entity target;

    public SpearAura() {
        super("SpearAura", "Hits with a mace while you fall holding a spear", Category.COMBAT);
    }

    @Override
    public void onEnable() {
        lastHit = 0;
        target = null;
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getName().getString();
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        target = null;
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null || player.isSpectator()) return;
        target = pick(player);
        if (target == null || !player.getMainHandItem().is(ItemTags.SPEARS)) return;
        if (player.fallDistance < fallDistance.getDouble() || System.currentTimeMillis() - lastHit < INTERVAL_MS) return;
        if (MultiTask.pausesAttacks(this)) return;
        if (miss.get() && (horizontal(player, target) > widthLimit.getDouble() || player.getEyeY() - target.getEyeY() > heightLimit.getDouble())) return;
        // The hotbar and inventory first; a mace only in the offhand comes in with the offhand swap.
        int mace = BlockPlacer.findIn(ItemStack.EMPTY, player.getInventory().getSelectedSlot(), player.getInventory()::getItem,
                stack -> stack.is(Items.MACE), inventory.get() && swap.get() != SwapMode.None);
        boolean offhand = mace == BlockPlacer.NONE && player.getOffhandItem().is(Items.MACE);
        if (offhand ? !PacketOrder.canSwapOffhand() : mace == BlockPlacer.NONE || !InventorySwap.ready(player, mace)) return;
        boolean charging = player.isUsingItem();
        if (charging) {
            MC.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
        }
        Entity hit = target;
        Runnable strike = () -> {
            if (rotate.get()) {
                Vec3 eye = player.getEyePosition();
                Vec3 center = hit.getBoundingBox().getCenter();
                float[] aim = AutoCrystal.sendable(player, RotationMath.rotation(eye.x, eye.y, eye.z, center.x, center.y, center.z));
                AimArbiter.sendNow(aim[0], aim[1]);
            }
            MC.gameMode.attack(player, hit);
            Swings.attack(player);
        };
        if (offhand) {
            // The server swaps the hands, the hit goes out with the mace, and the second swap puts the spear back.
            swapHands();
            strike.run();
            swapHands();
        } else {
            HotbarSwap.run(InventorySwap.mode(mace, swap.get()), mace, strike);
        }
        if (charging) {
            MC.getConnection().send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, player.getYRot(), player.getXRot()));
        }
        lastHit = System.currentTimeMillis();
    }

    private static void swapHands() {
        MC.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
    }

    /** The nearest target within reach. */
    private Entity pick(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        double reach = Math.max(range.getDouble(), wallsRange.getDouble());
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : MC.level.getEntities(player, new AABB(eye, eye).inflate(reach + 2))) {
            if (!(entity instanceof LivingEntity living) || !living.isAlive() || entity == MC.getCameraEntity() || !wanted(player, entity)) continue;
            double distance = eye.distanceTo(closest(eye, entity.getBoundingBox()));
            if (distance > range.getDouble() || (distance > wallsRange.getDouble() && !player.hasLineOfSight(entity))) continue;
            if (distance < bestDistance) {
                best = entity;
                bestDistance = distance;
            }
        }
        return best;
    }

    private boolean wanted(LocalPlayer player, Entity entity) {
        if (entity instanceof Player other) return players.get() && PlaceModule.enemy(player, other) && !other.isCreative();
        if (ignoreNamed.get() && entity.hasCustomName()) return false;
        if (entity instanceof Enemy) return mobs.get();
        return entity instanceof Animal && animals.get();
    }

    private static Vec3 closest(Vec3 point, AABB box) {
        return new Vec3(Math.clamp(point.x, box.minX, box.maxX), Math.clamp(point.y, box.minY, box.maxY), Math.clamp(point.z, box.minZ, box.maxZ));
    }

    private static double horizontal(LocalPlayer player, Entity other) {
        double dx = player.getX() - other.getX();
        double dz = player.getZ() - other.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }
}
