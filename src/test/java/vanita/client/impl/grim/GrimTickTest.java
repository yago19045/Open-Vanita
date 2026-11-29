package vanita.client.impl.grim;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrimTickTest {

    @AfterEach
    void tearDown() {
        GrimTick.clear();
    }

    @Test
    void listenersRunHighestPriorityFirstAndTiesInRegistrationOrder() {
        List<String> ran = new ArrayList<>();
        GrimTick.register(GrimRotation.DEFAULT, () -> ran.add("default"));
        GrimTick.register(GrimRotation.SURROUND, () -> ran.add("surround"));
        GrimTick.register(GrimRotation.AUTO_TRAP, () -> ran.add("autotrap"));
        GrimTick.register(GrimRotation.SELF_TRAP, () -> ran.add("selftrap"));
        GrimTick.run();
        assertEquals(List.of("surround", "selftrap", "autotrap", "default"), ran);
    }

    @Test
    void aFailingListenerDoesNotStopTheOthers() {
        List<String> ran = new ArrayList<>();
        GrimTick.register(GrimRotation.SURROUND, () -> { throw new IllegalStateException("boom"); });
        GrimTick.register(GrimRotation.DEFAULT, () -> ran.add("default"));
        GrimTick.run();
        assertEquals(List.of("default"), ran);
    }

    @Test
    void anUnregisteredListenerNoLongerRuns() {
        List<String> ran = new ArrayList<>();
        Runnable surround = () -> ran.add("surround");
        GrimTick.register(GrimRotation.SURROUND, surround);
        GrimTick.register(GrimRotation.DEFAULT, () -> ran.add("default"));
        GrimTick.unregister(surround);
        GrimTick.run();
        assertEquals(List.of("default"), ran);
    }
}
