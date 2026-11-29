package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.models.Timer;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's AutoFarm: plants the seeds in your hand, bone meals young crops and breaks grown ones, on the block you look
 * at (Crosshair) or all around you (Sphere), BPT blocks per tick.
 */
@AutoService(Module.class)
public class AutoFarm extends Module {
    public enum Mode { Crosshair, Sphere }

    public final EnumSetting<Mode> mode = enm("Mode", "The block you look at, or every block in Range", Mode.Crosshair);
    public final NumberSetting range = num("Range", "Sphere: how far around you", () -> mode.get() == Mode.Sphere, 1, 6, 4, 0.1, null, null).withSuffix("m");
    public final NumberSetting bpt = num("BPT", "Blocks handled per tick", 1, 8, 1, 1);
    public final BooleanSetting place = bool("Place", "Plants the seeds in your hand", false);
    public final BooleanSetting rotate = bool("Rotate", "Looks at each block", false);
    public final BooleanSetting fertilize = bool("Fertilize", "Bone meals crops that are still growing", false);
    public final BooleanSetting remove = bool("Remove", "Breaks crops", false);
    public final NumberSetting removeDelay = num("RemoveDelay", "Wait between breaks", 0, 5, 0.5, 0.1).withSuffix("s").in(remove);
    public final BooleanSetting onlyGrown = bool("OnlyGrown", "Only grown crops", true).in(remove);
    public final BooleanSetting crops = bool("Crops", "Which crops", true);
    public final BooleanSetting wheat = bool("Wheat", "", true).in(crops);
    public final BooleanSetting carrots = bool("Carrots", "", true).in(crops);
    public final BooleanSetting potatoes = bool("Potatoes", "", true).in(crops);
    public final BooleanSetting beetroots = bool("Beetroots", "", false).in(crops);
    public final BooleanSetting sugarCane = bool("SugarCane", "", false).in(crops);
    public final BooleanSetting trees = bool("Trees", "Saplings", false).in(crops);

    private final Timer removed = new Timer();
    private int done;

    @Override
    public boolean isFarm() {
        return true;
    }

    public AutoFarm() {
        super("AutoFarm", "Farms your crops for you", Category.PLAYER);
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        done = 0;
        for (BlockPos pos : targets(player)) {
            if (done >= bpt.getInt()) break;
            BlockHitResult hit = MC.level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            handle(player, pos, hit.getDirection());
        }
    }

    private List<BlockPos> targets(LocalPlayer player) {
        if (mode.get() == Mode.Crosshair) {
            return MC.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? List.of(hit.getBlockPos()) : List.of();
        }
        List<BlockPos> out = new ArrayList<>();
        Vec3 pos = player.position();
        double r = range.getDouble();
        int reach = Mth.ceil(r);
        BlockPos origin = player.blockPosition();
        for (int x = -reach; x <= reach; x++) {
            for (int y = -reach; y <= reach; y++) {
                for (int z = -reach; z <= reach; z++) {
                    BlockPos cell = origin.offset(x, y, z);
                    if (Vec3.atCenterOf(cell).distanceTo(pos) <= r) out.add(cell);
                }
            }
        }
        out.sort(Comparator.comparingDouble(cell -> Vec3.atCenterOf(cell).distanceToSqr(pos)));
        return out;
    }

    private void handle(LocalPlayer player, BlockPos pos, Direction face) {
        BlockState state = MC.level.getBlockState(pos);
        InteractionHand seeds = hand(player, stack -> plantable(stack.getItem()));
        if (place.get() && seeds != null && canPlant(pos, state, player.getItemInHand(seeds).getItem())) {
            use(player, pos, Vec3.atCenterOf(pos), seeds);
            return;
        }
        if (!plantable(state.getBlock().asItem())) return;
        boolean grown = grown(state, pos);
        InteractionHand boneMeal = hand(player, stack -> stack.is(Items.BONE_MEAL));
        if (fertilize.get() && !grown && boneMeal != null && !state.is(Blocks.SUGAR_CANE)) {
            use(player, pos, Vec3.atBottomCenterOf(pos), boneMeal);
        } else if (remove.get() && !(state.getBlock() instanceof SaplingBlock) && removed.passedMs((long) (removeDelay.getDouble() * 1000))
                && (grown || !onlyGrown.get())) {
            aim(player, Vec3.atCenterOf(pos));
            MC.gameMode.continueDestroyBlock(pos, face);
            Swings.attack(player);
            removed.reset();
            done++;
        }
    }

    private void use(LocalPlayer player, BlockPos pos, Vec3 at, InteractionHand hand) {
        aim(player, at);
        MC.gameMode.useItemOn(player, hand, new BlockHitResult(at, Direction.UP, pos, false));
        Swings.use(player, hand);
        done++;
    }

    private void aim(LocalPlayer player, Vec3 at) {
        if (!rotate.get()) return;
        Vec3 eye = player.getEyePosition();
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, at.x, at.y, at.z);
        AimArbiter.request(this, AimArbiter.PLAYER, rotation[0], rotation[1]);
    }

    private boolean canPlant(BlockPos pos, BlockState state, Item item) {
        if (!(item instanceof BlockItem blockItem)) return false;
        boolean airAbove = MC.level.getBlockState(pos.above()).isAir();
        if (blockItem.getBlock() instanceof CropBlock) return state.is(Blocks.FARMLAND) && airAbove;
        if (blockItem.getBlock() instanceof SaplingBlock) return state.is(BlockTags.DIRT) && airAbove;
        if (!(blockItem.getBlock() instanceof SugarCaneBlock) || !airAbove) return false;
        if (!state.is(BlockTags.DIRT) && !state.is(BlockTags.SAND)) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = pos.relative(direction);
            if (MC.level.getFluidState(side).is(FluidTags.WATER) || MC.level.getBlockState(side).is(Blocks.FROSTED_ICE)) return true;
        }
        return false;
    }

    private boolean grown(BlockState state, BlockPos pos) {
        if (state.getBlock() instanceof CropBlock crop) return crop.isMaxAge(state);
        // Only the cane above the bottom one: the bottom one keeps growing.
        if (state.getBlock() instanceof SugarCaneBlock) return MC.level.getBlockState(pos.below()).is(Blocks.SUGAR_CANE);
        return false;
    }

    private static InteractionHand hand(LocalPlayer player, Predicate<ItemStack> matches) {
        if (matches.test(player.getMainHandItem())) return InteractionHand.MAIN_HAND;
        if (matches.test(player.getOffhandItem())) return InteractionHand.OFF_HAND;
        return null;
    }

    private boolean plantable(Item item) {
        if (item instanceof BlockItem blockItem && blockItem.getBlock() instanceof SaplingBlock) return trees.get();
        return (item == Items.WHEAT_SEEDS && wheat.get()) || (item == Items.CARROT && carrots.get())
                || (item == Items.POTATO && potatoes.get()) || (item == Items.BEETROOT_SEEDS && beetroots.get())
                || (item == Items.SUGAR_CANE && sugarCane.get());
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
