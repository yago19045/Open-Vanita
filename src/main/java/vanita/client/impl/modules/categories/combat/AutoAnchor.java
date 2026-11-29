package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.CrystalDamage;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Places a respawn anchor where it hurts the nearest enemy most, charges it with glowstone and sets it off with any
 * other item, all in one tick. An anchor only explodes outside the nether.
 */
@AutoService(Module.class)
public class AutoAnchor extends Module {
    /** A respawn anchor's explosion power. */
    private static final float POWER = 5f;

    public final NumberSetting targetRange = num("TargetRange", "How far enemies are looked for", 1, 13, 10, 0.5, null, null).withSuffix("b");
    public final NumberSetting placeRange = num("PlaceRange", "How far the anchor is placed", 0, 6, 4.5, 0.1, null, null).withSuffix("b");
    public final NumberSetting delay = num("Delay", "Time between two anchors", 0, 1000, 50, 5, null, null).withSuffix("ms");
    public final EnumSetting<SwapMode> swap = enm("Swap", "How the items get into your hand", SwapMode.Silent);
    public final BooleanSetting inventory = bool("Inventory", "Also takes items from the main inventory, swapping with Alt", true);
    public final BooleanSetting rotate = bool("Rotate", "Looks at the anchor before each click", false);
    public final BooleanSetting airPlace = bool("AirPlace", "Places the anchor with nothing to click against", false);
    public final BooleanSetting place = bool("Place", "Places new anchors; off only sets off the ones there", true);
    public final NumberSetting minDamage = num("MinDamage", "The least damage the enemy must take", 1, 10, 4, 0.5, null, null);
    public final NumberSetting maxSelfDamage = num("MaxSelfDamage", "The most damage you may take", 4, 20, 12, 0.5, null, null);
    public final NumberSetting ratio = num("DamageRatio", "How many times your damage the enemy must take", 0.1, 2, 1.2, 0.1, null, null);
    public final BooleanSetting safety = bool("Safety", "Never takes a damage that would pop you", true);
    public final BooleanSetting terrain = bool("BlockDestruction", "Counts blocks the explosion breaks as gone", false);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Leaves players without armor alone", false);

    private long lastAnchor;
    private Player target;

    public AutoAnchor() {
        super("AutoAnchor", "Places and sets off respawn anchors at your enemies", Category.COMBAT);
    }

    @Override
    public void onEnable() {
        lastAnchor = 0;
        target = null;
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getGameProfile().name();
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        target = null;
        if (player == null || MC.level == null || MC.gameMode == null || !player.isAlive() || player.isSpectator()) return;
        // Sneaking would place against the anchor instead of using it.
        if (player.isShiftKeyDown() || MultiTask.shouldPause(this)) return;
        if (System.currentTimeMillis() - lastAnchor < delay.getLong()) return;
        boolean useInventory = inventory.get() && swap.get() != SwapMode.None;
        int anchor = BlockPlacer.findItem(player, stack -> stack.is(Items.RESPAWN_ANCHOR), useInventory);
        int glowstone = BlockPlacer.findItem(player, stack -> stack.is(Items.GLOWSTONE), useInventory);
        int trigger = triggerSlot(player);
        if (glowstone == BlockPlacer.NONE || trigger == BlockPlacer.NONE) return;
        Spot spot = best(player, anchor == BlockPlacer.NONE ? null : BlockPlacer.stackAt(player, anchor));
        if (spot == null) return;
        target = spot.target();
        BlockPos pos = spot.pos();
        BlockState state = MC.level.getBlockState(pos);
        if (!(state.getBlock() instanceof RespawnAnchorBlock)) {
            if (spot.placement() == null || !placeAnchor(player, spot.placement(), anchor)) return;
        }
        Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
        boolean charged = state.getBlock() instanceof RespawnAnchorBlock && state.getValue(RespawnAnchorBlock.CHARGE) > 0;
        if (!charged && !use(player, pos, face, glowstone)) return;
        use(player, pos, face, trigger);
        lastAnchor = System.currentTimeMillis();
    }

    private record Spot(BlockPos pos, Player target, BlockPlacer.Placement placement) {}

