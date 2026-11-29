package vanita.client.mixin;

import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(Options.class)
public class MixinOptions {

    /** Raises the FOV slider's upper bound; the only 110 in the constructor is IntRange(30, 110). */
    @ModifyConstant(method = "<init>", constant = @Constant(intValue = 110))
    private int vanita$raiseFovLimit(int original) {
        return 200;
    }
}
