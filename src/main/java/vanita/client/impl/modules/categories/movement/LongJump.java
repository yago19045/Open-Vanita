package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.player.SpeedMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's LongJump, NCP style: a boost of 1.35 the speed, a jump that multiplies it by 1.6835 or 1.395 in turn, a
 * 0.66 brake, then a slow decay by 1/159. JumpSpeed scales the base speed; UseTimer runs the game at 1.0888;
 * AutoDisable turns it off on a setback.
 */
@AutoService(Module.class)
public class LongJump extends Module {
    public final NumberSetting jumpSpeed = num("JumpSpeed", "How far you jump", 0, 5, 1, 0.05, null, null);
    public final BooleanSetting inLiquid = bool("InLiquid", "Also in water and lava", false);
    public final BooleanSetting useTimer = bool("UseTimer", "Speeds up the game a little", true);
    public final BooleanSetting autoDisable = bool("AutoDisable", "Turns off when the server sets you back", true);

    private double speed;
    private double lastDistance;
    private int stage = 4;
    private boolean high;
    private boolean timerSet;

    public LongJump() {
        super("LongJump", "Makes you jump fast and far", Category.MOVEMENT);
        listen(MoveEvent.class, this::onMove);
        listen(MotionEvent.class, this::onMotion);
    }

    @Override
    public void onEnable() {
        stage = 4;
        speed = 0;
        lastDistance = 0;
    }

    @Override
    public void onDisable() {
        setTimer(1f);
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || headBlocked(player) || ((player.isInWater() || player.isInLava()) && !inLiquid.get())
                || player.isFallFlying() || player.isSpectator()) return;
        boolean setback = MoveUtil.sinceSetback() < 250;
        if (useTimer.get()) setTimer(setback ? 1f : 1.0888f);
        if (setback && autoDisable.get()) {
            disable();
            return;
        }
        boolean moving = MoveUtil.moving(player);
        double base = SpeedMath.BASE_SPEED * 2.0 * jumpSpeed.getDouble();
        double y = event.movement().y;
        if (stage == 1 && moving) {
            speed = 1.35 * MoveUtil.potionSpeed(player, base, false) - 0.01;
        } else if (stage == 2 && moving) {
            y = 0.42 + MoveUtil.jumpBoost(player);
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, y, motion.z);
            speed *= high ? 1.6835 : 1.395;
        } else if (stage == 3) {
            speed = lastDistance - 0.66 * (lastDistance - MoveUtil.potionSpeed(player, base, true));
            high = !high;
        } else {
            if (stage > 0) stage = moving ? 1 : 0;
            speed = lastDistance - lastDistance / 159.0;
        }
        speed = Math.max(speed, MoveUtil.potionSpeed(player, base, false));
        double[] v = moving ? MoveUtil.strafe(player, speed) : new double[]{0, 0};
        event.set(v[0], y, v[1]);
        if (moving) stage++;
    }

    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (!event.pre() || player == null) return;
        if (!MoveUtil.moving(player)) stage = 4;
        lastDistance = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
    }

    private static boolean headBlocked(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        int x = player.blockPosition().getX();
        int z = player.blockPosition().getZ();
        return !MC.level.noCollision(player, new AABB(x, box.minY, z, x + 1, box.maxY, z + 1).deflate(1e-7));
    }

    /** Only touches GameTimer while LongJump owns it. */
    private void setTimer(float value) {
        if (value == 1f && !timerSet) return;
        GameTimer.set(value);
        timerSet = value != 1f;
    }
}
