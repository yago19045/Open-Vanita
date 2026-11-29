package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.SortedSet;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * When someone has almost broken a block of your surround that stands on obsidian or bedrock, puts a firework rocket
 * on that obsidian, inside the block's space: once the block breaks, the rocket is in the room a crystal needs there,
 * so no crystal can go in. A rocket already there is enough.
 */
@AutoService(Module.class)
public class Blocker extends Module {
    /** Break stages run 0 to 9. */
    private static final float STAGES = 10f;

    public final NumberSetting delay = num("Delay", "Ticks between two rockets", 0, 20, 0, 1, null, null).withSuffix("t");
    public final EnumSetting<SwapMode> swap = enm("Swap", "How the rocket gets into your hand", SwapMode.Silent);
    public final BooleanSetting inventory = bool("Inventory", "Also takes rockets from the main inventory, swapping with Alt", true);
    public final BooleanSetting rotate = bool("Rotate", "Looks at the spot before placing the rocket", true);
    public final NumberSetting progress = num("Progress", "How far broken a block must be", 0, 1, 0.9, 0.05, null, null);
    public final BooleanSetting groundOnly = bool("GroundOnly", "Only while you stand on blocks (or a ladder)", false);
    public final BooleanSetting pauseOnFlying = bool("PauseOnFlying", "Pauses while you fly with an elytra", false);
    public final BooleanSetting pauseInFluid = bool("PauseInFluid", "Pauses while you are in water or lava", false);
    public final BooleanSetting surroundOnly = bool("SurroundOnly", "Only while Surround or SelfTrap is on", true);

    private int wait;

    public Blocker() {
        super("Blocker", "Blocks the crystal spot of a surround block about to break with a firework", Category.COMBAT);
    }

    @Override
    public void onEnable() {
        wait = 0;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || !player.isAlive()) return;
        if (wait > 0) {
            wait--;
            return;
        }
        if (groundOnly.get() && !player.onGround() && !(MC.level.getBlockState(player.blockPosition()).getBlock() instanceof LadderBlock)) return;
        if (pauseOnFlying.get() && player.isFallFlying()) return;
        if (pauseInFluid.get() && (player.isInWater() || player.isInLava())) return;
        if (surroundOnly.get() && !enabled("Surround") && !enabled("SelfTrap")) return;
        if (MultiTask.shouldPause(this)) return;
        boolean useInventory = inventory.get() && swap.get() != SwapMode.None;
        int slot = BlockPlacer.findItem(player, stack -> stack.is(Items.FIREWORK_ROCKET), useInventory);
        if (slot == BlockPlacer.NONE) return;
        for (BlockPos block : surround(player)) {
            BlockPos base = block.below();
            BlockState state = MC.level.getBlockState(base);
            if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) continue;
            if (broken(player, block) < progress.getFloat()) continue;
            if (rocketIn(block)) continue;
            if (place(player, base, slot)) wait = delay.getInt();
            // One rocket a tick: the swap is used.
            return;
        }
    }

    /** The blocks beside the ones your feet are in, not your own. */
    private static Set<BlockPos> surround(LocalPlayer player) {
        Set<BlockPos> feet = new LinkedHashSet<>();
        AABB box = new AABB(player.getX() - 0.3, player.getY(), player.getZ() - 0.3, player.getX() + 0.3, player.getY() + 0.4, player.getZ() + 0.3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            feet.add(pos.immutable());
        }
        Set<BlockPos> out = new LinkedHashSet<>();
        for (BlockPos pos : feet) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(side);
                if (!feet.contains(next)) out.add(next);
            }
        }
        return out;
    }

    /** A rocket already in the two blocks a crystal on the block under {@code block} would need. */
    private static boolean rocketIn(BlockPos block) {
        AABB room = new AABB(block.getX(), block.getY(), block.getZ(), block.getX() + 1, block.getY() + 2, block.getZ() + 1);
        return !MC.level.getEntitiesOfClass(FireworkRocketEntity.class, room).isEmpty();
    }

    private boolean place(LocalPlayer player, BlockPos base, int slot) {
        if (slot >= 0 && slot != player.getInventory().getSelectedSlot()
                && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return false;
        if (!InventorySwap.ready(player, slot)) return false;
        Vec3 hit = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        InteractionHand hand = slot == BlockPlacer.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        boolean[] placed = {false};
        HotbarSwap.run(MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get())), slot, () -> {
            if (rotate.get()) {
                Vec3 eye = player.getEyePosition();
                float[] aim = AutoCrystal.sendable(player, RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z));
                AimArbiter.sendNow(aim[0], aim[1]);
            }
            placed[0] = MC.gameMode.useItemOn(player, hand, new BlockHitResult(hit, Direction.UP, base, false)).consumesAction();
            if (placed[0]) Swings.use(player, hand);
        });
        return placed[0];
    }

    /** How far someone else has broken {@code pos}, 0 to 1. */
    private static float broken(LocalPlayer player, BlockPos pos) {
        SortedSet<BlockDestructionProgress> breaking = MC.level.destructionProgress().get(pos.asLong());
        if (breaking == null) return 0;
        int stage = -1;
        for (BlockDestructionProgress progress : breaking) {
            if (progress.getId() != player.getId()) stage = Math.max(stage, progress.getProgress());
        }
        return (stage + 1) / STAGES;
    }

    private static boolean enabled(String name) {
        Module module = Manager.MODULE.getModuleByName(name);
        return module != null && module.isEnabled();
    }
}
