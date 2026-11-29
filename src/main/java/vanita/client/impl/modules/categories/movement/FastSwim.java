package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.MoveUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's FastSwim: in water or lava you move at Speed (0.12 per tick per point), half while sneaking; jump and sneak
 * go up and down at VSpeed with Vertical, otherwise you sink by Glide. Accelerate ramps up from AccelMin. Waits
 * 500 ms after a setback, and steps aside while Speedmine's break is about to land.
 */
@AutoService(Module.class)
public class FastSwim extends Module {
    private static final double UNIT = 0.12;

    public final BooleanSetting water = bool("Water", "In water", false);
    public final NumberSetting waterSpeed = num("WaterSpeed", "Speed in water", 0.1, 3, 1, 0.05, null, null).in(water);
    public final BooleanSetting lava = bool("Lava", "In lava", true);
    public final NumberSetting lavaSpeed = num("LavaSpeed", "Speed in lava", 0.1, 3, 1, 0.05, null, null).in(lava);
    public final BooleanSetting vertical = bool("Vertical", "Jump and sneak move you up and down", false);
    public final NumberSetting vSpeed = num("VSpeed", "Vertical speed", 0.1, 2, 1, 0.05, null, null).in(vertical);
    public final NumberSetting glide = num("Glide", "How fast you sink otherwise", 0, 5, 0.05, 0.01, null, null);
    public final BooleanSetting accelerate = bool("Accelerate", "Speeds up over time", false);
    public final NumberSetting accelMin = num("AccelMin", "Starting speed", 0, 5, 1, 0.05, null, null).in(accelerate);
    public final NumberSetting accelTime = num("AccelTime", "Time to full speed", 0.1, 10, 1, 0.1, null, null).withSuffix("s").in(accelerate);

    private long start;

    public FastSwim() {
        super("FastSwim", "Makes you move faster while in liquids", Category.MOVEMENT);
        listen(MoveEvent.class, this::onMove);
    }

    private boolean inLiquid(LocalPlayer player) {
        return (player.isInLava() && lava.get()) || (player.isInWater() && water.get());
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || !inLiquid(player) || player.isFallFlying() || !player.onGround()) return;
        player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        Speedmine.MineView mine = Speedmine.primary();
        if (!inLiquid(player) || player.isFallFlying() || MoveUtil.sinceSetback() < 500 || (mine != null && mine.ticksLeft() <= 1)) {
            start = System.currentTimeMillis();
            return;
        }
        if (!MoveUtil.moving(player)) start = System.currentTimeMillis();
        double up = vertical.get() ? UNIT * vSpeed.getDouble() : 0;
        double speed = UNIT * (player.isInWater() && water.get() ? waterSpeed.getDouble() : lavaSpeed.getDouble());
        if (accelerate.get()) speed = MoveUtil.accelerated(speed, UNIT * accelMin.getDouble(), accelTime.getDouble(), start);

        double y;
        if (player.input.keyPresses.jump()) {
            y = up;
        } else if (player.input.keyPresses.shift()) {
            y = -up;
            speed /= 2;
        } else {
            y = !player.verticalCollision ? -glide.getDouble() : 0;
        }
        double[] v = MoveUtil.strafe(player, speed);
        event.set(v[0], y, v[1]);
        player.setDeltaMovement(new Vec3(v[0], y, v[1]));
    }
}
