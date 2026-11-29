package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static vanita.client.impl.util.render.chams.ChamsStyle.*;

class ChamsStyleTest {

    @Test
    void fadeAlphaScalesOnlyTheAlpha() {
        assertEquals(0x00FF8040, fadeAlpha(0xC8FF8040, 0f));
        assertEquals(0x64FF8040, fadeAlpha(0xC8FF8040, 0.5f));
        assertEquals(0xC8FF8040, fadeAlpha(0xC8FF8040, 1f));
        assertEquals(0xC8FF8040, fadeAlpha(0xC8FF8040, 3f));
        assertEquals(0x00FF8040, fadeAlpha(0xC8FF8040, -1f));
    }

    @Test
    void recolorKeepsTheAlphaAndTakesTheRgb() {
        assertEquals(0x3C55FFFF, recolor(0x3CFFFFFF, 0xFF55FFFF));
    }

    @Test
    void shineTakesTheRgbAndPutsTheStrengthInTheAlpha() {
        assertEquals(0xFF123456, shine(0x00123456, 1f));
        assertEquals(0x80FFFFFF, shine(0x96FFFFFF, 0.5f));
        assertEquals(0x00FFFFFF, shine(0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, shine(0xFFFFFFFF, 5f));
    }

    @Test
    void xqzColorIsWhiteAtTheOpacity() {
        assertEquals(0xFFFFFFFF, new ChamsStyle(0, 0, 0, 1f, 1f, XQZ).xqzColor());
        assertEquals(0x80FFFFFF, new ChamsStyle(0, 0, 0, 1f, 0.5f, XQZ).xqzColor());
        assertEquals(0x00FFFFFF, new ChamsStyle(0, 0, 0, 1f, -1f, XQZ).xqzColor());
    }

    @Test
    void flagsAreDistinctSingleBits() {
        int[] flags = {MODEL, XQZ, BLEND, SHINE, BLOOM, EXTRA};
        int all = 0;
        for (int flag : flags) {
            assertEquals(1, Integer.bitCount(flag));
            all |= flag;
        }
        assertEquals(flags.length, Integer.bitCount(all));

        ChamsStyle style = new ChamsStyle(0, 0, 0, 1f, 1f, MODEL | XQZ);
        assertTrue(style.has(MODEL));
        assertTrue(style.has(XQZ));
        assertFalse(style.has(BLEND));
    }

    @Test
    void pipelineIndexAlwaysIgnoresDepthAndOnlyBlendChangesIt() {
        assertEquals(2, pipelineIndex(0));
        assertEquals(2, pipelineIndex(MODEL | XQZ | SHINE | BLOOM | EXTRA));
        assertEquals(6, pipelineIndex(BLEND));
    }
}
