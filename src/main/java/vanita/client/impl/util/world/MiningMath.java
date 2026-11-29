package vanita.client.impl.util.world;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How fast a block breaks: vanilla's Player.getDestroySpeed times BlockBehaviour.getDestroyProgress on 1.21.11, for any
 * item, not only the held one. The first two methods are pure; the rest read the player.
 */
public final class MiningMath {
    /** Room for float error, so an exact multiple of the per-tick progress is not counted one tick late. */
    private static final double TICK_EPSILON = 1e-3;
    /** The MINING_EFFICIENCY attribute's maximum; vanilla clamps the Efficiency bonus to it. */
    private static final int MAX_EFFICIENCY_BONUS = 1024;

    private MiningMath() {}

    /**
     * Progress per tick; 1 breaks the block.
     *
     * @param toolSpeed   the item's own speed on the block (ItemStack.getDestroySpeed); 1 for the hand
     * @param efficiency  Efficiency level, 0 for none; it only counts when toolSpeed is above 1
     * @param haste       the higher of Haste and Conduit Power, as a level (amplifier + 1); 0 for none
     * @param fatigue     Mining Fatigue as a level; 0 for none
     * @param submerged   the SUBMERGED_MINING_SPEED attribute when the eye is in water, else 1
     * @param breakSpeed  the BLOCK_BREAK_SPEED attribute
     * @param hardness    the block's destroy speed; -1 never breaks, 0 breaks at once
     * @param correctTool the block drops with this item, or needs no tool
     */
    public static float progressPerTick(float toolSpeed, int efficiency, int haste, int fatigue, float submerged,
                                        boolean onGround, float breakSpeed, float hardness, boolean correctTool) {
        if (hardness < 0f) return 0f;
        float speed = toolSpeed;
        if (speed > 1f && efficiency > 0) speed += Math.min(efficiency * efficiency + 1, MAX_EFFICIENCY_BONUS);
        if (haste > 0) speed *= 1f + haste * 0.2f;
        if (fatigue > 0) {
            speed *= switch (fatigue) {
                case 1 -> 0.3f;
                case 2 -> 0.09f;
                case 3 -> 0.0027f;
                default -> 8.1E-4f;
            };
        }
        speed *= breakSpeed;
        speed *= submerged;
        if (!onGround) speed /= 5f;
        return speed / hardness / (correctTool ? 30f : 100f);
    }

    /** Ticks until {@code remaining} progress is made: 0 when nothing is left, MAX_VALUE when it never is. */
    public static int ticksToBreak(float perTick, float remaining) {
        if (remaining <= 0f) return 0;
        if (!(perTick > 0f)) return Integer.MAX_VALUE;
        return Math.max(1, (int) Math.ceil(remaining / (double) perTick - TICK_EPSILON));
    }

    /**
     * Ticks until a break at {@code threshold} goes out: the larger of the progress still to make and the server's own
     * gate, which checks the rate now times the ticks since START ({@code ticks}). 0 once it is due; MAX_VALUE when it
     * never is.
     */
    public static int ticksLeft(float perTick, float progress, float threshold, int ticks) {
        if (!(perTick > 0f)) return Integer.MAX_VALUE;
        int gate = (int) Math.ceil(threshold / (double) perTick - TICK_EPSILON) - ticks;
        return Math.max(ticksToBreak(perTick, threshold - progress), Math.max(0, gate));
    }

    /** Whether the player is effectively grounded, taking burrow/block-suffocation into account. */
    public static boolean isGrounded(LocalPlayer player) {
        if (player == null) return false;
        if (player.onGround()) return true;
        if (player.level() == null) return false;
        // In burrow or inside block collision, player.onGround() drops to false, causing 5x mining slowdown!
        BlockPos feet = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        BlockState feetState = player.level().getBlockState(feet);
        if (!feetState.isAir() && !feetState.canBeReplaced()) return true;
        BlockPos below = feet.below();
        BlockState belowState = player.level().getBlockState(below);
        return !belowState.isAir() && !belowState.canBeReplaced() && Math.abs(player.getDeltaMovement().y) < 0.2;
    }

    /** Progress per tick on {@code state} at {@code pos} with {@code tool} in the hand, from the player as they are now. */
    public static float progressPerTick(LocalPlayer player, BlockState state, BlockPos pos, ItemStack tool) {
        int haste = MobEffectUtil.hasDigSpeed(player) ? MobEffectUtil.getDigSpeedAmplification(player) + 1 : 0;
        MobEffectInstance fatigue = player.getEffect(MobEffects.MINING_FATIGUE);
        float submerged = player.isEyeInFluid(FluidTags.WATER)
                ? (float) player.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED) : 1f;
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        float hardness = state.getDestroySpeed(player.level(), pos);
        if (hardness < 0f && state.is(net.minecraft.world.level.block.Blocks.BEDROCK)) {
            hardness = 50.0f;
            if (tool.is(net.minecraft.tags.ItemTags.PICKAXES)) correct = true;
        }
        return progressPerTick(tool.getDestroySpeed(state), efficiency(tool), haste,
                fatigue == null ? 0 : fatigue.getAmplifier() + 1, submerged, isGrounded(player),
                (float) player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED), hardness,
                correct);
    }

    /**
     * The inventory slot whose item breaks the block fastest: the hotbar, or the whole main inventory. The selected
     * slot wins a tie; -1 when nothing beats the empty hand.
     */
    public static int bestSlot(LocalPlayer player, BlockState state, BlockPos pos, boolean wholeInventory) {
        Inventory inventory = player.getInventory();
        int selected = inventory.getSelectedSlot();
        float best = progressPerTick(player, state, pos, ItemStack.EMPTY);
        int bestSlot = -1;
        float held = progressPerTick(player, state, pos, inventory.getItem(selected));
        if (held > best) {
            best = held;
            bestSlot = selected;
        }
        int end = wholeInventory ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
        for (int slot = 0; slot < end; slot++) {
            if (slot == selected) continue;
            float speed = progressPerTick(player, state, pos, inventory.getItem(slot));
            if (speed > best) {
                best = speed;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    /** The stack's Efficiency level; 0 for none. */
    public static int efficiency(ItemStack stack) {
        ItemEnchantments enchantments = stack.getEnchantments();
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            if (holder.is(Enchantments.EFFICIENCY)) return enchantments.getLevel(holder);
        }
        return 0;
    }
}
