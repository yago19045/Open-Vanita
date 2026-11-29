package vanita.client.impl.theme;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientThemeStoreTest {
    @TempDir Path dir;

    @Test
    void roundTrip() {
        Path file = dir.resolve("vanita/client-theme.json");
        ClientThemeStore.save(file, ClientTheme.LIQUID_GLASS);
        assertEquals(ClientTheme.LIQUID_GLASS, ClientThemeStore.load(file));
    }

    @Test
    void missingFileIsCustom() {
        assertEquals(ClientTheme.CUSTOM, ClientThemeStore.load(dir.resolve("none.json")));
    }

    @Test
    void garbageAndUnknownNamesAreCustom() throws Exception {
        Path file = dir.resolve("client-theme.json");
        Files.writeString(file, "{not json");
        assertEquals(ClientTheme.CUSTOM, ClientThemeStore.load(file));
        Files.writeString(file, "{\"theme\":\"NEON\"}");
        assertEquals(ClientTheme.CUSTOM, ClientThemeStore.load(file));
        Files.writeString(file, "[1,2]");
        assertEquals(ClientTheme.CUSTOM, ClientThemeStore.load(file));
    }

    @Test
    void nameIsCaseInsensitive() throws Exception {
        Path file = dir.resolve("client-theme.json");
        Files.writeString(file, "{\"theme\":\"liquid_glass\"}");
        assertEquals(ClientTheme.LIQUID_GLASS, ClientThemeStore.load(file));
    }

    @Test
    void onlyCustomLeavesColoursAlone() {
        assertFalse(ClientTheme.CUSTOM.locksColours());
        assertTrue(ClientTheme.LIQUID_GLASS.locksColours());
    }

    @Test
    void useSwitchesWithoutSaving() {
        try {
            ClientThemeStore.use(ClientTheme.LIQUID_GLASS);
            assertEquals(ClientTheme.LIQUID_GLASS, ClientThemeStore.active());
        } finally {
            ClientThemeStore.use(ClientTheme.CUSTOM);
        }
    }
}
