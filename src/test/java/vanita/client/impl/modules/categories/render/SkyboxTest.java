package vanita.client.impl.modules.categories.render;

import net.minecraft.world.level.dimension.DimensionType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SkyboxTest {

    @Test
    void vanillaKeepsTheOverworldSkyAndFlattensTheOthers() {
        assertNull(Skybox.shape(Skybox.Type.Vanilla, true));
        assertEquals(DimensionType.Skybox.NONE, Skybox.shape(Skybox.Type.Vanilla, false));
    }

    @Test
    void flatAndEndApplyEverywhere() {
        assertEquals(DimensionType.Skybox.NONE, Skybox.shape(Skybox.Type.Flat, true));
        assertEquals(DimensionType.Skybox.END, Skybox.shape(Skybox.Type.End, true));
        assertEquals(DimensionType.Skybox.END, Skybox.shape(Skybox.Type.End, false));
    }

    @Test
    void defaultsMatchMio() {
        Skybox module = new Skybox();
        assertEquals(Skybox.Type.Vanilla, module.type.get());
        assertEquals(192, module.height.getInt());
    }

    @Test
    void denseFogStartsCloseAndCoversHalfTheRenderDistance() {
        float[] fog = Skybox.denseFog(1.0e6f, 1.0e6f, 128f);
        assertEquals(6.4f, fog[0], 1e-4f);
        assertEquals(64f, fog[1], 1e-4f);
    }

    @Test
    void denseFogCapsItsEndAndNeverThinsACloserFog() {
        float[] far = Skybox.denseFog(1.0e6f, 1.0e6f, 512f);
        assertEquals(96f, far[1], 1e-4f);
        float[] water = Skybox.denseFog(-8f, 24f, 512f);
        assertEquals(-8f, water[0], 1e-4f);
        assertEquals(24f, water[1], 1e-4f);
    }
}
