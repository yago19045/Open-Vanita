package vanita.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    /** Ticks since the last attack; getAttackStrengthScale divides it by the held item's delay and clamps it. */
    @Accessor("attackStrengthTicker")
    int vanita$attackStrengthTicker();

    /** Sets a bit of the synced living flags: 1 is using an item, 2 with the offhand. FakePlayer raises its shield. */
    /** NoJumpDelay: ticks before holding jump jumps again. */
    @Accessor("noJumpDelay")
    void vanita$setNoJumpDelay(int ticks);

    @Accessor("noJumpDelay")
    int vanita$noJumpDelay();

    /** TickShift: an extra tick does not count down the item in use. */
    @Accessor("useItemRemaining")
    void vanita$setUseItemRemaining(int ticks);

    /** TickShift: the arm swing an extra tick must not advance (see SwingStateAccessor). */
    @Accessor("swingState")
    LivingEntity.SwingState vanita$swingState();

    @Invoker("setLivingEntityFlag")
    void vanita$setLivingEntityFlag(int flag, boolean on);
}
