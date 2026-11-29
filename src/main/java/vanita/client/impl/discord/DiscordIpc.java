package vanita.client.impl.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * The Discord desktop app's local RPC, as much as a Rich Presence needs: a handshake and SET_ACTIVITY. Discord listens on
 * the pipe {@code discord-ipc-0..9} (a named pipe on Windows, a Unix socket elsewhere); each frame is a little-endian
 * opcode and length, then that many bytes of JSON. Every call blocks; keep it off the game thread.
 */
public final class DiscordIpc implements Closeable {
    static final int OP_HANDSHAKE = 0;
    static final int OP_FRAME = 1;
    static final int OP_CLOSE = 2;

    /** One frame: its opcode and its JSON. */
    record Frame(int op, JsonObject body) {}

    private final Closeable handle;
    private final DataInputStream in;
    private final OutputStream out;

    private DiscordIpc(Closeable handle, InputStream in, OutputStream out) {
        this.handle = handle;
        this.in = new DataInputStream(in);
        this.out = out;
    }

    /** Connects to the first Discord pipe that answers and greets it as the app {@code appId}. */
    public static DiscordIpc connect(long appId) throws IOException {
        IOException last = new IOException("Discord is not running");
        for (int i = 0; i < 10; i++) {
            DiscordIpc ipc;
            try {
                ipc = open(i);
            } catch (IOException e) {
                last = e;
                continue;
            }
            try {
                ipc.handshake(appId);
                return ipc;
            } catch (IOException e) {
                ipc.close();
                last = e;
            }
        }
        throw last;
    }

    private static DiscordIpc open(int index) throws IOException {
        String name = "discord-ipc-" + index;
        if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
            RandomAccessFile pipe = new RandomAccessFile("\\\\.\\pipe\\" + name, "rw");
            return new DiscordIpc(pipe, new FileInputStream(pipe.getFD()), new FileOutputStream(pipe.getFD()));
        }
        for (Path dir : unixDirs()) {
            Path socket = dir.resolve(name);
            if (!Files.exists(socket)) continue;
            SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
            try {
                channel.connect(UnixDomainSocketAddress.of(socket));
            } catch (IOException e) {
                channel.close();
                continue;
            }
            return new DiscordIpc(channel, Channels.newInputStream(channel), Channels.newOutputStream(channel));
        }
        throw new IOException("No " + name);
    }

    /** Where Discord puts its socket on Linux and macOS, plain and inside the Flatpak and Snap sandboxes. */
    private static Path[] unixDirs() {
        String base = "/tmp";
        for (String env : new String[] {"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
            String value = System.getenv(env);
            if (value != null && !value.isBlank()) {
                base = value;
                break;
            }
        }
        Path root = Path.of(base);
        return new Path[] {root, root.resolve("app/com.discordapp.Discord"), root.resolve("snap.discord")};
    }

    private void handshake(long appId) throws IOException {
        JsonObject hello = new JsonObject();
        hello.addProperty("v", 1);
        hello.addProperty("client_id", Long.toString(appId));
        write(OP_HANDSHAKE, hello);
        Frame ready = read();
        JsonElement evt = ready.body().get("evt");
        if (ready.op() != OP_FRAME || evt == null || !"READY".equals(evt.getAsString())) {
            throw new IOException("Discord refused the handshake: " + ready.body());
        }
    }

    /** Shows {@code activity} on the profile, or clears it when null. Waits for Discord's answer. */
    public void setActivity(JsonObject activity) throws IOException {
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        args.add("activity", activity == null ? JsonNull.INSTANCE : activity);
        JsonObject command = new JsonObject();
        command.addProperty("cmd", "SET_ACTIVITY");
        command.add("args", args);
        String nonce = UUID.randomUUID().toString();
        command.addProperty("nonce", nonce);
        write(OP_FRAME, command);
        // Discord answers each command; read until ours, so its replies never pile up in the pipe
        for (int i = 0; i < 8; i++) {
            Frame reply = read();
            JsonElement replyNonce = reply.body().get("nonce");
            if (replyNonce == null || !replyNonce.isJsonPrimitive() || !nonce.equals(replyNonce.getAsString())) continue;
            JsonElement evt = reply.body().get("evt");
            if (evt != null && evt.isJsonPrimitive() && "ERROR".equals(evt.getAsString())) {
                throw new IOException("Discord refused the activity: " + reply.body().get("data"));
            }
            return;
        }
    }

    private void write(int op, JsonObject body) throws IOException {
        out.write(encode(op, body));
        out.flush();
    }

    private Frame read() throws IOException {
        byte[] header = new byte[8];
        in.readFully(header);
        Frame frame = decode(header, in);
        if (frame.op() == OP_CLOSE) throw new EOFException("Discord closed the pipe: " + frame.body());
        return frame;
    }

    static byte[] encode(int op, JsonObject body) {
        byte[] json = body.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(8 + json.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(op).putInt(json.length).put(json);
        return buffer.array();
    }

    static Frame decode(byte[] header, InputStream rest) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int op = buffer.getInt();
        int length = buffer.getInt();
        if (length < 0 || length > 1 << 20) throw new IOException("Bad Discord frame length " + length);
        byte[] json = new byte[length];
        new DataInputStream(rest).readFully(json);
        JsonElement body = JsonParser.parseString(new String(json, StandardCharsets.UTF_8));
        return new Frame(op, body.isJsonObject() ? body.getAsJsonObject() : new JsonObject());
    }

    @Override
    public void close() {
        try {
            handle.close();
        } catch (IOException ignored) {
        }
    }
}
