package vanita.client.impl.modules.categories.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.ModuleManager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Profile;
import vanita.client.impl.util.world.StrictFaces;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AntiCheatTest {

    private static JsonObject config(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    /** Each test builds its own AntiCheat: none leaves its mode behind for the next test or class. */
    @AfterEach
    void forgetTheInstance() {
        AntiCheat.INSTANCE = null;
    }

    @Test
    void startsOnWithMiosDefaultsAndCannotBeTurnedOff() {
        AntiCheat module = new AntiCheat();
        assertSame(module, AntiCheat.INSTANCE);
        assertEquals(Module.Category.CLIENT, module.getCategory());
        assertTrue(module.isEnabled());
        module.disable();
        module.toggle();
        assertTrue(module.isEnabled());

        assertEquals(StrictFaces.Mode.Off, AntiCheat.strict());
        assertTrue(module.noServerSlot.get());
        assertFalse(module.twoBTwoT.get());
        assertFalse(module.limiter.isVisible());
        assertFalse(AntiCheat.movementSync());
        assertFalse(AntiCheat.grimInventory());
    }

    @Test
    void anOldConfigsGrimTogglesMoveHere() {
        AntiCheat module = new AntiCheat();
        module.migrate(config("""
                {"AutoCrystal": {"settings": {"Grim": true}},
                 "AutoTotem": {"settings": {"Grim": false}},
                 "Replenish": {"settings": {"Grim": true}}}"""));
        assertTrue(module.movementSync.get());
        assertEquals(AntiCheat.Inventory.Grim, module.inventory.get());
    }

    @Test
    void speedminesOwnGrimToggleStaysInSpeedmine() {
        AntiCheat module = new AntiCheat();
        module.migrate(config("{\"Speedmine\": {\"settings\": {\"Grim\": true}}, \"AutoExp\": {}}"));
        assertFalse(module.movementSync.get());
        assertEquals(AntiCheat.Inventory.Vanilla, module.inventory.get());
    }

    @Test
    void aConfigWithAntiCheatKeepsItsOwnSettings() {
        AntiCheat module = new AntiCheat();
        module.migrate(config("{\"AntiCheat\": {\"settings\": {}}, \"AutoCrystal\": {\"settings\": {\"Grim\": true}}}"));
        assertFalse(module.movementSync.get());
    }

    static final class NormalOnly extends Module {
        NormalOnly() { super("Surround", "", Category.COMBAT); }
        @Override public Profile getProfile() { return Profile.NORMAL; }
    }

    @Test
    void grimV3UsesHachimisValuesAndHidesTheOptionsItSets() {
        AntiCheat module = new AntiCheat();
        assertEquals(AntiCheat.Mode.NCP, module.mode.get());
        assertFalse(AntiCheat.grimV3());
        module.sensFix.set(true);
        module.snapBack.set(true);
        module.grimAirPlace.set(true);

        module.mode.set(AntiCheat.Mode.GrimV3);
        assertTrue(AntiCheat.grimV3());
        assertEquals(StrictFaces.Mode.Grim, AntiCheat.strict());
        assertTrue(AntiCheat.movementSync());
        assertTrue(AntiCheat.grimInventory());
        assertTrue(AntiCheat.fullRotation());
        assertFalse(AntiCheat.sensFix());
        assertFalse(AntiCheat.snapBack());
        assertFalse(AntiCheat.grimAirPlace());

        assertFalse(module.strictDirection.isVisible());
        assertFalse(module.inventory.isVisible());
        assertFalse(module.movementSync.isVisible());
        assertFalse(module.fullRotation.isVisible());
        assertFalse(module.sensFix.isVisible());
        assertFalse(module.snapBack.isVisible());
        assertFalse(module.grimAirPlace.isVisible());
        assertTrue(module.noServerSlot.isVisible());
        assertTrue(module.twoBTwoT.isVisible());

        module.mode.set(AntiCheat.Mode.Vanilla);
        assertFalse(AntiCheat.grimV3());
        assertTrue(AntiCheat.sensFix());
        assertTrue(module.strictDirection.isVisible());
    }

    @Test
    void switchingTheModeSwitchesTheShownSet() {
        ModuleManager previous = Manager.MODULE;
        try {
            ModuleManager manager = new ModuleManager();
            Manager.MODULE = manager;
            AntiCheat module = new AntiCheat();
            NormalOnly normal = new NormalOnly();
            manager.register(module);
            manager.register(normal);
            normal.enable();
            assertTrue(normal.isEnabled());

            module.mode.set(AntiCheat.Mode.GrimV3);
            assertTrue(manager.isGrim());
            assertFalse(normal.isEnabled());
            assertTrue(module.isEnabled());

            module.mode.set(AntiCheat.Mode.NCP);
            assertFalse(manager.isGrim());

            // Vanilla and NCP show the same set: switching between them turns nothing off.
            normal.enable();
            module.mode.set(AntiCheat.Mode.Vanilla);
            assertFalse(manager.isGrim());
            assertTrue(normal.isEnabled());
            module.mode.set(AntiCheat.Mode.NCP);
            assertTrue(normal.isEnabled());
        } finally {
            Manager.MODULE = previous;
        }
    }
}
