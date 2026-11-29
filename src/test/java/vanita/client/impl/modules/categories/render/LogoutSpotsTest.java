package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogoutSpotsTest {
    @Test
    void defaultsMatchTheSettings() {
        LogoutSpots module = new LogoutSpots();
        assertEquals("LogoutSpots", module.getName());
        assertFalse(module.getDrawn());
        assertEquals(LogoutSpots.Model.None, module.model.get());
        assertEquals(128, module.distance.getDouble(), 1e-9);
        assertTrue(module.nameTag.get());
        assertTrue(module.health.get());
        assertFalse(module.totems.get());
        assertEquals(LogoutSpots.Position.None, module.position.get());
    }

    @Test
    void noSpotsWithoutAWorld() {
        new LogoutSpots();
        assertTrue(LogoutSpots.spotBoxes().isEmpty());
        assertFalse(LogoutSpots.modelsShown());
    }
}
