package vanita.client.mixin;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import vanita.client.impl.util.render.chams.ChamsHolder;
import vanita.client.impl.util.render.chams.ChamsStyle;

/** Carries the Chams style of the entity from its extraction to its submission. */
@Mixin(EntityRenderState.class)
public class MixinEntityRenderState implements ChamsHolder {
    @Unique
    private ChamsStyle vanita$chams;

    @Override
    public ChamsStyle vanita$getChams() {
        return vanita$chams;
    }

    @Override
    public void vanita$setChams(ChamsStyle style) {
        vanita$chams = style;
    }
}
