package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.screens.DeathScreen;
import vanita.client.impl.modules.Module;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's AutoRespawn: presses respawn for you on the death screen. */
@AutoService(Module.class)
public class AutoRespawn extends Module {
    private long lastRespawn;

    public AutoRespawn() {
        super("AutoRespawn", "Respawns automatically", Category.MISC);
        drawn.set(false);
    }

    @Override
    public void onTick() {
        if (MC.player == null || !(MC.gui.screen() instanceof DeathScreen)) return;
        long now = System.currentTimeMillis();
        if (now - lastRespawn < 150) return;
        MC.player.respawn();
        lastRespawn = now;
    }
}
