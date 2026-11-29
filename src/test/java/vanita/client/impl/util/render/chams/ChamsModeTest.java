package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChamsModeTest {
    private static final int C = 0x80112233;

    @Test
    void eachModeKeepsOnlyItsParts() {
        assertEquals(C, ChamsMode.Both.fill(C));
        assertEquals(C, ChamsMode.Both.line(C));
        assertEquals(C, ChamsMode.Fill.fill(C));
        assertEquals(0x00112233, ChamsMode.Fill.line(C));
        assertEquals(0x00112233, ChamsMode.Line.fill(C));
        assertEquals(C, ChamsMode.Line.line(C));
        assertEquals(0x00112233, ChamsMode.Plain.fill(C));
        assertEquals(0x00112233, ChamsMode.Plain.line(C));
    }

    @Test
    void onlyOffIsOff() {
        assertTrue(ChamsMode.Plain.on());
        assertFalse(ChamsMode.Off.on());
    }
}
