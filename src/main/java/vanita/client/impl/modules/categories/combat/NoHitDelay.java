package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Removes vanilla's 10 tick wait after a swing that hits nothing, so the next click attacks at once. */
@AutoService(Module.class)
public class NoHitDelay extends Module {
    public NoHitDelay() {
        super("NoHitDelay", "Removes the vanilla attack delay after a missed swing", Category.COMBAT);
    }

    /** TickEvent, before Minecraft.tick reads the attack key. */
    @Override
    public void onTick() {
        MC.missTime = 0;
    }
}
