package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.combat.CrystalDamage;
import vanita.client.impl.util.combat.CrystalSpots;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Pushes a crystal into the enemy with a piston. It picks the spot near the target where a crystal does the most
 * damage (at least MinDamage, at most MaxSelfDamage to you), puts the crystal on obsidian beside that spot and a
 * piston behind it facing the spot, with a redstone block to power it, all in one tick: the server moves the piston at
 * the end of its tick, once the crystal is already there, and the crystal slides into the spot. Then it hits the
 * crystal. A piston or a power source already in place is used. The piston faces where the server thinks you look, so
 * its aim always goes out before it, Rotate or not. It waits while the AutoCrystal has a spot of its own.
 */
@AutoService(Module.class)
public class PistonCrystal extends PlaceModule {
    public final NumberSetting targetRange = num("TargetRange", "How far the target can be", 1, 12, 6, 0.5, null, null).withSuffix("b");
    public final NumberSetting placeRange = num("PlaceRange", "How far the blocks and the crystal are placed", 1, 6, 5, 0.1, null, null).withSuffix("b");
    public final NumberSetting breakRange = num("BreakRange", "How far the crystal is hit", 1, 6, 5, 0.1, null, null).withSuffix("b");
    public final NumberSetting minDamage = num("MinDamage", "The least damage to the target worth a crystal", 0, 36, 6, 0.5, null, null).withSuffix("hp");
    public final NumberSetting maxSelfDamage = num("MaxSelfDamage", "The most damage to you a crystal may do", 0, 36, 8, 0.5, null, null).withSuffix("hp");
    public final BooleanSetting safety = bool("Safety", "Never a crystal that would kill you", true);
    public final NumberSetting placeDelay = num("PlaceDelay", "Time between one push and the next", 0, 2000, 250, 10, null, null).withSuffix("ms");
    public final BooleanSetting breakCrystal = bool("Break", "Hits the pushed crystal", true);
    public final NumberSetting breakDelay = num("BreakDelay", "Time between two hits", () -> this.breakCrystal.get(), 0, 1000, 50, 10, null, null).withSuffix("ms");
    public final BooleanSetting oldPlace = bool("1.12", "A crystal needs two free blocks over its base", false);
    public final BooleanSetting inAir = bool("InAir", "Also targets players in the air", true);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Skips players without armor", false);

    /** A setup: the crystal's end spot, the side it comes from, the piston and the power source to place (null: there). */
    private record Setup(BlockPos end, Direction side, BlockPos piston, BlockPos power, float damage) {
        BlockPos base() {
            return PistonCrystalMath.base(end, side);
        }
    }

    private Player target;
    private long lastPush;
    private long lastHit;
    private String missing;

    public PistonCrystal() {
        super("PistonCrystal", "Pushes crystals into your enemies with a piston", Category.COMBAT, false);
        // Reordered first: it finds the shared settings by Delay and FadeTime, which hide takes off.
        ownSettingsFirst();
        hide(delay, blocksPerTick, strictDirection, raytrace, attack, render, fill, outline, lineWidth, fade, fadeTime);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        target = null;
        lastPush = 0;
        lastHit = 0;
        missing = null;
    }

    @Override
    public String getInfo() {
        return target == null ? null : target.getGameProfile().name();
    }

