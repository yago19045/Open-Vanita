package vanita.client.mixin;

import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.util.player.GameTimer;

@Mixin(DeltaTracker.Timer.class)
public abstract class MixinDeltaTrackerTimer {

    /** GameTimer: msPerTick is final in 1.21.11, so the tick length the provider hands back is divided instead. */
    @Redirect(method = "advanceGameTime", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/floats/FloatUnaryOperator;apply(F)F"))
    private float vanita$gameTimer(FloatUnaryOperator provider, float msPerTick) {
        return provider.apply(msPerTick) / GameTimer.get();
    }
}
