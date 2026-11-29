package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.MoveUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's FastWeb. Plain and LagBack: sneaking in a web drops you at VSpeed (Upwards: jump rises), Horizontal walks at
 * Speed times the sprint speed. Strict drops by speeding up the game instead. Grim tells the server you broke the
 * webs you touch while you move, so it lets you through.
 */
@AutoService(Module.class)
public class FastWeb extends Module {
    public enum Mode { Plain, Strict, LagBack, Grim }

    public final EnumSetting<Mode> mode = enm("Mode", "How you get through webs", Mode.Plain);
    public final BooleanSetting horizontal = bool("Horizontal", "Walks faster in webs", () -> mode.get() != Mode.Grim, false);
    public final NumberSetting speed = num("Speed", "Horizontal speed", () -> mode.get() != Mode.Grim && horizontal.get(), 1, 2, 1, 0.05, null, null);
    public final BooleanSetting vertical = bool("Vertical", "Falls faster through webs while sneaking", () -> mode.get() != Mode.Grim, false);
    public final NumberSetting vSpeed = num("VSpeed", "Vertical speed", () -> mode.get() != Mode.Grim && vertical.get(), 1, 2, 1, 0.05, null, null);
    public final BooleanSetting upwards = bool("Upwards", "Jump rises through webs", () -> mode.get() != Mode.Grim && vertical.get(), false);

    private boolean timerSet;

    public FastWeb() {
        super("FastWeb", "Makes you faster in cobwebs", Category.MOVEMENT);
        drawn.set(false);
        listen(MotionEvent.class, this::onMotion);
        listen(MoveEvent.class, this::onMove);
    }

    @Override
    public void onDisable() {
        setTimer(1f);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || mode.get() != Mode.Grim) return;
        if (!player.onGround() && player.input.keyPresses.jump() && inWeb(player)) player.setSprinting(false);
    }

    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (!event.pre() || player == null || MC.level == null || mode.get() != Mode.Grim) return;
        if (player.position().distanceToSqr(player.xo, player.yo, player.zo) == 0) return;
        BlockPos.betweenClosedStream(player.getBoundingBox()).map(BlockPos::immutable)
                .filter(pos -> MC.level.getBlockState(pos).is(Blocks.COBWEB))
                .forEach(pos -> {
                    player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, pos, Direction.UP));
                    player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.UP));
                });
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MoveUtil.sinceSetback() < 500 || !inWeb(player) || mode.get() == Mode.Grim) {
            setTimer(1f);
            return;
        }
        if (vertical.get()) {
            boolean falling = player.input.keyPresses.shift() && !player.onGround();
            if (falling && mode.get() == Mode.Strict) {
                setTimer(vSpeed.getFloat() * 6f);
            } else {
                setTimer(1f);
                if (falling) setY(player, event, -vSpeed.getDouble());
            }
            if (upwards.get() && player.input.keyPresses.jump() && mode.get() != Mode.Strict) setY(player, event, vSpeed.getDouble());
        } else {
            setTimer(1f);
        }
        if (horizontal.get() && MoveUtil.moving(player)) {
            double[] v = MoveUtil.strafe(player, MoveUtil.baseSpeed(player, true) * speed.getDouble());
            event.setHorizontal(v[0], v[1]);
            player.setDeltaMovement(v[0], player.getDeltaMovement().y, v[1]);
        }
    }

    private static void setY(LocalPlayer player, MoveEvent event, double y) {
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, y, motion.z);
        event.setY(y);
    }

    private static boolean inWeb(LocalPlayer player) {
        return BlockPos.betweenClosedStream(player.getBoundingBox()).anyMatch(pos -> MC.level.getBlockState(pos).is(Blocks.COBWEB));
    }

    /** Only touches GameTimer while FastWeb owns it. */
    private void setTimer(float value) {
        if (value == 1f && !timerSet) return;
        GameTimer.set(value);
        timerSet = value != 1f;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
