package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's FastLadder: on ladders and vines, jump climbs and sneak descends at Speed; walking holds you in place. */
@AutoService(Module.class)
public class FastLadder extends Module {
    public final NumberSetting speed = num("Speed", "Climbing speed", 0, 1, 0.2, 0.01, null, null);

    public FastLadder() {
        super("FastLadder", "Makes you move faster on ladders", Category.MOVEMENT);
        listen(MoveEvent.class, this::onMove);
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || !player.onClimbable()) return;
        Input keys = player.input.keyPresses;
        double y;
        if (keys.jump()) y = speed.getDouble();
        else if (keys.shift()) y = -speed.getDouble();
        else if (keys.forward() || keys.backward()) y = 0;
        else return;
        event.setY(y);
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, y, motion.z);
    }
}