    /** Nothing for the shared round: the piston, the power and the crystal go together in {@link #afterPlacing}. */
    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        return Collections.emptyList();
    }

    @Override
    protected int blockSlot(LocalPlayer player) {
        return pistonSlot(player);
    }

    @Override
    protected String blockName() {
        return "pistons";
    }

    @Override
    protected void afterPlacing(LocalPlayer player) {
        target = target(player);
        if (target == null || player.isPassenger() || player.isSleeping() || MultiTask.shouldPause(this)) return;
        // The AutoCrystal has a spot of its own: its crystal goes first.
        if (AutoCrystal.hasPlace()) return;
        long now = System.currentTimeMillis();
        if (breakCrystal.get() && now - lastHit >= breakDelay.getLong() && hit(player)) {
            lastHit = now;
            return;
        }
        if (now - lastPush < placeDelay.getLong()) return;
        int piston = pistonSlot(player);
        int power = BlockPlacer.findItem(player, stack -> stack.is(Items.REDSTONE_BLOCK), useInventory());
        int crystal = BlockPlacer.findItem(player, stack -> stack.is(Items.END_CRYSTAL), useInventory());
        // No pistons: the shared round already says so.
        if (piston == BlockPlacer.NONE || !told(crystal, "crystals")) return;
        Setup setup = setup(player, power != BlockPlacer.NONE);
        if (setup == null) return;
        if (setup.power() != null && !told(power, "redstone blocks")) return;
        if (push(player, setup, piston, power, crystal)) lastPush = now;
    }

    /** Says once that an item is missing; true when it is there. */
    private boolean told(int slot, String what) {
        if (slot != BlockPlacer.NONE) {
            if (what.equals(missing)) missing = null;
            return true;
        }
        if (!what.equals(missing)) ChatUtil.sendMessage(getName() + ": no " + what + " " + InventorySwap.where(useInventory()));
        missing = what;
        return false;
    }

    private int pistonSlot(LocalPlayer player) {
        return BlockPlacer.findItem(player, stack -> stack.is(Items.PISTON) || stack.is(Items.STICKY_PISTON), useInventory());
    }

    // ---- Target ----

    /** The enemy closest to you within TargetRange. */
    private Player target(LocalPlayer player) {
        Player best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || other.isCreative()) continue;
            if (ignoreNakeds.get() && !armored(other)) continue;
            if (!inAir.get() && !other.onGround()) continue;
            double distance = player.distanceTo(other);
            if (distance > targetRange.getDouble() || distance >= bestDistance) continue;
            best = other;
            bestDistance = distance;
        }
        return best;
    }

    // ---- Damage ----

    /** The damage to the target of a crystal exploding at {@code center}, or -1 when it is not worth it or not safe. */
    private float worth(LocalPlayer player, Vec3 center) {
        float self = CrystalDamage.damage(player, player.getBoundingBox(), center, MC.level);
        if (self > maxSelfDamage.getFloat()) return -1;
        if (safety.get() && self >= player.getHealth() + player.getAbsorptionAmount() - 0.5f) return -1;
        float damage = CrystalDamage.damage(target, target.getBoundingBox(), center, MC.level);
        return damage >= minDamage.getFloat() ? damage : -1;
    }

    // ---- Setup ----

    /** The best setup: the end spots by damage, each side, each piston spot. */
    private Setup setup(LocalPlayer player, boolean hasPower) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition();
        BlockPos feet = target.blockPosition();
        List<Setup> ends = new ArrayList<>();
        for (BlockPos end : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 3, 2))) {
            if (!free(level, end) || !free(level, end.above())) continue;
            if (CrystalSpots.distance(eye, CrystalSpots.crystalBox(end.below())) > breakRange.getDouble()) continue;
            float damage = worth(player, CrystalSpots.crystalCenter(end.below()));
            if (damage >= 0) ends.add(new Setup(end.immutable(), null, null, null, damage));
        }
        ends.sort(Comparator.comparingDouble((Setup s) -> s.damage()).reversed());
        for (Setup end : ends) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                Setup setup = setup(player, end.end(), side, end.damage(), hasPower);
                if (setup != null) return setup;
            }
        }
        return null;
    }

    private Setup setup(LocalPlayer player, BlockPos end, Direction side, float damage, boolean hasPower) {
        Level level = player.level();
        BlockPos base = PistonCrystalMath.base(end, side);
        BlockState baseState = level.getBlockState(base);
        if (!baseState.is(Blocks.OBSIDIAN) && !baseState.is(Blocks.BEDROCK)) return null;
        BlockPos crystal = PistonCrystalMath.crystalSpot(end, side);
        if (!level.getBlockState(crystal).isAir() && !level.getBlockState(crystal).is(Blocks.FIRE)) return null;
        if (oldPlace.get() && !level.getBlockState(crystal.above()).isAir()) return null;
        if (!level.getEntities(null, CrystalSpots.room(base)).isEmpty()) return null;
        if (!reach(player, Vec3.atCenterOf(base))) return null;
        Direction facing = side.getOpposite();
        for (BlockPos piston : PistonCrystalMath.pistonSpots(end, side)) {
            Setup setup = pistonSetup(player, end, side, facing, piston, damage, hasPower);
            if (setup != null) return setup;
        }
        return null;
    }

    /** A piston at {@code piston}: one there facing the right way, or room for one; and its power. */
    private Setup pistonSetup(LocalPlayer player, BlockPos end, Direction side, Direction facing, BlockPos piston, float damage, boolean hasPower) {
        Level level = player.level();
        if (!reach(player, Vec3.atCenterOf(piston))) return null;
        BlockState head = level.getBlockState(piston.relative(facing));
        if (!head.isAir() && head.getPistonPushReaction() != PushReaction.POPPED) return null;
        BlockState state = level.getBlockState(piston);
        boolean there = state.getBlock() instanceof PistonBaseBlock;
        if (there && (state.getValue(PistonBaseBlock.FACING) != facing || state.getValue(PistonBaseBlock.EXTENDED))) return null;
        if (!there && !state.canBeReplaced()) return null;
        if (powered(level, piston, facing)) {
            // Powered and still in: it cannot move. Powered and empty: the piston alone does it.
            if (there) return null;
            return BlockPlacer.plan(player, piston, new ItemStack(Items.PISTON), on(airPlace)) == null ? null
                    : new Setup(end, side, piston, null, damage);
        }
        if (!hasPower) return null;
        boolean pistonFirst = !there && BlockPlacer.plan(player, piston, new ItemStack(Items.PISTON), on(airPlace)) != null;
        for (Direction dir : PistonCrystalMath.powerSides(facing)) {
            BlockPos power = piston.relative(dir);
            if (blocksCrystal(power, end, side) || !level.getBlockState(power).canBeReplaced()) continue;
            if (!reach(player, Vec3.atCenterOf(power))) continue;
            // The first block needs something to click; the second clicks the first.
            boolean powerFirst = BlockPlacer.plan(player, power, new ItemStack(Items.REDSTONE_BLOCK), on(airPlace)) != null;
            if (pistonFirst || powerFirst) return new Setup(end, side, there ? null : piston, power, damage);
        }
        return null;
    }

    /** A power source next to {@code piston} on a side other than its front, as PistonBaseBlock checks it. */
    private static boolean powered(Level level, BlockPos piston, Direction facing) {
        for (Direction dir : Direction.values()) {
            if (dir != facing && level.hasSignal(piston.relative(dir), dir)) return true;
        }
        return false;
    }

    /** A block there would stop the crystal: its spot, the spot it slides into, or the block over either. */
    private static boolean blocksCrystal(BlockPos pos, BlockPos end, Direction side) {
        BlockPos crystal = PistonCrystalMath.crystalSpot(end, side);
        return pos.equals(end) || pos.equals(end.above()) || pos.equals(crystal) || pos.equals(crystal.above());
    }

    private static boolean free(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private boolean reach(LocalPlayer player, Vec3 point) {
        return player.getEyePosition().distanceTo(point) <= placeRange.getDouble();
    }

    // ---- Push ----

    /** The piston and its power, in whichever order has something to click, then the crystal. True when all went out. */
    private boolean push(LocalPlayer player, Setup setup, int piston, int power, int crystal) {
        List<BlockPos> order = new ArrayList<>();
        if (setup.piston() != null) order.add(setup.piston());
        if (setup.power() != null) order.add(setup.power());
        if (order.size() == 2 && BlockPlacer.plan(player, setup.piston(), new ItemStack(Items.PISTON), on(airPlace)) == null) Collections.reverse(order);
        for (BlockPos pos : order) {
            boolean isPiston = pos.equals(setup.piston());
            if (!placeBlock(player, pos, isPiston ? piston : power, isPiston ? setup.side() : null)) return false;
        }
        return placeCrystal(player, setup.base(), crystal);
    }

    /** One block; a piston ({@code side} not null) is placed looking towards {@code side}, so it faces back. */
    private boolean placeBlock(LocalPlayer player, BlockPos pos, int slot, Direction side) {
        if (!swapReady(player, slot)) return false;
        BlockPlacer.Placement click = BlockPlacer.plan(player, pos, BlockPlacer.stackAt(player, slot), on(airPlace));
        if (click == null) return false;
        boolean[] placed = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            boolean rotated = false;
            float[] pistonFace = null;
            if (side != null) {
                float[] aim = aimAt(player, click.hit());
                pistonFace = AutoCrystal.sendable(player, PistonCrystalMath.pistonAim(aim[0], aim[1], side));
                AimArbiter.sendNow(pistonFace[0], pistonFace[1]);
                rotated = true;
            } else if (on(rotate)) {
                float[] face = AutoCrystal.sendable(player, aimAt(player, click.hit()));
                AimArbiter.sendNow(face[0], face[1]);
                rotated = true;
            }
            int held = slot == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            boolean airClick = click.neighbor().equals(click.pos());
            // The client predicts the piston from its own look: with the camera looking down it would face up, and the
            // server's push would then grow a head over it that only this client has. Predict with the sent aim.
            float yRot = player.getYRot();
            float xRot = player.getXRot();
            if (pistonFace != null) {
                player.setYRot(pistonFace[0]);
                player.setXRot(pistonFace[1]);
            }
            try {
                placed[0] = airClick && held != BlockPlacer.OFFHAND && AntiCheat.grimAirPlace()
                        ? BlockPlacer.placeFromOffhand(player, click)
                        : BlockPlacer.place(player, click, held);
            } finally {
                if (pistonFace != null) {
                    player.setYRot(yRot);
                    player.setXRot(xRot);
                }
            }
            if (rotated && AntiCheat.snapBack()) AimArbiter.sendNow(player.getYRot(), player.getXRot());
        });
        if (placed[0]) MultiTask.notePlaced(pos);
        return placed[0];
    }

    private boolean placeCrystal(LocalPlayer player, BlockPos base, int slot) {
        if (!swapReady(player, slot)) return false;
        Vec3 hit = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        boolean[] placed = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            if (on(rotate)) {
                float[] face = AutoCrystal.sendable(player, aimAt(player, hit));
                AimArbiter.sendNow(face[0], face[1]);
            }
            InteractionHand hand = slot == BlockPlacer.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            placed[0] = MC.gameMode.useItemOn(player, hand, new BlockHitResult(hit, Direction.UP, base, false)).consumesAction();
            if (placed[0]) Swings.use(player, hand);
            if (on(rotate) && AntiCheat.snapBack()) AimArbiter.sendNow(player.getYRot(), player.getXRot());
        });
        return placed[0];
    }

    /** The slot can be used now: held, or a swap Speedmine and eating allow and an inventory click is not waiting on. */
    private static boolean swapReady(LocalPlayer player, int slot) {
        if (slot >= 0 && slot != player.getInventory().getSelectedSlot()
                && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return false;
        return InventorySwap.ready(player, slot);
    }

    // ---- Break ----

    /** Hits the crystal near the target that does the most damage within the limits. True when one was hit. */
    private boolean hit(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        EndCrystal best = null;
        float bestDamage = -1;
        Predicate<Entity> crystals = entity -> entity instanceof EndCrystal && entity.isAlive();
        for (Entity entity : MC.level.getEntities(target, target.getBoundingBox().inflate(4.0), crystals)) {
            EndCrystal crystal = (EndCrystal) entity;
            if (CrystalSpots.distance(eye, crystal.getBoundingBox()) > Math.min(breakRange.getDouble(), player.entityInteractionRange())) continue;
            float damage = worth(player, crystal.position());
            if (damage > bestDamage) {
                best = crystal;
                bestDamage = damage;
            }
        }
        if (best == null) return false;
        if (on(rotate)) {
            AABB box = best.getBoundingBox();
            Vec3 point = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
            float[] face = AutoCrystal.sendable(player, aimAt(player, point));
            AimArbiter.sendNow(face[0], face[1]);
        }
        MC.gameMode.attack(player, best);
        Swings.attack(player);
        if (on(rotate) && AntiCheat.snapBack()) AimArbiter.sendNow(player.getYRot(), player.getXRot());
        return true;
    }
}
