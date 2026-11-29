package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HelloRepairTest {
    @Test
    void badMessageAfterAChatAsksForHelloOnce() {
        HelloRepair repair = new HelloRepair();
        repair.opened();
        repair.sentHello();
        repair.sentChat();
        assertTrue(repair.badMessage());
        repair.sentHello();
        repair.sentChat();
        assertFalse(repair.badMessage()); // once per connection
    }

    @Test
    void badMessageAfterAHelloIsNotAboutTheHello() {
        HelloRepair repair = new HelloRepair();
        repair.opened();
        repair.sentHello();
        assertFalse(repair.badMessage());
    }

    @Test
    void aNewConnectionMayRepairAgain() {
        HelloRepair repair = new HelloRepair();
        repair.opened();
        repair.sentChat();
        assertTrue(repair.badMessage());
        repair.opened();
        repair.sentHello();
        repair.sentChat();
        assertTrue(repair.badMessage());
    }
}
