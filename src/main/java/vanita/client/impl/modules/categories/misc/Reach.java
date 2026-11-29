package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.Swings;
import vanita.client.mixin.MinecraftAccessor;
import vanita.client.impl.modules.categories.player.FastUse;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Reach: sets your block and entity reach to Modifier, and adds illegal interactions. LiquidPlace places
 * blocks against water and lava, GhostHand opens containers through walls, AirPlace places in the air at the end
 * of your reach, Boats stops boats from being placed, and NoEntityTrace lets the crosshair go through entities
 * while you hold the chosen items.
 */
@AutoService(Module.class)
public class Reach extends Module {
    public final NumberSetting modifier = num("Modifier", "Your reach", 1.0, 7.0, 5.0, 0.1, null, null).withSuffix("m");
    public final BooleanSetting liquidPlace = bool("LiquidPlace", "Places blocks against water and lava", false);
    public final BooleanSetting ghostHand = bool("GhostHand", "Opens containers through walls", false);
    public final BooleanSetting boats = bool("Boats", "Stops boats from being placed", false);
    public final BooleanSetting airPlace = bool("AirPlace", "Places blocks in the air at the end of your reach", false);
    public final BooleanSetting grim = bool("Grim", "Places with the other hand, swapped in for the place", false).in(airPlace);
    public final BooleanSetting noEntityTrace = bool("NoEntityTrace", "The crosshair goes through entities", false);
    public final BooleanSetting pickaxe = bool("Pickaxe", "While holding a pickaxe", true).in(noEntityTrace);
    public final BooleanSetting food = bool("Food", "While holding food", false).in(noEntityTrace);
    public final BooleanSetting crystals = bool("Crystals", "While holding end crystals", false).in(noEntityTrace);
    public final BooleanSetting all = bool("All", "Whatever you hold", false).in(noEntityTrace);

    private int airPlaceDelay;
    /** GhostHand clicks through useItemOn itself; this keeps that click out of the hook. */
    private boolean redirecting;

    public Reach() {
        super("Reach", "Changes your reach and allows illegal interactions", Category.MISC);
        drawn.set(false);
        listen(PacketEvent.Send.class, this::onSend);
    }

