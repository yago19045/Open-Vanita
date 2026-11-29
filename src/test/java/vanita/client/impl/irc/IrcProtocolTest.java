package vanita.client.impl.irc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IrcProtocolTest {
    private static final UUID ID = UUID.fromString("0f0e0d0c-0b0a-0908-0706-050403020100");

    @Test
    void writesHelloWithAndWithoutUuid() {
        assertEquals("{\"t\":\"hello\",\"uuid\":\"0f0e0d0c-0b0a-0908-0706-050403020100\",\"nick\":\"Steve\"}", IrcProtocol.hello(ID, "Steve"));
        assertEquals("{\"t\":\"hello\",\"nick\":\"Steve\"}", IrcProtocol.hello(null, "Steve"));
    }

    @Test
    void writesChatEscaped() {
        assertEquals("{\"t\":\"chat\",\"text\":\"say \\\"hi\\\"\"}", IrcProtocol.chat("say \"hi\""));
    }

    @Test
    void readsOnlineAndChat() {
        var online = (IrcProtocol.Online) IrcProtocol.read("{\"t\":\"online\",\"users\":[{\"conta\":\"ana\",\"uuid\":\"0f0e0d0c-0b0a-0908-0706-050403020100\",\"nick\":\"Ana\"},{\"conta\":\"bo\",\"uuid\":null,\"nick\":\"Bo\"}]}");
        assertEquals(2, online.users().size());
        assertEquals(ID, online.users().get(0).uuid());
        assertNull(online.users().get(1).uuid());
        var chat = (IrcProtocol.Chat) IrcProtocol.read("{\"t\":\"chat\",\"conta\":\"ana\",\"nick\":\"Ana\",\"text\":\"oi\",\"time\":5}");
        assertEquals(new IrcProtocol.ChatLine("ana", "Ana", "oi", 5), chat.line());
    }

    @Test
    void readsHistoryJoinPartError() {
        var history = (IrcProtocol.History) IrcProtocol.read("{\"t\":\"history\",\"messages\":[{\"conta\":\"a\",\"nick\":\"A\",\"text\":\"x\",\"time\":1}]}");
        assertEquals(1, history.messages().size());
        assertInstanceOf(IrcProtocol.Join.class, IrcProtocol.read("{\"t\":\"join\",\"user\":{\"conta\":\"a\",\"uuid\":null,\"nick\":\"A\"}}"));
        assertInstanceOf(IrcProtocol.Part.class, IrcProtocol.read("{\"t\":\"part\",\"user\":{\"conta\":\"a\",\"uuid\":null,\"nick\":\"A\"}}"));
        assertEquals("muted", ((IrcProtocol.Error) IrcProtocol.read("{\"t\":\"error\",\"code\":\"muted\"}")).code());
    }

    @Test
    void ignoresJunk() {
        assertNull(IrcProtocol.read("nope"));
        assertNull(IrcProtocol.read("{\"t\":\"invite\"}"));
        assertNull(IrcProtocol.read("{\"t\":\"join\",\"user\":{\"conta\":\"a\",\"uuid\":\"bad\",\"nick\":\"A\"}}"));
    }

    @Test
    void writesTheGameMessages() {
        assertEquals("{\"t\":\"invite\",\"to\":\"bob\",\"game\":\"chess\",\"clock\":5}", IrcProtocol.invite("bob", "chess", 5));
        assertEquals("{\"t\":\"invite\",\"to\":\"bob\",\"game\":\"chess\"}", IrcProtocol.invite("bob", "chess", 0));
        assertEquals("{\"t\":\"answer\",\"id\":\"m1\",\"accept\":true}", IrcProtocol.answer("m1", true));
        assertEquals("{\"t\":\"leave\",\"id\":\"m1\"}", IrcProtocol.leave("m1"));
        JsonObject data = new JsonObject();
        data.addProperty("n", 0);
        assertEquals("{\"t\":\"game\",\"id\":\"m1\",\"data\":{\"n\":0}}", IrcProtocol.game("m1", data));
    }

    @Test
    void readsTheGameMessages() {
        assertEquals(new IrcProtocol.Invite("m1", "alice", "chess", 5),
                IrcProtocol.read("{\"t\":\"invite\",\"id\":\"m1\",\"from\":\"alice\",\"game\":\"chess\",\"clock\":5}"));
        assertEquals(new IrcProtocol.Invite("m1", "alice", "pong", 0),
                IrcProtocol.read("{\"t\":\"invite\",\"id\":\"m1\",\"from\":\"alice\",\"game\":\"pong\"}"));
        assertEquals(new IrcProtocol.Start("m1", "chess", "bob", true, 10, false),
                IrcProtocol.read("{\"t\":\"start\",\"id\":\"m1\",\"game\":\"chess\",\"opponent\":\"bob\",\"host\":true,\"clock\":10,\"resume\":false}"));
        assertEquals(new IrcProtocol.Start("m1", "chess", "bob", false, 0, true),
                IrcProtocol.read("{\"t\":\"start\",\"id\":\"m1\",\"game\":\"chess\",\"opponent\":\"bob\",\"host\":false,\"resume\":true}"));
        IrcProtocol.GameData game = (IrcProtocol.GameData) IrcProtocol.read("{\"t\":\"game\",\"id\":\"m1\",\"data\":{\"n\":3}}");
        assertEquals("m1", game.id());
        assertEquals(JsonParser.parseString("{\"n\":3}"), game.data());
        assertEquals(new IrcProtocol.End("m1", "left"), IrcProtocol.read("{\"t\":\"end\",\"id\":\"m1\",\"reason\":\"left\"}"));
        assertEquals(new IrcProtocol.Wait("m1", true), IrcProtocol.read("{\"t\":\"wait\",\"id\":\"m1\",\"away\":true}"));
        assertNull(IrcProtocol.read("{\"t\":\"game\",\"id\":\"m1\",\"data\":[1]}"));
    }
}
