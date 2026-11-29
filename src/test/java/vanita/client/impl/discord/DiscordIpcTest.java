package vanita.client.impl.discord;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DiscordIpcTest {

    @Test
    void aFrameIsALittleEndianHeaderThenItsJson() {
        JsonObject body = new JsonObject();
        body.addProperty("v", 1);
        byte[] bytes = DiscordIpc.encode(DiscordIpc.OP_FRAME, body);
        assertEquals(8 + "{\"v\":1}".length(), bytes.length);
        assertEquals(1, bytes[0]);
        assertEquals(0, bytes[1]);
        assertEquals(7, bytes[4]);
    }

    @Test
    void anEncodedFrameDecodesBack() throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("cmd", "SET_ACTIVITY");
        body.addProperty("nonce", "ãé");
        byte[] bytes = DiscordIpc.encode(DiscordIpc.OP_HANDSHAKE, body);
        DiscordIpc.Frame frame = DiscordIpc.decode(Arrays.copyOf(bytes, 8),
                new ByteArrayInputStream(Arrays.copyOfRange(bytes, 8, bytes.length)));
        assertEquals(DiscordIpc.OP_HANDSHAKE, frame.op());
        assertEquals(body, frame.body());
    }
}
