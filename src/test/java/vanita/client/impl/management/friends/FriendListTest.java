package vanita.client.impl.management.friends;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FriendListTest {

    @Test
    void containsIgnoresCase() {
        FriendList list = new FriendList();
        assertTrue(list.add("Steve"));
        assertTrue(list.contains("steve"));
        assertTrue(list.contains("STEVE"));
        assertFalse(list.contains("Alex"));
        assertFalse(list.contains(null));
    }

    @Test
    void duplicateAddKeepsTheFirstSpelling() {
        FriendList list = new FriendList();
        assertTrue(list.add("Steve"));
        assertFalse(list.add("STEVE"));
        assertEquals(List.of("Steve"), list.names());
    }

    @Test
    void removeIgnoresCase() {
        FriendList list = new FriendList();
        list.add("Steve");
        assertTrue(list.remove("sTeVe"));
        assertFalse(list.contains("Steve"));
        assertFalse(list.remove("Steve"));
        assertFalse(list.remove(null));
    }

    @Test
    void invalidNamesAreRejected() {
        assertTrue(FriendList.isValidName("Steve_12"));
        assertTrue(FriendList.isValidName("a"));
        assertTrue(FriendList.isValidName("abcdefghijklmnop"));    // 16
        assertFalse(FriendList.isValidName(""));
        assertFalse(FriendList.isValidName("abcdefghijklmnopq"));  // 17
        assertFalse(FriendList.isValidName("Steve 12"));
        assertFalse(FriendList.isValidName("Steve-12"));
        assertFalse(FriendList.isValidName(null));

        FriendList list = new FriendList();
        assertFalse(list.add("Steve 12"));
        assertFalse(list.add(null));
        assertTrue(list.names().isEmpty());
    }

    @Test
    void jsonRoundTripKeepsSpellingAndOrder() {
        FriendList list = new FriendList();
        list.add("Steve");
        list.add("xX_Alex_Xx");
        JsonObject json = list.toJson();
        assertEquals("{\"friends\":[\"Steve\",\"xX_Alex_Xx\"]}", json.toString());
        assertEquals(List.of("Steve", "xX_Alex_Xx"), FriendList.fromJson(json).names());
    }

    @Test
    void fromJsonSkipsInvalidEntries() {
        JsonObject json = JsonParser.parseString(
                "{\"friends\":[\"Steve\", 12, null, \"bad name\", {\"a\":1}, \"steve\", \"Alex\"]}").getAsJsonObject();
        assertEquals(List.of("Steve", "Alex"), FriendList.fromJson(json).names());
        assertTrue(FriendList.fromJson(null).names().isEmpty());
        assertTrue(FriendList.fromJson(new JsonObject()).names().isEmpty());
        assertTrue(FriendList.fromJson(JsonParser.parseString("{\"friends\":\"Steve\"}").getAsJsonObject()).names().isEmpty());
    }

    @Test
    void namesIsACopy() {
        FriendList list = new FriendList();
        list.add("Steve");
        List<String> names = list.names();
        list.add("Alex");
        assertEquals(List.of("Steve"), names);
        assertThrows(UnsupportedOperationException.class, () -> names.add("Bob"));
    }
}
