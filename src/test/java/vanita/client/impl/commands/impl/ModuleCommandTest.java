package vanita.client.impl.commands.impl;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.ModuleManager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ModuleCommandTest {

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

    private ModuleManager previous;
    private ModuleManager manager;
    private SurroundNormal normal;
    private SurroundGrim grim;
    private Disabler disabler;

    @BeforeEach
    void setUp() {
        previous = Manager.MODULE;
        manager = new ModuleManager();
        Manager.MODULE = manager;
        normal = new SurroundNormal();
        grim = new SurroundGrim();
        disabler = new Disabler();
        manager.register(normal);
        manager.register(grim);
        manager.register(disabler);
    }

    @AfterEach
    void tearDown() {
        Manager.MODULE = previous;
    }

    @Test
    void theCommandFollowsTheShownSet() {
        ModuleCommand command = new ModuleCommand("Surround");
        assertEquals("Surround", command.getName());
        assertSame(normal, command.module());
        manager.setGrim(true);
        assertSame(grim, command.module());
        manager.setGrim(false);
        assertSame(normal, command.module());
    }

    @Test
    void aNameTheShownSetLacksFindsNothing() {
        ModuleCommand command = new ModuleCommand("Disabler");
        assertNull(command.module());
        manager.setGrim(true);
        assertSame(disabler, command.module());
    }
}
