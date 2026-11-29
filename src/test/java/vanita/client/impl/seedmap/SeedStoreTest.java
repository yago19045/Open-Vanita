package vanita.client.impl.seedmap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedStoreTest {

    @TempDir
    Path dir;

    @Test
    void seedsAndFiltersSurviveARestart() {
        Path file = dir.resolve("vanita").resolve("seedmap.json");
        SeedStore store = new SeedStore(file);
        store.seed("Play.Example.net", -4172144997902289642L);
        store.shown(StructureType.MINESHAFT, false);
        SeedStore again = new SeedStore(file);
        assertEquals(-4172144997902289642L, again.seed("play.example.net"));
        assertFalse(again.shown(StructureType.MINESHAFT));
        assertTrue(again.shown(StructureType.VILLAGE));
    }

    @Test
    void forgettingASeed() {
        Path file = dir.resolve("seedmap.json");
        SeedStore store = new SeedStore(file);
        store.seed("a", 1L);
        store.seed("a", null);
        assertNull(new SeedStore(file).seed("a"));
    }

    @Test
    void showAllAndNone() {
        SeedStore store = new SeedStore(dir.resolve("seedmap.json"));
        store.showAll(false);
        for (StructureType type : StructureType.values()) assertFalse(store.shown(type));
        store.showAll(true);
        for (StructureType type : StructureType.values()) assertTrue(store.shown(type));
    }

    @Test
    void aBrokenFileIsIgnored() throws Exception {
        Path file = dir.resolve("seedmap.json");
        Files.writeString(file, "{ not json");
        SeedStore store = new SeedStore(file);
        assertNull(store.seed("a"));
        assertTrue(store.shown(StructureType.VILLAGE));
    }
}
