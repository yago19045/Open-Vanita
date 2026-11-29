package vanita.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SimpleAnimatedParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TotemParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.PopParticles;

@Mixin(TotemParticle.class)
public abstract class MixinTotemParticle extends SimpleAnimatedParticle {

    protected MixinTotemParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, float f) {
        super(level, x, y, z, sprites, f);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vanita$customTotemColor(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites, CallbackInfo ci) {
        if (PopParticles.isNormalActive()) {
            float[] rgb = PopParticles.getNormalColor();
            this.setColor(rgb[0], rgb[1], rgb[2]);
        }
    }
}
