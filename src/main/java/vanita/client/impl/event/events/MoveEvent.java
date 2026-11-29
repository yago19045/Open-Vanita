package vanita.client.impl.event.events;

import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.Event;

/** The local player's own move this tick (MoverType.SELF), before it happens; listeners may rewrite it. */
public final class MoveEvent implements Event {
    private Vec3 movement;

    public MoveEvent(Vec3 movement) {
        this.movement = movement;
    }

    public Vec3 movement() {
        return movement;
    }

    public void setMovement(Vec3 movement) {
        this.movement = movement;
    }

    public void set(double x, double y, double z) {
        movement = new Vec3(x, y, z);
    }

    public void setY(double y) {
        movement = new Vec3(movement.x, y, movement.z);
    }

    public void setHorizontal(double x, double z) {
        movement = new Vec3(x, movement.y, z);
    }
}
