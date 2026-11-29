package vanita.client.impl.modules.categories.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The AutoCrystal's Deflector, without the world: where an arrow flies (vanilla's AbstractArrow in air: it moves,
 * then its motion keeps 0.99 and loses 0.05 of height), and how a crystal's blast pushes it (ServerExplosion: away from
 * the centre, by 1 minus the distance over twice the power of 6, with a clear line).
 */
final class ArrowDeflect {
    static final double GRAVITY = 0.05;
    static final double DRAG = 0.99;
    /** Twice a crystal's power: nothing further is pushed. */
    static final double BLAST_REACH = 12.0;
    /** Half an arrow's width: it hits a box this much bigger at its centre. */
    static final double ARROW_HALF = 0.25;
    /** How long a flight is followed. */
    static final int MAX_TICKS = 200;

    private ArrowDeflect() {}

    /** One arrow, now: where it is and its motion. */
    record Flight(Vec3 pos, Vec3 motion) {
        Flight next() {
            Vec3 moved = pos.add(motion);
            return new Flight(moved, motion.scale(DRAG).subtract(0.0, GRAVITY, 0.0));
        }

        Flight after(int ticks) {
            Flight flight = this;
            for (int i = 0; i < ticks; i++) flight = flight.next();
            return flight;
        }
    }

    /**
     * The ticks until the arrow enters {@code box}, or -1 when it falls past it first (or flies on beyond
     * {@link #MAX_TICKS}). An arrow that starts inside, as one just shot by the box's owner, hits only once it has left
     * (vanilla's leftOwner).
     */
    static int ticksToHit(Flight flight, AABB box) {
        AABB hitBox = box.inflate(ARROW_HALF);
        Flight now = flight;
        boolean left = !hitBox.contains(now.pos());
        for (int tick = 0; tick < MAX_TICKS; tick++) {
            Flight next = now.next();
            if (left && (hitBox.contains(next.pos()) || hitBox.clip(now.pos(), next.pos()).isPresent())) return tick + 1;
            if (!hitBox.contains(next.pos())) left = true;
            if (next.pos().y < box.minY - 1.0 && next.motion().y < 0.0) return -1;
            now = next;
        }
        return -1;
    }

    /** The motion a blast at {@code center} adds to an arrow at {@code arrow}; zero when it is out of reach. */
    static Vec3 push(Vec3 center, Vec3 arrow) {
        Vec3 away = arrow.subtract(center);
        double distance = away.length();
        if (distance >= BLAST_REACH || distance < 1.0e-6) return Vec3.ZERO;
        return away.scale((1.0 - distance / BLAST_REACH) / distance);
    }

    /**
     * Whether a blast at {@code center} in {@code delay} ticks makes the arrow miss {@code box}: it must still be flying
     * at it then, and miss once pushed.
     */
    static boolean deflects(Flight flight, AABB box, Vec3 center, int delay) {
        int hit = ticksToHit(flight, box);
        if (hit < delay) return false;
        Flight then = flight.after(delay);
        Vec3 push = push(center, then.pos());
        if (push.lengthSqr() < 1.0e-6) return false;
        return ticksToHit(new Flight(then.pos(), then.motion().add(push)), box) < 0;
    }
}