    private static Reach active() {
        Reach module = Manager.MODULE.get(Reach.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** MixinPlayer: the reach for the local player, or NaN to keep the attribute. */
    public static double range() {
        Reach module = active();
        return module == null ? Double.NaN : module.modifier.getDouble();
    }

    /** MixinMinecraft.pick: with NoEntityTrace, an entity under the crosshair gives way to the block behind it. */
    public static HitResult filterPick(LocalPlayer player, HitResult result, float partialTicks, Entity camera) {
        Reach module = active();
        if (module == null || !(result instanceof EntityHitResult) || !module.tracesThrough(player.getMainHandItem())) return result;
        double range = player.blockInteractionRange();
        Vec3 eye = camera.getEyePosition(partialTicks);
        HitResult block = camera.pick(range, partialTicks, false);
        if (block.getLocation().closerThan(eye, range)) return block;
        Vec3 end = block.getLocation();
        return BlockHitResult.miss(end, Direction.getApproximateNearest(end.x - eye.x, end.y - eye.y, end.z - eye.z), BlockPos.containing(end));
    }

    private boolean tracesThrough(ItemStack held) {
        if (!noEntityTrace.get()) return false;
        if (all.get()) return true;
        return (food.get() && held.has(DataComponents.FOOD)) || (crystals.get() && held.is(Items.END_CRYSTAL))
                || (pickaxe.get() && held.is(ItemTags.PICKAXES));
    }

    /** MixinMultiPlayerGameMode.useItemOn: GhostHand clicks the container behind the wall instead; null to go on. */
    public static InteractionResult ghostHand(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        Reach module = active();
        if (module == null || !module.ghostHand.get() || module.redirecting || MC.gameMode == null) return null;
        BlockHitResult ghost = ghostTarget(player);
        if (ghost == null || ghost.getBlockPos().equals(hit.getBlockPos())) return null;
        module.redirecting = true;
        try {
            return MC.gameMode.useItemOn(player, hand, ghost);
        } finally {
            module.redirecting = false;
        }
    }

    /** The first container on your line of sight, through any block that is not one. */
    private static BlockHitResult ghostTarget(LocalPlayer player) {
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getViewVector(1f).scale(player.blockInteractionRange()));
        return BlockGetter.traverseBlocks(from, to, null, (context, pos) -> {
            BlockEntity entity = MC.level.getBlockEntity(pos);
            if (entity == null || entity instanceof SignBlockEntity || MC.level.getBlockState(pos).getBlock() instanceof BedBlock) return null;
            return MC.level.getBlockState(pos).getShape(MC.level, pos).clip(from, to, pos);
        }, context -> null);
    }

    /** MixinMinecraft.startUseItem: LiquidPlace, true when it placed and the vanilla use should not run. */
    public static boolean liquidPlace() {
        Reach module = active();
        LocalPlayer player = MC.player;
        if (module == null || !module.liquidPlace.get() || player == null || MC.gameMode == null || player.isUsingItem()) return false;
        InteractionHand hand = blockHand(player);
        if (hand == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 to = eye.add(player.getViewVector(1f).scale(player.blockInteractionRange()));
        BlockHitResult fluid = MC.level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
        if (fluid.getType() != HitResult.Type.BLOCK || MC.level.getFluidState(fluid.getBlockPos()).isEmpty()) return false;
        if (MC.hitResult != null && MC.hitResult.getType() != HitResult.Type.MISS
                && MC.hitResult.getLocation().distanceToSqr(eye) < fluid.getLocation().distanceToSqr(eye)) return false;
        BlockPos pos = fluid.getBlockPos();
        if (!MC.level.getBlockState(pos).canBeReplaced()) return false;
        Direction side = support(pos);
        if (side == null) return false;
        BlockPos neighbor = pos.relative(side);
        Direction face = side.getOpposite();
        Vec3 hitVec = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        if (MC.gameMode.useItemOn(player, hand, new BlockHitResult(hitVec, face, neighbor, false)).consumesAction()) Swings.use(player, hand);
        ((MinecraftAccessor) MC).vanita$setRightClickDelay(FastUse.placeDelay());
        return true;
    }

    /** A solid block next to {@code pos} to click against. */
    private static Direction support(BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (!MC.level.getBlockState(pos.relative(dir)).canBeReplaced()) return dir;
        }
        return null;
    }

    private static InteractionHand blockHand(LocalPlayer player) {
        if (player.getMainHandItem().getItem() instanceof BlockItem) return InteractionHand.MAIN_HAND;
        if (player.getOffhandItem().getItem() instanceof BlockItem) return InteractionHand.OFF_HAND;
        return null;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (airPlaceDelay > 0) airPlaceDelay--;
        if (!airPlace.get() || player == null || MC.level == null || MC.gameMode == null || MC.gui.screen() != null) return;
        if (airPlaceDelay != 0 || !MC.options.keyUse.isDown() || player.isUsingItem() || player.getMainHandItem().has(DataComponents.FOOD)) return;
        if (!(MC.hitResult instanceof BlockHitResult aim) || aim.getType() != HitResult.Type.MISS) return;
        BlockPos pos = aim.getBlockPos();
        if (!MC.level.getBlockState(pos).canBeReplaced() || !MC.level.getBlockState(pos).getFluidState().isEmpty()) return;
        InteractionHand hand = blockHand(player);
        if (hand == null) return;
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        if (grim.get()) {
            // The block moves to the other hand on the server for the place, then comes back.
            InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
            player.connection.send(new ServerboundUseItemOnPacket(other, hit, 0));
            player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
        } else if (!MC.gameMode.useItemOn(player, hand, hit).consumesAction()) {
            return;
        }
        Swings.use(player, hand);
        airPlaceDelay = 4;
    }

    private void onSend(PacketEvent.Send event) {
        if (boats.get() && MC.player != null && event.packet() instanceof ServerboundUseItemOnPacket use
                && MC.player.getItemInHand(use.hand()).getItem() instanceof BoatItem) {
            event.setCancelled(true);
        }
    }
}
