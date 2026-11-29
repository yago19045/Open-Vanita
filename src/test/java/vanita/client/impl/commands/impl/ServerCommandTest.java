package vanita.client.impl.commands.impl;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerCommandTest {

    @Test
    void namespacesLeaveTheServerSoftwareOut() {
        assertEquals(Set.of("essentials", "worldedit"),
                ServerCommand.namespaces(List.of("worldedit:/pos1", "minecraft:tp", "bukkit:version", "essentials:home", "spawn")));
    }

    @Test
    void anticheatsComeFromCommandsNamespacesAndPluginNames() {
        assertEquals(Set.of("Grim", "NoCheatPlus", "Vulcan"),
                ServerCommand.anticheats(List.of("grimac:grim", "ncp", "Vulcan", "home", "worldedit")));
    }

    @Test
    void noAnticheatInPlainCommands() {
        assertEquals(Set.of(), ServerCommand.anticheats(List.of("spawn", "tpa", "essentials:home")));
    }
}
