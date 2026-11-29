package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedmineTest {

    @Test
    void exposesMetadataAndTheSpecDefaults() {
        Speedmine module = new Speedmine();

        assertEquals("Speedmine", module.getName());
        assertEquals(Module.Category.PLAYER, module.getCategory());
        assertSame(module, Speedmine.INSTANCE);

        assertEquals(Speedmine.BlockFilter.Any, module.mode.get());
        assertEquals(1.0, module.damage.getDouble(), 1e-9);
        assertEquals(5.2, module.range.getDouble(), 1e-9);
        assertFalse(module.grim.get());
        assertTrue(module.tpsSync.get());
        assertTrue(module.noBreakDelay.get());
        assertFalse(module.extraBreak.get());
        assertFalse(module.sneakExtend.get());
        assertEquals(Speedmine.RebreakChoice.None, module.rebreak.get());
        assertEquals(0.0, module.instantDelay.getDouble(), 1e-9);
        assertEquals(Speedmine.AutoSwapChoice.None, module.autoSwap.get());
        assertEquals(Speedmine.Value121Choice.Off, module.value121.get());
        assertFalse(module.alternative.get());
        assertTrue(module.swapReset.get());
        assertFalse(module.rotate.get());
        assertEquals(0.9, module.limit.getDouble(), 1e-9);
        assertTrue(module.render.get());
        assertEquals(1.0, module.lineWidth.getDouble(), 1e-9);
        assertEquals(Speedmine.RenderMode.Out, module.renderMode.get());
        assertEquals(Speedmine.ColorMode.Progress, module.colorMode.get());
        assertFalse(module.abort.isVisible());
    }

    @Test
    void brokenTellsWhetherTheServerFinishesTheBlockItself() {
        BlockPos pos = new BlockPos(1, 2, 3);
        MineEvent.Broken primary = new MineEvent.Broken(pos, false);
        MineEvent.Broken secondary = new MineEvent.Broken(pos, true);
        assertEquals(pos, primary.pos());
        assertFalse(primary.delayed());
        assertTrue(secondary.delayed());
    }

    @Test
    void viewsAreEmptyWhileSpeedmineIsOff() {
        new Speedmine();
        assertNull(Speedmine.primary());
        assertNull(Speedmine.secondary());
        assertFalse(Speedmine.secondaryDueSoon());
    }

    @Test
    void renderModesGrowTheBoxWithTheProgress() {
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(0, 0, 0, 1, 1, 1);
        assertSame(box, Speedmine.RenderMode.Plain.bounds(box, 0.3f));
        assertEquals(0.5, Speedmine.RenderMode.Out.bounds(box, 0.5f).getXsize(), 1e-6);
        assertEquals(0.25, Speedmine.RenderMode.In.bounds(box, 0.75f).getXsize(), 1e-6);
        assertEquals(0.0, Speedmine.RenderMode.InOut.bounds(box, 0.5f).getXsize(), 1e-6);
        assertEquals(1.0, Speedmine.RenderMode.InOut.bounds(box, 1f).getXsize(), 1e-6);
        assertEquals(0.5, Speedmine.RenderMode.Out.bounds(box, 0.5f).getCenter().x, 1e-6);
    }

    @Test
    void aRestartOfTheSameBlockKeepsWhoStartedIt() {
        BlockPos pos = new BlockPos(1, 2, 3);
        assertFalse(Speedmine.restartedManual(false, pos, pos, true));
        assertTrue(Speedmine.restartedManual(true, pos, pos, false));
        // The start did not take the block (or took another): what the start set stays.
        assertTrue(Speedmine.restartedManual(false, pos, null, true));
        assertFalse(Speedmine.restartedManual(true, pos, pos.above(), false));
    }
}