    /** The anchor spot that hurts an enemy most, within the damage limits; an anchor already there counts too. */
    private Spot best(LocalPlayer player, ItemStack anchor) {
        int reach = (int) Math.ceil(placeRange.getDouble() + 1);
        BlockPos origin = player.blockPosition();
        Vec3 eye = player.getEyePosition();
        float health = player.getHealth() + player.getAbsorptionAmount();
        Spot best = null;
        float bestDamage = 0;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-reach, -reach, -reach), origin.offset(reach, reach, reach))) {
            Vec3 center = Vec3.atCenterOf(pos);
            if (eye.distanceTo(center) > placeRange.getDouble()) continue;
            BlockState state = MC.level.getBlockState(pos);
            boolean there = state.getBlock() instanceof RespawnAnchorBlock;
            BlockPlacer.Placement placement = null;
            if (!there) {
                if (!place.get() || anchor == null || !state.canBeReplaced()) continue;
                placement = BlockPlacer.plan(player, pos, anchor, airPlace.get());
                if (placement == null) continue;
            }
            BlockPos at = pos.immutable();
            CrystalDamage.View view = new CrystalDamage.View(MC.level, Set.of(at), terrain.get());
            // Your own damage only once an enemy is worth the spot: most spots hurt nobody.
            float self = -1;
            for (Player other : MC.level.players()) {
                if (!PlaceModule.enemy(player, other) || player.distanceTo(other) > targetRange.getDouble()) continue;
                if (ignoreNakeds.get() && !PlaceModule.armored(other)) continue;
                if (other.position().distanceTo(center) > POWER * 2) continue;
                float damage = CrystalDamage.explosion(other, center, POWER, view);
                if (damage < minDamage.getFloat() || damage <= bestDamage) continue;
                if (self < 0) self = player.isCreative() ? 0 : CrystalDamage.explosion(player, center, POWER, view);
                if (self > maxSelfDamage.getFloat() || (safety.get() && self >= health - 0.5f)) break;
                if (self > 0 && damage / self < ratio.getFloat()) continue;
                best = new Spot(at, other, placement);
                bestDamage = damage;
            }
        }
        return best;
    }

    /** A hotbar slot holding anything but glowstone, the held one first: using it sets a charged anchor off. */
    private static int triggerSlot(LocalPlayer player) {
        int selected = player.getInventory().getSelectedSlot();
        if (!player.getInventory().getItem(selected).is(Items.GLOWSTONE)) return selected;
        for (int slot = 0; slot < 9; slot++) {
            if (!player.getInventory().getItem(slot).is(Items.GLOWSTONE)) return slot;
        }
        return BlockPlacer.NONE;
    }

    private static boolean swapReady(LocalPlayer player, int slot) {
        if (slot >= 0 && slot != player.getInventory().getSelectedSlot()
                && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return false;
        return InventorySwap.ready(player, slot);
    }

    private boolean placeAnchor(LocalPlayer player, BlockPlacer.Placement placement, int slot) {
        if (!swapReady(player, slot)) return false;
        boolean[] placed = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            if (rotate.get()) aim(player, placement.hit());
            int held = slot == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            placed[0] = BlockPlacer.place(player, placement, held);
        });
        return placed[0];
    }

    /** Clicks the anchor at {@code pos} with the item in {@code slot}. */
    private boolean use(LocalPlayer player, BlockPos pos, Direction face, int slot) {
        if (!swapReady(player, slot)) return false;
        Vec3 hit = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        InteractionHand hand = slot == BlockPlacer.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        boolean[] sent = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            if (rotate.get()) aim(player, hit);
            // The packet goes out whatever the client predicts: it may not see the charge yet.
            MC.gameMode.useItemOn(player, hand, new BlockHitResult(hit, face, pos, false));
            Swings.use(player, hand);
            sent[0] = true;
        });
        return sent[0];
    }

    private static void aim(LocalPlayer player, Vec3 point) {
        Vec3 eye = player.getEyePosition();
        float[] aim = AutoCrystal.sendable(player, RotationMath.rotation(eye.x, eye.y, eye.z, point.x, point.y, point.z));
        AimArbiter.sendNow(aim[0], aim[1]);
    }
}
