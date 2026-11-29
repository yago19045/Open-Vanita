package vanita.client.impl.management.friends;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FriendFileTest {

    @TempDir
    Path dir;

    @Test
    void missingFileGivesAnEmptyList() throws Exception {
        FriendFile.Loaded loaded = FriendFile.load(dir.resolve("friends.json"));
        assertTrue(loaded.list().names().isEmpty());
        assertFalse(loaded.recovered());
    }

    @Test
    void saveThenLoadRoundTripsAndCreatesTheFolder() throws Exception {
        Path file = dir.resolve("vanita").resolve("friends.json");
        FriendList list = new FriendList();
        list.add("Steve");
        list.add("Alex");
        FriendFile.save(file, list);
        assertTrue(Files.isRegularFile(file));
        FriendFile.Loaded loaded = FriendFile.load(file);
        assertEquals(List.of("Steve", "Alex"), loaded.list().names());
        assertFalse(loaded.recovered());
    }

    @Test
    void corruptFileIsMovedAsideWithItsContent() throws Exception {
        Path file = dir.resolve("friends.json");
        Files.writeString(file, "{\"friends\": [\"Steve\"", StandardCharsets.UTF_8);
        FriendFile.Loaded loaded = FriendFile.load(file);
        assertTrue(loaded.recovered());
        assertTrue(loaded.list().names().isEmpty());
        assertFalse(Files.exists(file));
        assertEquals("{\"friends\": [\"Steve\"",
                Files.readString(dir.resolve("friends.json.broken"), StandardCharsets.UTF_8));
    }

    @Test
    void nonObjectRootIsMovedAside() throws Exception {
        Path file = dir.resolve("friends.json");
        Files.writeString(file, "[\"Steve\"]", StandardCharsets.UTF_8);
        FriendFile.Loaded loaded = FriendFile.load(file);
        assertTrue(loaded.recovered());
        assertTrue(loaded.list().names().isEmpty());
        assertTrue(Files.exists(dir.resolve("friends.json.broken")));
    }

    @Test
    void olderBrokenFileIsReplaced() throws Exception {
        Path file = dir.resolve("friends.json");
        Files.writeString(dir.resolve("friends.json.broken"), "old", StandardCharsets.UTF_8);
        Files.writeString(file, "not json {", StandardCharsets.UTF_8);
        assertTrue(FriendFile.load(file).recovered());
        assertEquals("not json {", Files.readString(dir.resolve("friends.json.broken"), StandardCharsets.UTF_8));
    }
}
