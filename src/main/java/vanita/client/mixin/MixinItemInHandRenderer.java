package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import vanita.client.impl.modules.categories.misc.Swing;
import vanita.client.impl.modules.categories.render.ViewModel;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.shader.HandOutline;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Shader Hands: marks the first-person hand pass and gives its held items an outline colour. ViewModel: moves,
 * scales and turns the hands, plus its Misc tweaks. The class keeps its name; 26.3's ItemInHandRenderer is
 * FirstPersonHandsAndItemsRenderer.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class MixinItemInHandRenderer {

    @Inject(method = "submitHandsWithItems", at = @At("HEAD"))
    private void vanita$beginHandSubmit(float partialTicks, PoseStack poseStack, SubmitNodeCollector collector, PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
        HandOutline.beginSubmit();
    }

    @Inject(method = "submitHandsWithItems", at = @At("RETURN"))
    private void vanita$endHandSubmit(float partialTicks, PoseStack poseStack, SubmitNodeCollector collector, PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
        HandOutline.endSubmit();
    }

    /** Both item submits of submitArmWithItem (crossbow, everything else) hardcode the outline colour, the last int, to 0. */
    @ModifyArg(method = "submitArmWithItem",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"),
            index = 4)
    private int vanita$handItemOutline(int outlineColor) {
        return HandOutline.outlineColor(outlineColor);
    }

    /** ViewModel: the item's offset, scale and rotation, right before it is submitted (both submits). */
    @Inject(method = "submitArmWithItem",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void vanita$viewModelItem(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float frameInterp, float xRot,
                                      InteractionHand hand, float attack, ItemStack stack, float inverseArmHeight, PoseStack poseStack,
                                      SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        ViewModel viewModel = ViewModel.active();
        LocalPlayer player = MC.player;
        if (viewModel == null || player == null) return;
        boolean consumable = stack.has(DataComponents.FOOD) || stack.getItem() instanceof PotionItem;
        boolean eatingThis = consumable && player.getUseItem().getItem() == stack.getItem();
        if (eatingThis && player.isUsingItem() && !viewModel.eating.get()) return;
        NumberSetting[] position = viewModel.position(hand);
        NumberSetting[] rotation = viewModel.rotation(hand);
        NumberSetting[] scale = viewModel.scale(hand);
        float side = hand == InteractionHand.MAIN_HAND ? -1.0f : 1.0f;
        float x = eatingThis ? 0.0f : side * position[0].getFloat();
        float y = position[1].getFloat();
        float z = eatingThis ? 0.0f : position[2].getFloat();
        poseStack.scale(scale[0].getFloat(), scale[1].getFloat(), scale[2].getFloat());
        if (player.getMainArm() == HumanoidArm.LEFT) x = -x;
        poseStack.translate(x, y, z);
        poseStack.rotateDegrees(Axis.XN, rotation[0].getFloat());
        poseStack.rotateDegrees(Axis.YP, rotation[1].getFloat());
        poseStack.rotateDegrees(Axis.ZP, rotation[2].getFloat());
    }

    /** ViewModel Arm: the empty arm takes the main hand offset and scale. */
    @Inject(method = "renderPlayerArm", at = @At("HEAD"))
    private void vanita$viewModelArm(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, float inverseArmHeight, float attackValue,
                                     HumanoidArm arm, PlayerRenderState playerState, CallbackInfo ci) {
        ViewModel viewModel = ViewModel.active();
        LocalPlayer player = MC.player;
        if (viewModel == null || player == null || !viewModel.arm.get()) return;
        float x = -viewModel.mainX.getFloat();
        if (player.getMainArm() == HumanoidArm.LEFT) x = -x;
        poseStack.translate(x, viewModel.mainY.getFloat(), viewModel.mainZ.getFloat());
        poseStack.scale(viewModel.mainScaleX.getFloat(), viewModel.mainScaleY.getFloat(), viewModel.mainScaleZ.getFloat());
    }

    /** ViewModel SwingProgress (the attack value, index 5) and Lighter (the light, index 10), per hand. */
    @ModifyArgs(method = "submitHandsWithItems",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;submitArmWithItem(Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private void vanita$viewModelSwingAndLight(Args args) {
        if (Swing.isStatic()) {
            args.set(5, 0.0f);
        }
        args.set(5, Swing.stuckValue(args.<InteractionHand>get(4), args.<Float>get(5)));
        ViewModel viewModel = ViewModel.active();
        if (viewModel == null) return;
        InteractionHand hand = args.get(4);
        if (!Swing.isStatic()) {
            args.set(5, viewModel.swing(hand, args.<Float>get(5)));
        }
        if (viewModel.lighter.get()) args.set(10, ViewModel.FULL_BRIGHT);
    }

    /** ViewModel NoSway: the two turns of submitHandsWithItems are the xBob and yBob lag. */
    @WrapWithCondition(method = "submitHandsWithItems",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V"))
    private boolean vanita$viewModelSway(PoseStack poseStack, Axis axis, float degrees) {
        ViewModel viewModel = ViewModel.active();
        return viewModel == null || !viewModel.noSway.get();
    }

    @ModifyExpressionValue(method = "submitArmWithItem",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;isAutoSpinAttack:Z"))
    private boolean vanita$viewModelTrident(boolean spinning) {
        ViewModel viewModel = ViewModel.active();
        return spinning && (viewModel == null || !viewModel.noTridentAnim.get());
    }

    /** ViewModel InstantSwap: the item stays up instead of dipping while the held item changes (not for a shield). */
    @ModifyArgs(method = "applyItemArmTransform",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private void vanita$viewModelInstantSwap(Args args, @Local(argsOnly = true) HumanoidArm arm) {
        ViewModel viewModel = ViewModel.active();
        LocalPlayer player = MC.player;
        if (player == null) return;
        ItemStack held = player.getItemHeldByArm(arm);
        if (held.is(Items.SHIELD)) return;
        if (viewModel == null || !viewModel.instantSwap.get()) return;
        args.set(1, -0.52f);
    }

    /** ViewModel EatMultiplier: scales the up and down bob of eating and drinking. */
    @ModifyArgs(method = "applyEatTransform",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V", ordinal = 0))
    private void vanita$viewModelEatBob(Args args) {
        ViewModel viewModel = ViewModel.active();
        if (viewModel == null) return;
        args.set(1, args.<Float>get(1) * viewModel.eatMultiplier.getFloat());
    }
}
