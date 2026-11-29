package vanita.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** TickShift: an extra tick puts the arm swing back, which 26.3 keeps in LivingEntity's SwingState. */
@Mixin(LivingEntity.SwingState.class)
public interface SwingStateAccessor {
    @Accessor("currentSwing")
    LivingEntity.SwingDescription vanita$currentSwing();

    @Accessor("currentSwing")
    void vanita$setCurrentSwing(LivingEntity.SwingDescription swing);

    @Accessor("ticks")
    int vanita$ticks();

    @Accessor("ticks")
    void vanita$setTicks(int ticks);

    @Accessor("oldAnimation")
    float vanita$oldAnimation();

    @Accessor("oldAnimation")
    void vanita$setOldAnimation(float animation);

    @Accessor("animation")
    float vanita$animation();

    @Accessor("animation")
    void vanita$setAnimation(float animation);
}
