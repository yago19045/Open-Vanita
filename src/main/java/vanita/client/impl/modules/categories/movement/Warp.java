package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.player.TickShift;

import java.util.ArrayDeque;
import java.util.Deque;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Warp: standing still charges ticks, moving spends them. Plain counts the charge itself and spends it with the
 * game timer at Boost (the whole client ticks faster, one movement packet per tick, so the dash is smooth and each
 * tick is checked against the charge). Alternative holds back the server's pongs while you stand and lets one out per
 * boosted player tick, so the server sees the time you spend.
 */
@AutoService(Module.class)
public class Warp extends Module {
    public enum Mode { Plain, Alternative }
    public enum Recharge { Hold, Instant, None }

    public final EnumSetting<Mode> mode = enm("Mode", "Counted charge, or held-back pongs", Mode.Plain);
    public final NumberSetting boost = num("Boost", "Player ticks per game tick while warping", 1, 50, 2, 1);
    public final NumberSetting charge = num("Charge", "Most ticks stored", 1, 100, 20, 1);
    public final NumberSetting chargeSpeed = num("ChargeSpeed", "Ticks stored per tick standing still", () -> mode.get() == Mode.Plain, 1, 4, 1, 1, null, null);
    public final EnumSetting<Recharge> recharge = enm("Recharge", "Hold: the charge waits while off; Instant: full when turned on", () -> mode.get() == Mode.Plain, Recharge.None);
    public final BooleanSetting fakeLag = bool("FakeLag", "Turns FakeLag on while warping", false);
    public final BooleanSetting disableGround = bool("DisableGround", "Only on the ground", false).in(fakeLag);
    public final BooleanSetting autoDisable = bool("AutoDisable", "Turns off when the charge runs out", false);

    private final Deque<ServerboundPongPacket> pongs = new ArrayDeque<>();
    private int stored;
    private boolean setback;
    private boolean resending;
    private boolean ownsFakeLag;
    /** GameTimer is Warp's: only then does Warp put it back to 1. */
    private boolean timerSet;

    public Warp() {
        super("Warp", "Stores ticks standing still, spends them moving", Category.MOVEMENT);
        // The charge builds and drains whether or not Warp is on.
        Events.on(TickEvent.class, e -> charge());
        Events.on(PacketEvent.Send.class, this::spend);
        // Like Mio, Warp decides right before the movement packet: the tick's move is done, the packet not yet sent.
        listen(MotionEvent.class, e -> {
            if (!e.pre()) return;
            if (mode.get() == Mode.Plain) updatePlain();
            else onMotion();
        });
        listen(PacketEvent.Send.class, this::holdPong);
        listen(PacketEvent.Receive.class, e -> {
            if (e.packet() instanceof ClientboundPlayerPositionPacket) MC.execute(() -> setback = true);
        });
    }

    /** Ticks stored now. */
    public int stored() {
        return mode.get() == Mode.Plain ? stored : pongs.size();
    }

    @Override
    public void onEnable() {
        setback = false;
        if (recharge.get() == Recharge.Instant) stored = charge.getInt();
    }

    @Override
    public void onDisable() {
        TickShift.release(this);
        setTimer(1f);
        fakeLag(false);
        resending = true;
        try {
            while (!pongs.isEmpty() && MC.getConnection() != null) MC.getConnection().send(pongs.poll());
        } finally {
            resending = false;
        }
        pongs.clear();
    }

    private void charge() {
        LocalPlayer player = MC.player;
        if (player == null || mode.get() != Mode.Plain || moved(player)) return;
        stored = Math.min(charge.getInt(), stored + chargeSpeed.getInt());
    }

    private void spend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (player == null || !(event.packet() instanceof ServerboundMovePlayerPacket) || !moved(player)) return;
        if (isEnabled() || recharge.get() != Recharge.Hold) stored = Math.max(0, stored - 1);
    }

    /** MotionEvent Pre in Plain: the timer runs at Boost while you move with charge left and no setback came. */
    private void updatePlain() {
        LocalPlayer player = MC.player;
        if (player == null) return;
        TickShift.release(this);
        boolean moved = moved(player);
        if (!moved) setback = false;
        if (plainRate(moved, stored, setback, boost.getInt()) == 1) {
            setTimer(1f);
            fakeLag(false);
            if (moved && autoDisable.get()) disable();
            return;
        }
        if (fakeLag.get()) {
            FakeLag module = Manager.MODULE.get(FakeLag.class);
            boolean wasOn = module != null && module.isEnabled();
            fakeLag(player.onGround() || !disableGround.get());
            // The first tick only starts holding packets; the warp follows once they are held.
            if (!wasOn) return;
        }
        setTimer(boost.getInt());
    }

    /** Plain's game timer: Boost while you moved this tick with charge left and no setback, otherwise 1. */
    static int plainRate(boolean moved, int stored, boolean setback, int boost) {
        return moved && stored > 0 && !setback ? boost : 1;
    }

    private void setTimer(float value) {
        if (value == 1f && !timerSet) return;
        GameTimer.set(value);
        timerSet = value != 1f;
    }

    private void holdPong(PacketEvent.Send event) {
        if (resending || mode.get() != Mode.Alternative || !(event.packet() instanceof ServerboundPongPacket pong)) return;
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (!moving(player) && pongs.size() < charge.getInt()) {
            pongs.add(pong);
            event.setCancelled(true);
        } else if (!pongs.isEmpty()) {
            // Order kept: this pong waits behind the held ones.
            pongs.add(pong);
            event.setCancelled(true);
        }
    }

    private void onMotion() {
        LocalPlayer player = MC.player;
        if (player == null || TickShift.extra()) return;
        setTimer(1f);
        if (!pongs.isEmpty() && moving(player)) {
            TickShift.request(this, boost.getInt());
            resending = true;
            try {
                player.connection.send(pongs.poll());
            } finally {
                resending = false;
            }
        } else {
            TickShift.release(this);
            if (pongs.isEmpty() && autoDisable.get() && moving(player)) disable();
        }
    }

    private void fakeLag(boolean on) {
        FakeLag module = Manager.MODULE.get(FakeLag.class);
        if (module == null) return;
        if (on && !module.isEnabled()) {
            module.enable();
            ownsFakeLag = true;
        } else if (!on && ownsFakeLag) {
            module.disable();
            ownsFakeLag = false;
        }
    }

    /** Mio's Alternative test: a movement key held, or the player moved this tick (sliding counts). */
    private static boolean moving(LocalPlayer player) {
        return MoveUtil.moving(player) || moved(player);
    }

    private static boolean moved(LocalPlayer player) {
        return player.getX() != player.xo || player.getY() != player.yo || player.getZ() != player.zo;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
