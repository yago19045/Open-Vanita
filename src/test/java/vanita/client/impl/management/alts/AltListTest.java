package vanita.client.impl.management.alts;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AltListTest {

    private static Alt microsoft(String name, UUID uuid, String refresh) {
        Alt alt = new Alt(Alt.Type.MICROSOFT, name, uuid);
        alt.setRefreshToken(refresh);
        return alt;
    }

    @Test
    void duplicateOfflineNameIsRefusedIgnoringCase() {
        AltList list = new AltList();
        assertTrue(list.add(Alt.offline("Steve")));
        assertFalse(list.add(Alt.offline("steve")));
        assertEquals(1, list.all().size());
    }

    @Test
    void upsertReplacesTheMicrosoftAltWithTheSameUuidInPlace() {
        UUID id = UUID.randomUUID();
        AltList list = new AltList();
        list.add(Alt.offline("First"));
        list.upsert(microsoft("Old", id, "r1"));
        list.add(Alt.offline("Last"));
        list.upsert(microsoft("New", id, "r2"));
        assertEquals(3, list.all().size());
        assertEquals("New", list.all().get(1).getName());
        assertEquals("r2", list.all().get(1).getRefreshToken());
    }

    @Test
    void upsertAppendsAnUnknownUuid() {
        AltList list = new AltList();
        list.upsert(microsoft("A", UUID.randomUUID(), "r"));
        list.upsert(microsoft("B", UUID.randomUUID(), "r"));
        assertEquals(2, list.all().size());
    }

    @Test
    void removeDropsTheEntry() {
        AltList list = new AltList();
        Alt steve = Alt.offline("Steve");
        list.add(steve);
        assertTrue(list.remove(steve));
        assertTrue(list.all().isEmpty());
    }

    @Test
    void jsonRoundTripKeepsTypeNameUuidAndRefreshTokenOnly() {
        UUID id = UUID.randomUUID();
        AltList list = new AltList();
        list.add(Alt.offline("Steve"));
        Alt ms = microsoft("Alex", id, "refresh");
        ms.setAccessToken("access-secret");
        ms.setXuid("123");
        list.upsert(ms);

        JsonObject json = list.toJson();
        assertFalse(json.toString().contains("access-secret"));
        assertFalse(json.toString().contains("\"123\""));

        AltList back = AltList.fromJson(JsonParser.parseString(json.toString()).getAsJsonObject());
        assertEquals(2, back.all().size());
        assertEquals(Alt.Type.OFFLINE, back.all().get(0).getType());
        assertEquals(Alt.offline("Steve").getUuid(), back.all().get(0).getUuid());
        Alt loaded = back.all().get(1);
        assertEquals(Alt.Type.MICROSOFT, loaded.getType());
        assertEquals("Alex", loaded.getName());
        assertEquals(id, loaded.getUuid());
        assertEquals("refresh", loaded.getRefreshToken());
        assertNull(loaded.getAccessToken());
        assertTrue(loaded.needsRefresh());
    }

    @Test
    void invalidEntriesAreSkippedAndTheRestLoad() {
        JsonArray array = new JsonArray();
        array.add("not an object");
        JsonObject noName = new JsonObject();
        noName.addProperty("Type", "OFFLINE");
        array.add(noName);
        JsonObject badType = new JsonObject();
        badType.addProperty("Type", "MOJANG");
        badType.addProperty("Name", "Old");
        array.add(badType);
        JsonObject good = new JsonObject();
        good.addProperty("Type", "OFFLINE");
        good.addProperty("Name", "Steve");
        array.add(good);
        JsonObject root = new JsonObject();
        root.add("Alts", array);

        AltList list = AltList.fromJson(root);
        assertEquals(1, list.all().size());
        assertEquals("Steve", list.all().get(0).getName());
    }

    @Test
    void malformedUuidIsRecomputedForOfflineAndNulledForMicrosoft() {
        JsonArray array = new JsonArray();
        JsonObject off = new JsonObject();
        off.addProperty("Type", "OFFLINE");
        off.addProperty("Name", "Steve");
        off.addProperty("UUID", "garbage");
        array.add(off);
        JsonObject ms = new JsonObject();
        ms.addProperty("Type", "MICROSOFT");
        ms.addProperty("Name", "Alex");
        ms.addProperty("UUID", "garbage");
        ms.addProperty("RefreshToken", "r");
        array.add(ms);
        JsonObject root = new JsonObject();
        root.add("Alts", array);

        AltList list = AltList.fromJson(root);
        assertEquals(Alt.offline("Steve").getUuid(), list.all().get(0).getUuid());
        assertNull(list.all().get(1).getUuid());
        assertEquals("r", list.all().get(1).getRefreshToken());
    }

    @Test
    void nullOrWrongShapedFieldsSkipOnlyTheirEntry() {
        JsonArray array = new JsonArray();
        array.add(new JsonArray());
        JsonObject nullName = new JsonObject();
        nullName.addProperty("Type", "OFFLINE");
        nullName.add("Name", JsonNull.INSTANCE);
        array.add(nullName);
        JsonObject objectType = new JsonObject();
        objectType.add("Type", new JsonObject());
        objectType.addProperty("Name", "Old");
        array.add(objectType);
        JsonObject nullUuidOffline = new JsonObject();
        nullUuidOffline.addProperty("Type", "OFFLINE");
        nullUuidOffline.addProperty("Name", "Steve");
        nullUuidOffline.add("UUID", JsonNull.INSTANCE);
        array.add(nullUuidOffline);
        JsonObject badMicrosoft = new JsonObject();
        badMicrosoft.addProperty("Type", "MICROSOFT");
        badMicrosoft.addProperty("Name", "Alex");
        badMicrosoft.add("UUID", JsonNull.INSTANCE);
        badMicrosoft.add("RefreshToken", new JsonArray());
        array.add(badMicrosoft);
        JsonObject root = new JsonObject();
        root.add("Alts", array);

        AltList list = AltList.fromJson(root);
        assertEquals(2, list.all().size());
        assertEquals("Steve", list.all().get(0).getName());
        assertEquals(Alt.offline("Steve").getUuid(), list.all().get(0).getUuid());
        Alt alex = list.all().get(1);
        assertEquals(Alt.Type.MICROSOFT, alex.getType());
        assertEquals("Alex", alex.getName());
        assertNull(alex.getUuid());
        assertNull(alex.getRefreshToken());
    }

    @Test
    void missingAltsArrayGivesAnEmptyList() {
        assertTrue(AltList.fromJson(new JsonObject()).all().isEmpty());
    }
}
