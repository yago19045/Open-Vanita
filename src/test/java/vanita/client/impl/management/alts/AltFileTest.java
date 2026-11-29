package vanita.client.impl.management.alts;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AltFileTest {

    @TempDir
    Path dir;

    @Test
    void missingFileGivesAnEmptyList() throws Exception {
        AltFile.Loaded loaded = AltFile.load(dir.resolve("alts.json"));
        assertTrue(loaded.list().all().isEmpty());
        assertFalse(loaded.recovered());
    }

    @Test
    void saveThenLoadRoundTripsAndCreatesTheFolder() throws Exception {
        Path file = dir.resolve("vanita").resolve("alts.json");
        AltList list = new AltList();
        list.add(Alt.offline("Steve"));
        AltFile.save(file, list);
        assertTrue(Files.isRegularFile(file));
        AltFile.Loaded loaded = AltFile.load(file);
        assertEquals("Steve", loaded.list().all().get(0).getName());
        assertFalse(loaded.recovered());
    }

    @Test
    void corruptFileIsMovedAsideWithItsContent() throws Exception {
        Path file = dir.resolve("alts.json");
        Files.writeString(file, "{not json", StandardCharsets.UTF_8);
        AltFile.Loaded loaded = AltFile.load(file);
        assertTrue(loaded.recovered());
        assertTrue(loaded.list().all().isEmpty());
        assertFalse(Files.exists(file));
        assertEquals("{not json", Files.readString(dir.resolve("alts.json.broken"), StandardCharsets.UTF_8));
    }

    @Test
    void undecodableFileIsMovedAsideWithItsBytes() throws Exception {
        Path file = dir.resolve("alts.json");
        byte[] invalidUtf8 = {'{', (byte) 0xC3, (byte) 0x28, (byte) 0xFF, '}'};
        Files.write(file, invalidUtf8);
        AltFile.Loaded loaded = AltFile.load(file);
        assertTrue(loaded.recovered());
        assertTrue(loaded.list().all().isEmpty());
        assertFalse(Files.exists(file));
        assertArrayEquals(invalidUtf8, Files.readAllBytes(dir.resolve("alts.json.broken")));
    }

    @Test
    void nonObjectRootIsAlsoMovedAside() throws Exception {
        Path file = dir.resolve("alts.json");
        Files.writeString(file, "[]", StandardCharsets.UTF_8);
        assertTrue(AltFile.load(file).recovered());
        assertTrue(Files.exists(dir.resolve("alts.json.broken")));
    }
}
