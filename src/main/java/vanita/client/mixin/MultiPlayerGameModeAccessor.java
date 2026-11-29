package vanita.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MultiPlayerGameMode.class)
public interface MultiPlayerGameModeAccessor {
    /** The block being mined, while isDestroying. */
    @Accessor("destroyBlockPos")
    BlockPos vanita$destroyPos();

    /** The hotbar slot the server was last told about. */
    @Accessor("carriedIndex")
    int vanita$carriedIndex();

    /** Records a slot sent by hand, so vanilla's next sync compares with what the server really has. */
    @Accessor("carriedIndex")
    void vanita$setCarriedIndex(int slot);

    /** Sends the selected hotbar slot now if the server has another one, instead of on the next tick. */
    @Invoker("ensureHasSentCarriedItem")
    void vanita$syncSlot();

    /** Sends the packet the action builds with the next block-prediction sequence, like vanilla's own mining. */
    @Invoker("startPrediction")
    void vanita$startPrediction(ClientLevel level, PredictiveAction action);

    /** Vanilla break delay (5 ticks / 250 ms) */
    @Accessor("destroyDelay")
    int vanita$destroyDelay();

    @Accessor("destroyDelay")
    void vanita$setDestroyDelay(int delay);

    /** Speedmine: drops vanilla's own break when it aborts its block. */
    @Accessor("isDestroying")
    void vanita$setDestroying(boolean destroying);

    @Accessor("destroyProgress")
    void vanita$setDestroyProgress(float progress);
}
