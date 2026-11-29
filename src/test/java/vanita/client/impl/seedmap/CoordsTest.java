package vanita.client.impl.seedmap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CoordsTest {

    @Test
    void readsTwoOrThreeNumbers() {
        assertArrayEquals(new int[]{100, -200}, Coords.parse("100 -200"));
        assertArrayEquals(new int[]{100, -200}, Coords.parse(" 100, 64, -200 "));
        assertArrayEquals(new int[]{-2, 3}, Coords.parse("-1.5 3.9"));
        assertNull(Coords.parse(""));
        assertNull(Coords.parse("12"));
        assertNull(Coords.parse("a b"));
        assertNull(Coords.parse(null));
    }
}
