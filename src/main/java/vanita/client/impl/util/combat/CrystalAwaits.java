package vanita.client.impl.util.combat;

import net.minecraft.core.BlockPos;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The bases AutoCrystal clicked. A click is awaited until its crystal shows or the ping plus a margin passes; while
 * awaited, it and the bases next to it are taken, as the crystal on its way fills that room. A click whose crystal never
 * showed was refused by the server, and a base refused stays refused for {@link #REFUSED_MS} after its click: in the
 * fight logs nearly every click on it in that time failed again (59 of 61 for Vanita, 90 of 93 for Mio), mostly an
 * enemy pressed against the room a hair inside it on the server.
 * <p>
 * The game thread clicks and expires; the network thread reports spawns.
 */
public final class CrystalAwaits {
    public static final long REFUSED_MS = 500L;

    private record Click(long clickedMs, long untilMs, boolean refusable) {}

    private final Map<BlockPos, Click> awaited = new ConcurrentHashMap<>();
    private final Map<BlockPos, Long> refused = new ConcurrentHashMap<>();

    public void clicked(BlockPos base, long now, long untilMs) {
        clicked(base, now, untilMs, true);
    }

    /**
     * {@code refusable} false for a click sent right after a hit: in the fight logs 45 of 46 of those got no crystal
     * wherever they went, so a miss says nothing about the base, and marking it refused only pushed the pick onto
     * another base each time.
     */
    public void clicked(BlockPos base, long now, long untilMs, boolean refusable) {
        BlockPos key = base.immutable();
        awaited.put(key, new Click(now, untilMs, refusable));
        refused.remove(key);
    }

    /** Its crystal showed: no longer awaited, and not refused. */
    public void spawned(BlockPos base) {
        awaited.remove(base);
        refused.remove(base);
    }

    /** Drops the clicks past their wait, each marked refused until {@link #REFUSED_MS} after it, and the old refusals. */
    public void expire(long now) {
        for (Iterator<Map.Entry<BlockPos, Click>> it = awaited.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Click> entry = it.next();
            if (now <= entry.getValue().untilMs()) continue;
            it.remove();
            if (!entry.getValue().refusable()) continue;
            long until = entry.getValue().clickedMs() + REFUSED_MS;
            if (until > now) refused.put(entry.getKey(), until);
        }
        refused.values().removeIf(until -> now >= until);
    }

    /** Whether a click still awaited takes the room {@code base} needs. */
    public boolean roomTaken(BlockPos base) {
        for (BlockPos pending : awaited.keySet()) {
            if (CrystalRules.roomTaken(base.getX() - pending.getX(), base.getY() - pending.getY(), base.getZ() - pending.getZ())) return true;
        }
        return false;
    }

    public boolean refused(BlockPos base, long now) {
        Long until = refused.get(base);
        return until != null && now < until;
    }

    public void clear() {
        awaited.clear();
        refused.clear();
    }
}
