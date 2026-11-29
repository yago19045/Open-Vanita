package vanita.client.impl.modules.categories.render;

import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.*;

class NewChunksTest {

    @Test
    void testNewChunksProperties() {
        NewChunks module = new NewChunks();
        assertEquals("NewChunks", module.getName());
        assertEquals(Module.Category.RENDER, module.getCategory());
        assertNotNull(module.liquids);
        assertNotNull(module.box);
        assertNotNull(module.lineWidth);
        assertNotNull(module.color);
        assertTrue(module.liquids.get());
        assertFalse(module.box.get());
    }

    @Test
    void testMarkAndClear() {
        NewChunks module = new NewChunks();
        ChunkPos pos = new ChunkPos(10, 20);
        module.markChunk(pos);
        assertTrue(module.getDetectedChunks().contains(pos));
        module.clear();
        assertFalse(module.getDetectedChunks().contains(pos));
    }
}
