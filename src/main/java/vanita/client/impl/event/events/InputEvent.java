package vanita.client.impl.event.events;

import net.minecraft.world.entity.player.Input;
import vanita.client.impl.event.Event;

/** The keys the player moves with this tick, read from the keyboard; listeners may change them. */
public final class InputEvent implements Event {
    private Input input;

    public InputEvent(Input input) {
        this.input = input;
    }

    public Input input() {
        return input;
    }

    public void set(Input input) {
        this.input = input;
    }

    public void forward(boolean down) {
        input = new Input(down, input.backward(), input.left(), input.right(), input.jump(), input.shift(), input.sprint());
    }

    public void jump(boolean down) {
        input = new Input(input.forward(), input.backward(), input.left(), input.right(), down, input.shift(), input.sprint());
    }

    public void shift(boolean down) {
        input = new Input(input.forward(), input.backward(), input.left(), input.right(), input.jump(), down, input.sprint());
    }
}
