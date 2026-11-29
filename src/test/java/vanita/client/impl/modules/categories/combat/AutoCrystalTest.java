package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.combat.CrystalSpots;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.world.BlockPlacer;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoCrystalTest {

    @Test
    void occupiedMineSpaceCannotBeUsedForCrystalUntilBreakIsSent() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        assertFalse(AutoCrystal.crystalRoomOpen(Blocks.OBSIDIAN.defaultBlockState(), false));
        assertTrue(AutoCrystal.crystalRoomOpen(Blocks.OBSIDIAN.defaultBlockState(), true));
        assertTrue(AutoCrystal.crystalRoomOpen(Blocks.AIR.defaultBlockState(), false));
        assertTrue(AutoCrystal.crystalRoomOpen(Blocks.FIRE.defaultBlockState(), false));
    }

    @Test
    void basePlaceAimUsesObsidianHitWithoutCrystalPlacement() {
        Vec3 eye = new Vec3(0.5, 1.5, 0.5);
        BlockPlacer.Placement basePlan = new BlockPlacer.Placement(
                new BlockPos(0, 1, 2), new BlockPos(0, 1, 1), Direction.SOUTH, new Vec3(0.5, 1.5, 2.5));

        assertArrayEquals(new float[]{0f, 0f}, AutoCrystal.placeAim(eye, null, basePlan), 0.0001f);
        assertArrayEquals(new float[]{42f, 13f}, AutoCrystal.placeAim(eye,
                new CrystalSpots.Placement(null, new float[]{42f, 13f}), null), 0.0001f);
    }

    @Test
    void exposesMetadataAndTheSpecDefaults() {
        AutoCrystal module = new AutoCrystal();

        assertEquals("AutoCrystal", module.getName());
        assertEquals(Module.Category.COMBAT, module.getCategory());
        assertSame(module, AutoCrystal.INSTANCE);

        assertEquals(AutoCrystal.Rotate.Normal, module.rotate.get());
        assertEquals(HotbarSwap.SwapMode.Silent, module.swap.get());
        assertEquals(10.0, module.enemyRange.getDouble(), 1e-9);
        assertTrue(module.whileEating.get());

        assertTrue(module.place.get());
        assertEquals(4.5, module.placeRange.getDouble(), 1e-9);
        assertEquals(3.0, module.placeWallRange.getDouble(), 1e-9);
        assertEquals(0.0, module.placeDelay.getDouble(), 1e-9);
        assertFalse(module.steady.get());

        assertTrue(module.breakCrystals.get());
        assertEquals(4.5, module.breakRange.getDouble(), 1e-9);
        assertEquals(3.0, module.breakWallRange.getDouble(), 1e-9);
        assertEquals(0.0, module.breakDelay.getDouble(), 1e-9);
        assertEquals(0, module.ticksExisted.getInt());
        assertTrue(module.instant.get());
        assertTrue(module.inhibit.get());
        assertEquals(HotbarSwap.SwapMode.Silent, module.antiWeakness.get());

        assertEquals(6.0, module.minDamage.getDouble(), 1e-9);
        assertEquals(8.0, module.maxSelf.getDouble(), 1e-9);
        assertTrue(module.antiSuicide.get());
        assertEquals(1.0, module.lethal.getDouble(), 1e-9);
        assertTrue(module.terrain.get());
        assertEquals(1.1, module.damageRatio.getDouble(), 1e-9);
        assertEquals(5.0, module.minBreak.getDouble(), 1e-9);
        assertEquals(20.0, module.maxSelfBreak.getDouble(), 1e-9);
        assertEquals(12.0, module.crystalRange.getDouble(), 1e-9);
        assertEquals(2, module.extrapolation.getInt());

        assertFalse(module.facePlace.get());
        assertEquals(4.0, module.faceHealth.getDouble(), 1e-9);
        assertEquals(10.0, module.armorThreshold.getDouble(), 1e-9);
        assertFalse(module.shieldBreaker.get());
        assertFalse(module.damageSync.get());

        assertFalse(module.predict.get());
        assertEquals(1, module.predictions.getInt());
        assertTrue(module.antiKick.get());

        assertTrue(module.mineIgnore.get());
        assertTrue(module.minePlace.get());

        assertEquals(AutoCrystal.RenderMode.Both, module.renderMode.get());
        assertEquals(new Color(167, 123, 234, 60), module.fill.getRaw());
        assertEquals(new Color(167, 123, 234, 255), module.outline.getRaw());
        assertEquals(1.5, module.lineWidth.getDouble(), 1e-9);
        assertEquals(300, module.fade.getInt());
        assertTrue(module.slide.get());
        assertTrue(module.showDamage.get());
    }

    @Test
    void movementSyncHidesRotate() {
        AntiCheat antiCheat = new AntiCheat();
        AutoCrystal module = new AutoCrystal();
        assertTrue(module.rotate.isVisible());
        antiCheat.movementSync.set(true);
        assertFalse(module.rotate.isVisible());
        antiCheat.movementSync.set(false);
    }
}
