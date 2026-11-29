package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PopFadeTest {

    @Test
    void linearFadesWithTheProgress() {
        assertEquals(1f, PopFade.opacity(0f, false), 1e-6f);
        assertEquals(0.75f, PopFade.opacity(0.25f, false), 1e-6f);
        assertEquals(0f, PopFade.opacity(2f, false), 1e-6f);
    }

    @Test
    void easeStaysOpaqueLonger() {
        // 1 - 0.5^3
        assertEquals(0.875f, PopFade.opacity(0.5f, true), 1e-6f);
        assertTrue(PopFade.opacity(0.3f, true) > PopFade.opacity(0.3f, false));
        assertEquals(0f, PopFade.opacity(1f, true), 1e-6f);
    }

    @Test
    void motionMovesAsItFades() {
        assertEquals(64.0, PopFade.y(64.0, 1f, 4.0), 1e-9);
        assertEquals(66.0, PopFade.y(64.0, 0.5f, 4.0), 1e-9);
        assertEquals(60.0, PopFade.y(64.0, 0f, -4.0), 1e-9);
    }
}
