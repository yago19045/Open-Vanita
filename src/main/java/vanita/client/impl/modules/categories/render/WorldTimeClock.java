package vanita.client.impl.modules.categories.render;

import net.minecraft.client.ClientClockManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;

import java.util.HashMap;
import java.util.Map;

/**
 * Ambience WorldTime's hold on the current dimension's day clock. The server only sends a clock's state at login,
 * at respawn and when the clock changes, so nothing would put the day back after WorldTime: the state from before the
 * hold is kept here, along with any update received during it, and is restored on release, advanced by the time that
 * passed. Other clocks keep following the server.
 */
final class WorldTimeClock {

    /** The connection's clock manager the hold is on; a new connection has a new one and starts over. */
    private ClientClockManager manager;
    /** The held clock, null when nothing is held. */
    private Holder<WorldClock> clock;
    /** The server's latest state for the held clock, as of {@link #serverGameTime}. */
    private ClockNetworkState server;
    private long serverGameTime;

    /** Sets the level's day clock to the given day time, stopped. */
    void hold(ClientLevel level, long dayTime) {
        ClientClockManager clocks = level.clockManager();
        if (clocks != manager) forget();
        Holder<WorldClock> current = level.dimensionType().defaultClock().orElse(null);
        if (current == null ? clock != null : !current.equals(clock)) release(level);
        if (current == null) return;
        long now = level.getGameTime();
        if (clock == null) {
            var instance = clocks.getInstance(current);
            server = new ClockNetworkState(instance.totalTicks(), instance.partialTick(), instance.rate());
            serverGameTime = now;
            manager = clocks;
            clock = current;
        }
        clocks.handleUpdates(now, Map.of(current, new ClockNetworkState(dayTime, 0f, 0f)));
        level.environmentAttributes().invalidateTickCache();
    }

    /** Gives the clock back to the server's time. Does nothing when no clock is held. */
    void release(ClientLevel level) {
        if (clock == null) return;
        if (level != null && level.clockManager() == manager) {
            long now = level.getGameTime();
            manager.handleUpdates(now, Map.of(clock, advanced(server, now - serverGameTime)));
            level.environmentAttributes().invalidateTickCache();
        }
        forget();
    }

    /** The server's updates, without the held clock's, which is kept for {@link #release}. */
    Map<Holder<WorldClock>, ClockNetworkState> filter(ClientClockManager clocks, long gameTime, Map<Holder<WorldClock>, ClockNetworkState> updates) {
        if (clocks != manager || clock == null) return updates;
        ClockNetworkState update = updates.get(clock);
        if (update == null) return updates;
        server = update;
        serverGameTime = gameTime;
        Map<Holder<WorldClock>, ClockNetworkState> rest = new HashMap<>(updates);
        rest.remove(clock);
        return rest;
    }

    private void forget() {
        manager = null;
        clock = null;
        server = null;
    }

    /** The state a running clock reaches after the given game ticks, the way the clock's own tick advances it. */
    static ClockNetworkState advanced(ClockNetworkState state, long elapsed) {
        double partial = state.partialTick() + (double) elapsed * state.rate();
        long full = (long) Math.floor(partial);
        return new ClockNetworkState(state.totalTicks() + full, (float) (partial - full), state.rate());
    }
}
