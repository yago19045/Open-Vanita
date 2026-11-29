package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.MoveUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Flight. Vanilla: creative flight at Speed. Static: you hang still and move at Speed, jump and sneak go up and
 * down at VSpeed (with Vertical), Glide sinks you. JetPack: jump pushes you up. Source: you fly where you look.
 * AntiKick: Plain drops every movement packet 0.04 lower each half second, Alternative bobs you 0.04 up and down.
 */
@AutoService(Module.class)
public class Flight extends Module {
    public enum Mode { Vanilla, Static, JetPack, Source }
    public enum AntiKick { None, Plain, Alternative }

    public final EnumSetting<Mode> mode = enm("Mode", "How you fly", Mode.Vanilla);
    public final NumberSetting speed = num("Speed", "Flying speed", 0.1, 10, 1, 0.1);
    public final BooleanSetting vertical = bool("Vertical", "Static: jump and sneak move you up and down", () -> mode.get() == Mode.Static, false);
    public final NumberSetting vSpeed = num("VSpeed", "Static: vertical speed", () -> mode.get() == Mode.Static && vertical.get(), 0, 5, 1, 0.1, null, null);
    public final NumberSetting glide = num("Glide", "Static: sinking speed", () -> mode.get() == Mode.Static, 0, 5, 0, 0.01, null, null);
    public final EnumSetting<AntiKick> antiKick = enm("AntiKick", "Keeps the server from kicking you for flying", AntiKick.None);
    public final BooleanSetting accelerate = bool("Accelerate", "Speeds up over time", false);
    public final NumberSetting accelMin = num("AccelMin", "Accelerate: starting speed", accelerate::get, 0, 5, 1, 0.1, null, null);
    public final NumberSetting accelTime = num("AccelTime", "Accelerate: time to full speed", accelerate::get, 0.1, 10, 1, 0.1, null, null).withSuffix("s");

    /** When the acceleration started; reset by standing still and by the server moving you. */
    private volatile long accelStart;
    /** Static: ticks jump was held, for AntiKick Alternative. */
    private int jumpTicks;
    private boolean bobDown;
    private long lastDrop;
    /** AntiKick Plain: the drop given to this tick's packet, undone after it. */
    private double dropped;

    public Flight() {
        super("Flight", "Allows you to fly using magic", Category.MOVEMENT);
        mode.onChange(m -> {
            if (isEnabled() && MC.player != null) MC.player.getAbilities().flying = false;
        });
        listen(MoveEvent.class, this::onMove);
        listen(MotionEvent.class, this::onMotion);
        listen(PacketEvent.Receive.class, e -> {
            if (e.packet() instanceof ClientboundTeleportEntityPacket) accelStart = System.currentTimeMillis();
        });
    }

    @Override
    public void onEnable() {
        accelStart = System.currentTimeMillis();
    }

    @Override
    public void onDisable() {
        LocalPlayer player = MC.player;
        if (player == null || mode.get() != Mode.Vanilla) return;
        player.getAbilities().flying = player.getAbilities().mayfly && player.getAbilities().flying;
        player.getAbilities().setFlyingSpeed(0.05f);
    }

    private double effectiveSpeed() {
        if (!accelerate.get()) return speed.getDouble();
        return MoveUtil.accelerated(speed.getDouble(), accelMin.getDouble(), accelTime.getDouble(), accelStart);
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (!MoveUtil.moving(player)) accelStart = System.currentTimeMillis();
        switch (mode.get()) {
            case Vanilla -> {
                player.getAbilities().flying = true;
                player.getAbilities().setFlyingSpeed((float) (effectiveSpeed() * 0.05));
            }
            case Static -> staticMove(player, event);
            case Source -> {
                double speed = effectiveSpeed();
                setHorizontal(player, event, speed);
                if (!MoveUtil.moving(player)) {
                    event.setY(0);
                } else {
                    float forward = player.input.getMoveVector().y;
                    event.setY(-Math.signum(forward) * Math.sin(Math.toRadians(player.getXRot())) * speed);
                }
            }
            default -> {}
        }
        if (antiKick.get() == AntiKick.Alternative && !player.onGround()) {
            double bob = bobDown ? -0.04 : 0.04;
            event.setY(event.movement().y + bob);
            player.setDeltaMovement(player.getDeltaMovement().add(0, bob, 0));
            bobDown = !bobDown;
        }
    }

    private void staticMove(LocalPlayer player, MoveEvent event) {
        double up = vertical.get() ? vSpeed.getDouble() : 0;
        double y;
        if (player.input.keyPresses.jump()) {
            jumpTicks++;
            if (antiKick.get() == AntiKick.Alternative) {
                if (jumpTicks >= 18) up = -0.1;
                if (jumpTicks >= 21) jumpTicks = 0;
            }
            y = up;
        } else if (player.input.keyPresses.shift()) {
            y = -up;
        } else {
            y = 0;
            if (!player.verticalCollision && glide.getDouble() != 0) y = -glide.getDouble();
        }
        event.setY(y);
        double[] horizontal = setHorizontal(player, event, effectiveSpeed());
        player.setDeltaMovement(horizontal[0], y, horizontal[1]);
    }

    /** The move goes {@code speed} along the keys held, nowhere without keys. */
    private static double[] setHorizontal(LocalPlayer player, MoveEvent event, double speed) {
        double[] motion = MoveUtil.moving(player) ? MoveUtil.strafe(player, speed) : new double[] {0, 0};
        event.setHorizontal(motion[0], motion[1]);
        return motion;
    }

    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (event.pre()) {
            if (mode.get() == Mode.JetPack && MC.options.keyJump.isDown()) {
                player.setDeltaMovement(player.getDeltaMovement().add(0, effectiveSpeed() * 0.1, 0));
            }
            // Mio lowers the packet's Y; our MotionEvent is not mutable, so the position is lowered around the send.
            if (antiKick.get() == AntiKick.Plain && !player.onGround() && System.currentTimeMillis() - lastDrop >= 500) {
                lastDrop = System.currentTimeMillis();
                dropped = 0.04;
                player.setPosRaw(player.getX(), player.getY() - dropped, player.getZ());
            }
        } else if (dropped != 0) {
            player.setPosRaw(player.getX(), player.getY() + dropped, player.getZ());
            dropped = 0;
        }
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
