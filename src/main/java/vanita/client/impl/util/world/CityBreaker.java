package vanita.client.impl.util.world;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import vanita.client.impl.util.world.CityBreakPlan.Mode;

import java.util.List;
import java.util.UUID;

/**
 * Plays an enemy mining your surround on the integrated server (.citybreak). The stages and the break come from an id
 * that is not yours, so Blocker and Surround see what they would see from another player. Server thread.
 */
public final class CityBreaker {

    /** The breaker's id in the break stages: no entity has it, and Blocker ignores only your own. */
    private static final int BREAKER_ID = -1337;
    /** What a surround is made of; anything softer (a wall of dirt you walk past) is left alone. */
    private static final float MIN_RESISTANCE = 600f;
    private static final int CLEAR_STAGE = -1;

    private static volatile Session session;
    private static boolean listening;

    private CityBreaker() {}

    public static boolean running() {
        return session != null;
    }

    /** Client thread: starts mining around {@code player}, taking over from a run already going. */
    public static void start(MinecraftServer server, UUID player, Mode mode) {
        if (!listening) {
            listening = true;
            ServerTickEvents.END_SERVER_TICK.register(CityBreaker::tick);
        }
        server.execute(() -> {
            Session old = session;
            if (old != null) old.clear();
            session = new Session(server, player, mode);
        });
    }

    /** Client thread: stops, taking the shown stage away. */
    public static void stop(MinecraftServer server) {
        server.execute(() -> {
            Session old = session;
            if (old != null) old.clear();
            session = null;
        });
    }

    private static void tick(MinecraftServer server) {
        Session current = session;
        if (current == null) return;
        if (current.server != server) {
            // The world closed with a run going: this is another one.
            session = null;
            return;
        }
        if (!current.tick()) session = null;
    }

    private static boolean breakable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.canBeReplaced() && state.getDestroySpeed(level, pos) >= 0f
                && state.getBlock().getExplosionResistance() >= MIN_RESISTANCE;
    }

    private static final class Session {
        final MinecraftServer server;
        final UUID player;
        final Mode mode;
        ServerLevel level;
        BlockPos target;
        BlockPos last;
        int elapsed;
        int total;
        int shown;

        Session(MinecraftServer server, UUID player, Mode mode) {
            this.server = server;
            this.player = player;
            this.mode = mode;
        }

        /** @return false when the player left. */
        boolean tick() {
            ServerPlayer entity = server.getPlayerList().getPlayer(player);
            if (entity == null) {
                clear();
                return false;
            }
            ServerLevel now = (ServerLevel) entity.level();
            List<BlockPos> ring = SurroundMath.ring(SurroundMath.feet(entity.getBoundingBox()), false);
            if (target != null && (now != level || !ring.contains(target) || !breakable(level, target))) clear();
            if (target == null) {
                level = now;
                target = CityBreakPlan.next(ring, pos -> breakable(level, pos), last);
                if (target == null) return true;
                elapsed = 0;
                shown = CLEAR_STAGE;
                total = CityBreakPlan.ticks(mode, level.getBlockState(target).getDestroySpeed(level, target));
            }
            if (elapsed >= total) {
                level.destroyBlockProgress(BREAKER_ID, target, CLEAR_STAGE);
                level.destroyBlock(target, false);
                last = target;
                target = null;
                return true;
            }
            int stage = CityBreakPlan.stage(elapsed, total);
            if (stage != shown) {
                level.destroyBlockProgress(BREAKER_ID, target, stage);
                shown = stage;
            }
            elapsed++;
            return true;
        }

        /** Takes the shown stage off the block being mined and lets it go. */
        void clear() {
            if (target != null) level.destroyBlockProgress(BREAKER_ID, target, CLEAR_STAGE);
            target = null;
        }
    }
}
