package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.impl.util.world.SurroundMath;
import vanita.client.impl.util.world.TntCage;

import java.util.Collections;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Cages the enemy in obsidian and blows them up (ThunderHack's TNTAura): obsidian under them and around them up to
 * over their head, TNT right over their head inside the cage, lit with flint and steel, then the roof over the TNT.
 * The roof waits for the TNT, which it is clicked against, and no support block ever goes in the TNT's spot. Off when
 * the TNT, the flint and steel or the obsidian runs out.
 */
@AutoService(Module.class)
public class TNTAura extends AutoTrap {
    private static final long TNT_FUSE_MS = 4_250L;

    public final NumberSetting tntDelay = num("TNTDelay", "Time between one TNT and the next", 0, 5000, 1000, 50, null, null).withSuffix("ms");
    public final BooleanSetting roof = bool("Roof", "Places a block above the TNT after it is lit", true).in(targets);
    public final BooleanSetting autoTrap = bool("AutoTrap", "Builds an obsidian cage around the target", true);
    public final BooleanSetting floor = bool("Floor", "Places obsidian under the target", true).in(targets);

    private long lastTnt;
    /** The TNT's spot over the current target, kept free of support blocks. */
    private BlockPos tntSpot;
    private BlockPos primedTntSpot;
    private long primedTntUntil;

    public TNTAura() {
        super("TNTAura", "Cages your enemies in obsidian and blows them up with TNT", false);
        head.set(true);
        face.set(true);
        legs.set(true);
        antiStep.set(false);
        antiStep.in(targets);
        moveAfter(targets, floor, legs, face, head, roof, antiStep);
        moveAfter(sequential, autoTrap);
        moveAfter(range, tntDelay);
        hide(logout);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        lastTnt = 0;
        tntSpot = null;
        primedTntSpot = null;
        primedTntUntil = 0;
    }

    @Override
    protected String blockName() {
        return "obsidian";
    }

    @Override
    protected boolean onlyObsidian() {
        return true;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        target = target(player);
        if (target == null) {
            tntSpot = null;
            return Collections.emptyList();
        }
        tntSpot = tntSpot(target);
        if (!autoTrap.get()) return Collections.emptyList();
        boolean primed = primed(tntSpot, System.currentTimeMillis());
        // The ceiling is one block ABOVE the TNT; the TNT cell itself must never contain obsidian.
        List<BlockPos> spots = TntCage.cage(SurroundMath.feet(box(target)), roof.get());
        int y = tntSpot.getY() - TntCage.TNT_LEVEL;
        spots.removeIf(pos -> switch (pos.getY() - y) {
            case -1 -> !floor.get();
            case 0 -> !legs.get();
            case 1 -> !face.get();
            case 2 -> !head.get();
            default -> false;
        });
        if (antiStep.get()) {
            for (BlockPos foot : SurroundMath.feet(box(target))) spots.add(foot.above(TntCage.TNT_LEVEL + 2));
        }
        if (!primed) spots.remove(tntSpot.relative(TntCage.opening(player.getEyePosition(), tntSpot)));
        spots.removeIf(pos -> player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > range.getDouble());
        return spots;
    }

    @Override
    protected boolean canSupport(BlockPos support) {
        if (tntSpot == null) return true;
        if (support.equals(tntSpot)) return false;
        return primed(tntSpot, System.currentTimeMillis()) || MC.player == null
                || !support.equals(tntSpot.relative(TntCage.opening(MC.player.getEyePosition(), tntSpot)));
    }

    private static BlockPos tntSpot(Entity target) {
        return TntCage.tnt(BlockPos.containing(target.getX(), Math.round(target.getBoundingBox().minY), target.getZ()));
    }

    @Override
    protected void afterPlacing(LocalPlayer player) {
        target = target(player);
        if (target == null || !target.isAlive() || MC.gameMode == null) return;
        BlockPos spot = tntSpot(target);
        long now = System.currentTimeMillis();
        if (primed(spot, now)) return;
        if (autoTrap.get() && BlockPlacer.findItem(player, stack -> stack.is(Items.OBSIDIAN), useInventory()) == BlockPlacer.NONE) {
            disable("no obsidian " + InventorySwap.where(useInventory()));
            return;
        }
        int tnt = BlockPlacer.findItem(player, stack -> stack.is(Items.TNT), useInventory());
        if (tnt == BlockPlacer.NONE) {
            disable("no TNT " + InventorySwap.where(useInventory()));
            return;
        }
        int flint = BlockPlacer.findItem(player, stack -> stack.is(Items.FLINT_AND_STEEL), useInventory());
        if (flint == BlockPlacer.NONE) {
            disable("no flint and steel " + InventorySwap.where(useInventory()));
            return;
        }
        if (player.getEyePosition().distanceTo(Vec3.atCenterOf(spot)) > range.getDouble()) return;
        Direction opening = TntCage.opening(player.getEyePosition(), spot);
        if (player.level().getBlockState(spot).is(Blocks.TNT)) {
            light(player, spot, flint, opening);
            return;
        }
        if (now - lastTnt < tntDelay.getLong()) return;
        ItemStack stack = BlockPlacer.stackAt(player, tnt);
        BlockPlacer.Placement click = BlockPlacer.plan(player, spot, stack);
        if (click == null) return;
        if (tnt >= 0 && tnt != player.getInventory().getSelectedSlot() && !AutoCrystal.canSwap(player)) return;
        if (!InventorySwap.ready(player, tnt)) return;
        boolean[] placed = {false};
        HotbarSwap.run(InventorySwap.mode(tnt, swap.get()), tnt, () -> {
            if (on(rotate)) {
                float[] face = AutoCrystal.sendable(player, aimAt(player, click.hit()));
                AimArbiter.sendNow(face[0], face[1]);
            }
            int held = tnt == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            placed[0] = BlockPlacer.place(player, click, held);
        });
        if (placed[0]) {
            lastTnt = now;
            // Ignite through the deliberately open wall before the cage closes around the fuse.
            light(player, spot, flint, opening);
        }
    }

    private boolean primed(BlockPos spot, long now) {
        if (!spot.equals(primedTntSpot)) return false;
        if (now < primedTntUntil) return true;
        primedTntSpot = null;
        primedTntUntil = 0;
        return false;
    }

    /** Flint and steel on the TNT face exposed through the temporary opening in its cage. */
    private void light(LocalPlayer player, BlockPos spot, int flint, Direction face) {
        if (!player.level().getBlockState(spot.relative(face)).canBeReplaced()) return;
        if (flint >= 0 && flint != player.getInventory().getSelectedSlot() && !AutoCrystal.canSwap(player)) return;
        if (!InventorySwap.ready(player, flint)) return;
        Vec3 centre = Vec3.atCenterOf(spot);
        Vec3 hit = centre.add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        Vec3 inside = centre.add(face.getStepX() * 0.49, face.getStepY() * 0.49, face.getStepZ() * 0.49);
        BlockHitResult visible = player.level().clip(new ClipContext(player.getEyePosition(), inside,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (visible.getType() != BlockHitResult.Type.BLOCK || !visible.getBlockPos().equals(spot) || visible.getDirection() != face) return;
        InteractionHand hand = flint == BlockPlacer.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        HotbarSwap.run(InventorySwap.mode(flint, swap.get()), flint == BlockPlacer.OFFHAND ? -1 : flint, () -> {
            if (on(rotate)) {
                float[] aim = AutoCrystal.sendable(player, aimAt(player, hit));
                AimArbiter.sendNow(aim[0], aim[1]);
            }
            if (MC.gameMode.useItemOn(player, hand, new BlockHitResult(hit, face, spot, false)).consumesAction()) {
                Swings.use(player, hand);
                primedTntSpot = spot.immutable();
                primedTntUntil = System.currentTimeMillis() + TNT_FUSE_MS;
            }
        });
    }
}
