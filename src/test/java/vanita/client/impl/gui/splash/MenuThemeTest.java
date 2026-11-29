package vanita.client.impl.gui.splash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MenuThemeTest {
    @Test
    void missingFileIsForest(@TempDir Path dir) {
        assertEquals(MenuTheme.FOREST, MenuThemeStore.load(dir.resolve("x.json")));
    }

    @Test
    void roundTrip(@TempDir Path dir) {
        Path file = dir.resolve("vanita/menu-theme.json");
        MenuThemeStore.save(file, MenuTheme.ARCANE);
        assertEquals(MenuTheme.ARCANE, MenuThemeStore.load(file));
        MenuThemeStore.save(file, MenuTheme.GLASS);
        assertEquals(MenuTheme.GLASS, MenuThemeStore.load(file));
    }

    @Test
    void garbageIsForest(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("t.json");
        Files.writeString(file, "{nope");
        assertEquals(MenuTheme.FOREST, MenuThemeStore.load(file));
        Files.writeString(file, "[1,2]");
        assertEquals(MenuTheme.FOREST, MenuThemeStore.load(file));
    }

    @Test
    void unknownNameIsForest(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("t.json");
        Files.writeString(file, "{\"theme\":\"PINK\"}");
        assertEquals(MenuTheme.FOREST, MenuThemeStore.load(file));
    }

    @Test
    void nameIgnoresCase(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("t.json");
        Files.writeString(file, "{\"theme\":\"horizon\"}");
        assertEquals(MenuTheme.HORIZON, MenuThemeStore.load(file));
    }

    @Test
    void wrapAround() {
        assertEquals(MenuTheme.FOREST, MenuTheme.GLASS.next());
        assertEquals(MenuTheme.GLASS, MenuTheme.FOREST.previous());
        assertEquals(MenuTheme.HORIZON, MenuTheme.FOREST.next());
    }

    @Test
    void everyPaletteOpaqueWhereNeeded() {
        for (MenuTheme theme : MenuTheme.values()) {
            MenuPalette p = theme.palette();
            assertEquals(0xFF, p.text() >>> 24, theme.name());
            assertEquals(0xFF, p.accent() >>> 24, theme.name());
            assertEquals(0xFF, p.skyTop() >>> 24, theme.name());
            assertEquals(0xFF, p.skyBottom() >>> 24, theme.name());
        }
    }
}
