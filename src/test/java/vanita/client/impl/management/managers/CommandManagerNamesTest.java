package vanita.client.impl.management.managers;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Profile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandManagerNamesTest {

    static final class Named extends Module {
        private final Profile profile;
        Named(String name, Profile profile) {
            super(name, "", Category.COMBAT);
            this.profile = profile;
        }
        @Override public Profile getProfile() { return profile; }
    }

    @Test
    void twinsGetOneCommandAndOnlyOneSetStillGetsOne() {
        List<Module> all = List.of(
                new Named("Surround", Profile.NORMAL),
                new Named("Surround", Profile.GRIMV3),
                new Named("Disabler", Profile.GRIMV3),
                new Named("HoleFill", Profile.BOTH));
        assertEquals(List.of("Surround", "Disabler", "HoleFill"), CommandManager.moduleNames(all));
    }

    @Test
    void namesDifferingOnlyInCaseAreOneCommand() {
        List<Module> all = List.of(new Named("AutoPot", Profile.NORMAL), new Named("autopot", Profile.GRIMV3));
        assertEquals(List.of("AutoPot"), CommandManager.moduleNames(all));
    }
}
