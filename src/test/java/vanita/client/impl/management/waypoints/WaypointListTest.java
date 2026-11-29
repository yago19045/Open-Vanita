package vanita.client.impl.management.waypoints;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class WaypointListTest {

    private static Waypoint at(String name, String server) {
        return new Waypoint(name, 10, 64, -20, "overworld", server);
    }

    @Test
    void namesAreUniquePerServerWithoutCase() {
        WaypointList list = new WaypointList();
        assertTrue(list.add(at("Base", "2b2t.org")));
        assertFalse(list.add(at("base", "2B2T.org")));
        assertTrue(list.add(at("Base", "singleplayer")));
        assertFalse(list.add(at(" ", "2b2t.org")));
        assertEquals(2, list.all().size());
    }

    @Test
    void removeRenameAndToggleFindByNameAndServer() {
        WaypointList list = new WaypointList();
        list.add(at("Base", "a"));
        list.add(at("Farm", "a"));
        assertFalse(list.rename("Base", "a", "farm"));
        assertTrue(list.rename("Base", "a", "Home"));
        assertTrue(list.find("home", "a").isPresent());
        assertEquals(Optional.of(false), list.toggle("Home", "a"));
        assertFalse(list.find("Home", "a").orElseThrow().visible());
        assertEquals(Optional.empty(), list.toggle("Nope", "a"));
        assertTrue(list.remove("FARM", "A"));
        assertFalse(list.remove("Farm", "a"));
        assertEquals(List.of("Home"), list.all().stream().map(Waypoint::name).toList());
    }

    @Test
    void nextNameTakesTheLowestFreeNumberOnThatServer() {
        WaypointList list = new WaypointList();
        assertEquals("Village 1", list.nextName("Village", "a"));
        list.add(at("Village 1", "a"));
        list.add(at("Village 3", "a"));
        list.add(at("Village 2", "b"));
        assertEquals("Village 2", list.nextName("Village", "a"));
    }

    @Test
    void ofKeepsOnlyThatServer() {
        WaypointList list = new WaypointList();
        list.add(at("A", "x"));
        list.add(at("B", "y"));
        assertEquals(List.of("A"), list.of("X").stream().map(Waypoint::name).toList());
    }

    @Test
    void jsonRoundTripsAndSkipsBadEntries() {
        WaypointList list = new WaypointList();
        list.add(new Waypoint("Base", 1.25, 70, -3.99, "nether", "2b2t.org", false));
        WaypointList back = WaypointList.fromJson(list.toJson());
        assertEquals(list.all(), back.all());

        WaypointList messy = WaypointList.fromJson(JsonParser.parseString(
                "{\"waypoints\": [1, {\"name\": \"NoCoords\", \"dimension\": \"end\", \"server\": \"s\"},"
                        + " {\"name\": \"Ok\", \"x\": 1, \"y\": 2, \"z\": 3, \"dimension\": \"end\", \"server\": \"s\"}]}")
                .getAsJsonObject());
        assertEquals(List.of("Ok"), messy.all().stream().map(Waypoint::name).toList());
        assertTrue(messy.all().get(0).visible());
        assertTrue(WaypointList.fromJson(null).all().isEmpty());
    }

    @Test
    void coordinatesKeepOneDecimal() {
        Waypoint w = new Waypoint("A", 1.29, -0.01, 5, "overworld", "s");
        assertEquals(1.2, w.x(), 1e-9);
        assertEquals(-0.1, w.y(), 1e-9);
    }

    @Test
    void netherAndOverworldConvertTheEndDoesNot() {
        Waypoint over = new Waypoint("A", 800, 70, -160, "overworld", "s");
        assertArrayEquals(new double[]{100, 70, -20}, over.at("nether"), 1e-9);
        assertArrayEquals(new double[]{800, 70, -160}, over.at("overworld"), 1e-9);
        assertNull(over.at("end"));
        Waypoint nether = new Waypoint("B", 10, 40, -5, "nether", "s");
        assertArrayEquals(new double[]{80, 40, -40}, nether.at("overworld"), 1e-9);
        assertNull(new Waypoint("C", 0, 0, 0, "end", "s").at("nether"));
    }

    @Test
    void serverKeyDropsTheDefaultPort() {
        assertEquals("2b2t.org", Waypoint.serverKey("2B2T.org:25565"));
        assertEquals("play.x.net:25566", Waypoint.serverKey("play.x.net:25566"));
        assertEquals(Waypoint.SINGLEPLAYER, Waypoint.serverKey(null));
        assertEquals(Waypoint.SINGLEPLAYER, Waypoint.serverKey(" "));
    }
}
