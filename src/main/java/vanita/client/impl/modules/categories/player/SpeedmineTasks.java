package vanita.client.impl.modules.categories.player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

/**
 * Speedmine's delayed steps (slot restores, restarts), run once per tick after its mining step. A task runs on the pass
 * where its count, decremented each pass, was already below zero: delay 1 queued during a tick runs two ticks later.
 * Tasks queued while the queue runs wait for the next pass. Client thread only.
 */
final class SpeedmineTasks {
    private final List<Task> active = new ArrayList<>();
    private final Queue<Task> pending = new ArrayDeque<>();

    void schedule(Runnable task, int delay) {
        pending.add(new Task(task, delay));
    }

    void run() {
        while (!pending.isEmpty()) active.add(pending.poll());
        active.removeIf(Task::runIfReady);
    }

    /** Runs every queued task now (the module turns off; a slot restore must not be lost). */
    void drain() {
        while (!pending.isEmpty() || !active.isEmpty()) {
            while (!pending.isEmpty()) active.add(pending.poll());
            List<Task> now = new ArrayList<>(active);
            active.clear();
            for (Task task : now) task.task.run();
        }
    }

    void clear() {
        pending.clear();
        active.clear();
    }

    private static final class Task {
        private final Runnable task;
        private int remaining;

        private Task(Runnable task, int remaining) {
            this.task = task;
            this.remaining = remaining;
        }

        private boolean runIfReady() {
            if (remaining-- < 0) {
                task.run();
                return true;
            }
            return false;
        }
    }
}
