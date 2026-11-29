package vanita.client.impl.management.waypoints;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class WaypointFileTest {

    @TempDir
    Path dir;

    @Test
    void missingFileGivesAnEmptyList() throws Exception {
        WaypointFile.Loaded loaded = WaypointFile.load(dir.resolve("waypoints.json"));
        assertTrue(loaded.list().all().isEmpty());
        assertFalse(loaded.recovered());
    }

    @Test
    void saveThenLoadRoundTripsAndCreatesTheFolder() throws Exception {
        Path file = dir.resolve("vanita").resolve("waypoints.json");
        WaypointList list = new WaypointList();
        list.add(new Waypoint("Base", 100, 64, -200, "overworld", "2b2t.org"));
        WaypointFile.save(file, list);
        WaypointFile.Loaded loaded = WaypointFile.load(file);
        assertEquals(list.all(), loaded.list().all());
        assertFalse(loaded.recovered());
    }

    @Test
    void corruptFileIsMovedAside() throws Exception {
        Path file = dir.resolve("waypoints.json");
        Files.writeString(file, "{\"waypoints\": [", StandardCharsets.UTF_8);
        WaypointFile.Loaded loaded = WaypointFile.load(file);
        assertTrue(loaded.recovered());
        assertTrue(loaded.list().all().isEmpty());
        assertFalse(Files.exists(file));
        assertEquals("{\"waypoints\": [", Files.readString(dir.resolve("waypoints.json.broken"), StandardCharsets.UTF_8));
    }
}
