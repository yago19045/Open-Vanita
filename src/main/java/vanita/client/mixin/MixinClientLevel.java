package vanita.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.Ambience;

@Mixin(ClientLevel.class)
public class MixinClientLevel {

    /** Chance per animated block that Cherry drops a petal at full Amount: about snow's density around the player. */
    @Unique
    private static final float VANITA$CHERRY_CHANCE = 0.02f;

    /**
     * Ambience Dusty: ash drifts around the blocks the level animates. Cherry: cherry leaf petals fall from the air
     * blocks under the open sky (any air block with Force), like snow. Both as many as Amount allows.
     */
    @Inject(method = "doAnimateTick", at = @At("TAIL"))
    private void vanita$ambienceParticles(int x, int y, int z, int range, RandomSource random, Block marker, BlockPos.MutableBlockPos pos, CallbackInfo ci) {
        Ambience.Weather weather = Ambience.weatherOverride();
        if (weather != Ambience.Weather.Dusty && weather != Ambience.Weather.Cherry) return;
        ClientLevel level = (ClientLevel) (Object) this;
        float amount = Ambience.INSTANCE.amount.get().floatValue();
        if (weather == Ambience.Weather.Dusty) {
            if (random.nextFloat() > 0.2f * amount) return;
            level.addParticle(random.nextBoolean() ? ParticleTypes.WHITE_ASH : ParticleTypes.ASH,
                    pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(), 0, 0, 0);
            return;
        }
        if (random.nextFloat() > VANITA$CHERRY_CHANCE * amount) return;
        if (!level.getBlockState(pos).isAir()) return;
        if (!Ambience.weatherForced() && pos.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())) return;
        level.addParticle(ParticleTypes.CHERRY_LEAVES,
                pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(), 0, 0, 0);
    }
}
