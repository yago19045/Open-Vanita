package vanita.client.mixin;

import net.minecraft.client.model.object.crystal.EndCrystalModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import vanita.client.impl.modules.categories.render.Animations;

/**
 * Animations Crystal: spin speed and bounce height, as multipliers on setupAnim's own values.
 * The runtime jar has no local variable names, so the locals go by type and ordinal: setupAnim's
 * only float locals are the angle (slot 2, stored first) and the lift (slot 3, stored second).
 */
@Mixin(EndCrystalModel.class)
public class MixinEndCrystalModel {

    /** ageInTicks * 3: the angle every rotating part reads. */
    @ModifyVariable(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/EndCrystalRenderState;)V",
            at = @At("STORE"), ordinal = 0)
    private float vanita$crystalSpeed(float angle) {
        return angle * Animations.crystalSpeed();
    }

    /** getY(ageInTicks) * 16: the outer glass's lift; the glass parts hang off it. See Animations.crystalLift. */
    @ModifyVariable(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/EndCrystalRenderState;)V",
            at = @At("STORE"), ordinal = 1)
    private float vanita$crystalBounce(float lift) {
        return Animations.crystalLift(lift, Animations.crystalBounce());
    }
}
