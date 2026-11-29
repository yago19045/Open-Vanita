package vanita.client.impl.management.managers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Profile;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.util.keyboard.BindMode;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleManagerProfileTest {

    static final class SurroundNormal extends Module {
        SurroundNormal() { super("Surround", "", Category.COMBAT); }
        @Override public Profile getProfile() { return Profile.NORMAL; }
    }

    static final class SurroundGrim extends Module {
        SurroundGrim() { super("Surround", "", Category.COMBAT); }
        @Override public Profile getProfile() { return Profile.GRIMV3; }
    }

    static final class Disabler extends Module {
        Disabler() { super("Disabler", "", Category.MISC); }
        @Override public Profile getProfile() { return Profile.GRIMV3; }
    }

    static final class HoleFill extends Module {
        HoleFill() { super("HoleFill", "", Category.COMBAT); }
    }

    private ModuleManager previous;
    private ModuleManager manager;
    private SurroundNormal normal;
    private SurroundGrim grim;
    private Disabler disabler;
    private HoleFill holeFill;

    @BeforeEach
    void setUp() {
        previous = Manager.MODULE;
        manager = new ModuleManager();
        Manager.MODULE = manager;
        normal = new SurroundNormal();
        grim = new SurroundGrim();
        disabler = new Disabler();
        holeFill = new HoleFill();
        manager.register(normal);
        manager.register(grim);
        manager.register(disabler);
        manager.register(holeFill);
    }

    @AfterEach
    void tearDown() {
        Manager.MODULE = previous;
    }

    @Test
    void ncpShowsTheNormalSetAndTheShared() {
        assertFalse(manager.isGrim());
        assertEquals(List.of(normal, holeFill), manager.getModules());
        assertEquals(List.of(normal, holeFill), manager.stream().toList());
        assertEquals(List.of(normal, holeFill), manager.getModulesByCategory(Module.Category.COMBAT));
        assertSame(normal, manager.getModuleByName("surround"));
        assertNull(manager.getModuleByName("Disabler"));
        assertEquals(4, manager.all().size());
    }

    @Test
    void grimV3ShowsTheGrimSetUnderTheSameNames() {
        manager.setGrim(true);
        assertTrue(manager.isGrim());
        assertEquals(List.of(grim, disabler, holeFill), manager.getModules());
        assertSame(grim, manager.getModuleByName("Surround"));
        assertSame(disabler, manager.getModuleByName("disabler"));
        assertEquals("Surround", grim.getName());
        assertSame(grim, manager.get(SurroundGrim.class));
        assertSame(normal, manager.get(SurroundNormal.class));
    }

    @Test
    void switchingTurnsOffBothSetsButNotTheShared() {
        normal.enable();
        holeFill.enable();
        manager.setGrim(true);
        assertFalse(normal.isEnabled());
        assertTrue(holeFill.isEnabled());

        grim.enable();
        manager.setGrim(false);
        assertFalse(grim.isEnabled());
        assertTrue(holeFill.isEnabled());
    }

    @Test
    void aModuleOutsideTheActiveSetCannotTurnOn() {
        grim.enable();
        assertFalse(grim.isEnabled());
        manager.setGrim(true);
        normal.enable();
        assertFalse(normal.isEnabled());
        grim.enable();
        assertTrue(grim.isEnabled());
    }

    @Test
    void bothVersionsShareOneBind() {
        assertSame(normal, grim.getBindOwner());
        assertNull(normal.getBindOwner());
        assertNull(disabler.getBindOwner());

        normal.setBind(71);
        assertEquals(71, grim.bind.getKey());
        grim.bindMode.set(BindMode.Hold);
        assertEquals(BindMode.Hold, normal.bindMode.get());

        assertTrue(grim.getSettings().contains(normal.bind));
        assertTrue(grim.getSettings().contains(normal.bindMode));
        assertEquals(1, grim.getSettings().stream().filter(s -> s instanceof BindSetting).count());
    }

    @Test
    void theBindIsSharedWhicheverVersionRegistersFirst() {
        ModuleManager other = new ModuleManager();
        SurroundGrim g = new SurroundGrim();
        SurroundNormal n = new SurroundNormal();
        other.register(g);
        other.register(n);
        assertSame(n, g.getBindOwner());
        assertSame(n.bind, g.bind);
    }

    @Test
    void grimModulesSaveUnderTheirOwnKey() {
        assertEquals("Surround", normal.getConfigKey());
        assertEquals("GrimV3/Surround", grim.getConfigKey());
        assertEquals("GrimV3/Disabler", disabler.getConfigKey());
        assertEquals("HoleFill", holeFill.getConfigKey());
    }

    @Test
    void listenersHearEachRealChangeOnce() {
        int[] calls = {0};
        manager.onProfileChange(() -> calls[0]++);
        manager.setGrim(true);
        manager.setGrim(true);
        manager.setGrim(false);
        assertEquals(2, calls[0]);
    }

    @Test
    void unregisterRemovesFromEveryView() {
        manager.unregister(normal);
        assertNull(manager.getModuleByName("Surround"));
        assertEquals(List.of(holeFill), manager.getModules());
        manager.setGrim(true);
        assertSame(grim, manager.getModuleByName("Surround"));
    }

    static final class Broken extends Module {
        Broken() { super("Broken", "", Category.COMBAT); }
        @Override public Profile getProfile() { return Profile.NORMAL; }
        @Override public void onDisable() { throw new IllegalStateException("boom"); }
    }

    @Test
    void aModuleThatThrowsOnDisableDoesNotStopTheSwitch() {
        ModuleManager other = new ModuleManager();
        Manager.MODULE = other;
        Broken broken = new Broken();
        SurroundNormal n = new SurroundNormal();
        other.register(broken);
        other.register(n);
        int[] calls = {0};
        other.onProfileChange(() -> calls[0]++);
        broken.enable();
        n.enable();

        other.setGrim(true);

        assertTrue(other.isGrim());
        assertFalse(broken.isEnabled());
        assertFalse(n.isEnabled());
        assertEquals(1, calls[0]);
    }

    @Test
    void aListenerThatThrowsDoesNotStopTheOthers() {
        int[] calls = {0};
        manager.onProfileChange(() -> { throw new IllegalStateException("boom"); });
        manager.onProfileChange(() -> calls[0]++);
        manager.setGrim(true);
        assertTrue(manager.isGrim());
        assertEquals(1, calls[0]);
    }

    @Test
    void theNewSetsReverseModulesTurnOn() {
        // The twins share bindMode: Reverse means on unless the bind is held, in either mode.
        normal.bindMode.set(BindMode.Reverse);
        normal.enable();
        manager.setGrim(true);
        assertFalse(normal.isEnabled());
        assertTrue(grim.isEnabled());
        manager.setGrim(false);
        assertFalse(grim.isEnabled());
        assertTrue(normal.isEnabled());
    }

    @Test
    void twinsSortNormalFirst() {
        List<Module> sorted = new java.util.ArrayList<>(List.of(grim, holeFill, normal, disabler));
        sorted.sort(ModuleManager.ORDER);
        // Category first (COMBAT before MISC), then the name ("HoleFill" before "Surround"), then NORMAL before GRIMV3.
        assertEquals(List.of(holeFill, normal, grim, disabler), sorted);
    }
}
