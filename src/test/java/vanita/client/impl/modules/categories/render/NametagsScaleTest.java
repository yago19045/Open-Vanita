package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NametagsScaleTest {

    @Test
    void nearTagsKeepTheVanillaSizeAndFarOnesGrowWithTheDistance() {
        assertEquals(1f, Nametags.distanceScale(3, 1.2f, 70), 1e-6);
        assertEquals(0.5f, Nametags.distanceScale(15, 0.5f, 70), 1e-6);
        assertEquals(1.2f * 20 * 0.1f, Nametags.distanceScale(20, 1.2f, 70), 1e-5);
        assertEquals(2 * Nametags.distanceScale(20, 1.2f, 70), Nametags.distanceScale(40, 1.2f, 70), 1e-5);
    }

    @Test
    void aFovOverOneHundredTenMakesItBigger() {
        assertEquals(1f, Nametags.distanceScale(3, 1f, 110), 1e-6);
        assertEquals(1.2f, Nametags.distanceScale(3, 1f, 132), 1e-5);
    }
}
