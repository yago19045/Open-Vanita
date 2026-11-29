package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import vanita.client.mixin.LivingEntityAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's NoJumpDelay: holding jump jumps again as soon as you land, without vanilla's 10-tick wait. */
@AutoService(Module.class)
public class NoJumpDelay extends Module {
    public NoJumpDelay() {
        super("NoJumpDelay", "Removes the jumping delay", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (MC.player != null) ((LivingEntityAccessor) MC.player).vanita$setNoJumpDelay(0);
    }
}
