package vanita.client.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import vanita.client.impl.modules.categories.render.Animations;

/**
 * Animations Static: the idle arm sway. It reads ageInTicks straight from the state, which other
 * features need intact, so the age is zeroed only as the sway's input, and only for player models.
 */
@Mixin(HumanoidModel.class)
public class MixinHumanoidModel {

    @ModifyArg(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/AnimationUtils;bobModelPart(Lnet/minecraft/client/model/geom/ModelPart;FF)V"),
            index = 1)
    private float vanita$staticIdleSway(float ageInTicks) {
        return (Object) this instanceof PlayerModel && Animations.playerStatic() ? 0f : ageInTicks;
    }
}
