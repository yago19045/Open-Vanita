package vanita.client.impl.event.events;

import net.minecraft.world.InteractionHand;
import vanita.client.impl.event.CancellableEvent;

/** MultiPlayerGameMode.useItem by the local player, before it happens; cancelled, nothing is used. */
public final class UseItemEvent extends CancellableEvent {
    private final InteractionHand hand;

    public UseItemEvent(InteractionHand hand) {
        this.hand = hand;
    }

    public InteractionHand hand() {
        return hand;
    }
}
