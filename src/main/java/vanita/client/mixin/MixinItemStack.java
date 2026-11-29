package vanita.client.mixin;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.Glint;

/** Glint's Never and Always item lists. */
@Mixin(ItemStack.class)
public class MixinItemStack {
    @Inject(method = "hasFoil", at = @At("HEAD"), cancellable = true)
    private void vanita$glintOverride(CallbackInfoReturnable<Boolean> cir) {
        Boolean foil = Glint.foil((ItemStack) (Object) this);
        if (foil != null) cir.setReturnValue(foil);
    }
}
