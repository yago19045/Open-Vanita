package vanita.client.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.util.player.HotbarSwap;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.player.LocalPlayer;
import vanita.client.impl.util.player.InventoryActions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Unique;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.BlockBreakEvent;
import vanita.client.impl.event.events.UseItemEvent;
import vanita.client.impl.modules.categories.misc.Reach;
import vanita.client.impl.modules.categories.combat.Arrows;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.modules.categories.client.AntiCheat;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import vanita.client.impl.modules.categories.player.ItemSaver;
import vanita.client.impl.modules.categories.player.NoInteract;
import vanita.client.impl.modules.categories.player.InventoryTweaks;
import vanita.client.impl.modules.categories.movement.NoSlow;
import vanita.client.impl.modules.categories.movement.Fireworks;
import net.minecraft.world.inventory.ContainerInput;

@Mixin(MultiPlayerGameMode.class)
public class MixinMultiPlayerGameMode {

    /** HotbarSwap: a Silent hold has the item only in the server's hand; the tick's slot sync must not undo it. */
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;ensureHasSentCarriedItem()V"))
    private void vanita$keepServerSwap(MultiPlayerGameMode self) {
        if (!HotbarSwap.serverHeld()) ((MultiPlayerGameModeAccessor) self).vanita$syncSlot();
    }

    /** Speedmine: a click on a block it takes never starts vanilla mining. */
    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void vanita$startDestroy(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        if (Speedmine.click(pos)) cir.setReturnValue(true);
        else if (ItemSaver.blocksMining()) cir.setReturnValue(false);
    }

    /**
     * Speedmine: vanilla's break delay never runs while it is on, so holding the click goes straight back to
     * startDestroyBlock, which Speedmine takes. GrimV3: holding the click on a block it mines sends no vanilla mining
     * packets.
     */
    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void vanita$continueDestroy(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        if (!AntiCheat.grimV3() && Speedmine.active()) {
            ((MultiPlayerGameModeAccessor) (Object) this).vanita$setDestroyDelay(0);
        }
        if (AntiCheat.grimV3() && Speedmine.owns(pos)) cir.setReturnValue(true);
        else if (ItemSaver.blocksMining()) cir.setReturnValue(false);
    }

    /** Speedmine: letting go of the click sends no ABORT; Speedmine aborts its own block. */
    @WrapWithCondition(method = "stopDestroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private boolean vanita$stopDestroyPacket(ClientPacketListener connection, Packet<?> packet) {
        return AntiCheat.grimV3() || !Speedmine.active();
    }

    /** Reach GhostHand: the click goes to the container behind the wall. */
    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void vanita$ghostHand(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        InteractionResult result = Reach.ghostHand(player, hand, hit);
        if (result != null) cir.setReturnValue(result);
        else if (NoSlow.eatsInstead(hand, hit)) cir.setReturnValue(InteractionResult.FAIL);
        // Fireworks AntiWaste: nothing is placed, and Minecraft.startUseItem goes on to use the rocket as an item.
        else if (Fireworks.antiWaste(hand)) cir.setReturnValue(InteractionResult.PASS);
        else {
            // NoInteract: the item is used instead of the container.
            InteractionResult instead = NoInteract.beforeUseOn(player, hit);
            if (instead != null) cir.setReturnValue(instead);
            else vanita.client.impl.modules.categories.movement.Sprint.beforeUseOn(player, hit);
        }
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void vanita$afterUseOn(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        NoInteract.afterUseOn(player);
    }

    /** UseItemEvent: a module may hold back the local player's item use (ElytraFly, Fireworks). */
    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void vanita$useItem(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (player != net.minecraft.client.Minecraft.getInstance().player) return;
        UseItemEvent event = new UseItemEvent(hand);
        Events.post(event);
        if (event.isCancelled()) cir.setReturnValue(InteractionResult.PASS);
    }

    /** InventoryTweaks: FastArmor and XCarryTweaks turn a shift right-click into their own clicks. */
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void vanita$inventoryTweaks(int containerId, int slot, int button, ContainerInput type, Player player, CallbackInfo ci) {
        if (InventoryTweaks.beforeClick(containerId, slot, button, type, player)) ci.cancel();
    }

    /** NoSlow StrictInventory: around each inventory click. */
    @Inject(method = "handleContainerInput", at = @At("HEAD"))
    private void vanita$beforeClick(int containerId, int slot, int button, ContainerInput type, Player player, CallbackInfo ci) {
        NoSlow.beforeClick();
        InventoryActions.beforeClick(player instanceof LocalPlayer local ? local : null);
    }

    @Inject(method = "handleContainerInput", at = @At("TAIL"))
    private void vanita$afterClick(int containerId, int slot, int button, ContainerInput type, Player player, CallbackInfo ci) {
        InventoryActions.afterClick(player instanceof LocalPlayer local ? local : null);
        NoSlow.afterClick();
    }

    /** The block destroyBlock is breaking, for BlockBreakEvent once it is gone. */
    @Unique private BlockState vanita$breaking;

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void vanita$beforeBreak(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        vanita$breaking = level == null ? null : level.getBlockState(pos);
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void vanita$afterBreak(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockState state = vanita$breaking;
        vanita$breaking = null;
        if (cir.getReturnValueZ() && state != null) Events.post(new BlockBreakEvent(pos.immutable(), state));
    }

    /** Arrows: the best arrow goes first in the inventory before the bow lets go, or the shot is held back. */
    @Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
    private void vanita$release(Player player, CallbackInfo ci) {
        if (Arrows.beforeRelease(player)) ci.cancel();
    }
}
