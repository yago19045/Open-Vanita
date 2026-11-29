package vanita.client.impl.irc;

import com.google.gson.JsonParser;
import vanita.client.impl.util.log.Log;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The connection to the hub: opens it with the saved license token, reconnects with {@link Backoff}, and hands every
 * message to the game thread. Reads the token file on each connect, so the background renewal is picked up.
 * <p>
 * Each connect attempt has a generation; {@link #stop} moves it on, so a socket that opens or closes late (after a
 * stop, or after a quick stop and start) is shut or ignored instead of touching the current connection.
 */
public final class IrcClient {
    public static final IrcClient INSTANCE = new IrcClient();
    /** Another login of this account took the connection. */
    public static final int CLOSE_REPLACED = 4000;
    /** The account was banned. */
    public static final int CLOSE_BANNED = 4001;
    /** Not a close code: the handshake was refused with 403 (banned or expired license). */
    public static final int HANDSHAKE_FORBIDDEN = 403;

    private final IrcState state = new IrcState();
    private final Backoff backoff = new Backoff();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "vanita-irc");
        thread.setDaemon(true);
        return thread;
    });
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private volatile WebSocket socket;
    /**
     * The last send queued on {@link #socket}: the JDK WebSocket takes one send at a time, so each one waits for the
     * one before it. Guarded by {@code this}; a fresh chain for each connection.
     */
    private CompletableFuture<Void> outgoing = CompletableFuture.completedFuture(null);
    private volatile boolean running;
    private volatile int generation;
    private volatile String conta;
    private volatile Consumer<IrcProtocol.Incoming> listener = message -> {};
    /** Called on the game thread right after a connection opens (the module sends hello). */
    private volatile Runnable onOpen = () -> {};
    /** Called on the game thread when the reconnects end: the hub closed with 4000 or 4001, or the handshake got 403. */
    private volatile IntConsumer onFinalClose = code -> {};

    private IrcClient() {}

    public IrcState state() {
        return state;
    }

    /** The account in the token ({@code sub}), or null before the first connect. */
    public String conta() {
        return conta;
    }

    public boolean connected() {
        return socket != null;
    }

    public void listen(Consumer<IrcProtocol.Incoming> listener, Runnable onOpen, IntConsumer onFinalClose) {
        this.listener = listener;
        this.onOpen = onOpen;
        this.onFinalClose = onFinalClose;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        backoff.reset();
        int current = ++generation;
        scheduler.execute(() -> connect(current));
    }

    public synchronized void stop() {
        running = false;
        generation++;
        WebSocket open = socket;
        socket = null;
        state.clear();
        if (open != null) open.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
    }

    /** Queues one message; false when there is no connection. A send that fails later is logged and dropped. */
    public synchronized boolean send(String json) {
        WebSocket open = socket;
        if (open == null) return false;
        queue(open, ws -> ws.sendText(json, true));
        return true;
    }

    /** Runs {@code op} on {@code ws} after every send queued before it; the future is the one {@code op} returns. */
    private synchronized CompletableFuture<WebSocket> queue(WebSocket ws, Function<WebSocket, CompletableFuture<WebSocket>> op) {
        CompletableFuture<WebSocket> sent = outgoing.thenCompose(ignored -> op.apply(ws));
        outgoing = sent.handle((result, error) -> {
            // only the class of the exception, as on connect
            if (error != null) Log.debug("IRC send failed: {}", root(error).getClass().getSimpleName());
            return null;
        });
        return sent;
    }

    private static Throwable root(Throwable error) {
        while (error.getCause() != null && error.getCause() != error) error = error.getCause();
        return error;
    }

    /** The HTTP status of a refused handshake somewhere in the causes of {@code error}, or -1. */
    static int handshakeStatus(Throwable error) {
        for (Throwable at = error; at != null; at = at.getCause() == at ? null : at.getCause()) {
            if (at instanceof WebSocketHandshakeException handshake && handshake.getResponse() != null) {
                return handshake.getResponse().statusCode();
            }
        }
        return -1;
    }

    /** 403 is a banned or expired license: retrying does not help. 401 may be a token the renewal is about to fix. */
    static boolean endsReconnects(int handshakeStatus) {
        return handshakeStatus == HANDSHAKE_FORBIDDEN;
    }

    /** Ends the reconnects of {@code attempt} and tells the module {@code code}, once. */
    private synchronized void finish(int attempt, int code) {
        if (!current(attempt)) return;
        running = false;
        MC.execute(() -> onFinalClose.accept(code));
    }

    private boolean current(int attempt) {
        return running && attempt == generation;
    }

    private void connect(int attempt) {
    }

    private void retry(int attempt) {
        if (current(attempt)) scheduler.schedule(() -> connect(attempt), backoff.nextDelayMs(), TimeUnit.MILLISECONDS);
    }

    private static String readToken() {
        return null;
    }

    /** {@code server}'s {@code /hub}, over ws or wss as the server is http or https. */
    static URI hubUri(URI server) {
        return URI.create("wss://127.0.0.1/hub");
    }

    /** The account name in the token's payload (shown to us only; the hub reads it itself). */
    static String subject(String token) {
        try {
            String body = token.substring(0, token.indexOf('.'));
            String json = new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8);
            return JsonParser.parseString(json).getAsJsonObject().get("sub").getAsString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private final class Listener implements WebSocket.Listener {
        private final int attempt;
        private final StringBuilder partial = new StringBuilder();
        /** Set once the close of this connection was handled (by the socket, or by the keepalive). Guarded by IrcClient.this. */
        private boolean finished;
        private Keepalive keepalive;
        private ScheduledFuture<?> pings;

        private Listener(int attempt) {
            this.attempt = attempt;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            synchronized (IrcClient.this) {
                if (!current(attempt)) {
                    webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
                    return;
                }
                socket = webSocket;
                outgoing = CompletableFuture.completedFuture(null);
                keepalive = new Keepalive(System.currentTimeMillis());
                pings = scheduler.scheduleAtFixedRate(() -> beat(webSocket), Keepalive.PING_MS, Keepalive.PING_MS, TimeUnit.MILLISECONDS);
            }
            backoff.reset();
            MC.execute(onOpen);
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                IrcProtocol.Incoming message = IrcProtocol.read(partial.toString());
                partial.setLength(0);
                if (message != null && current(attempt)) {
                    state.apply(message);
                    MC.execute(() -> listener.accept(message));
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPong(WebSocket webSocket, ByteBuffer message) {
            Keepalive alive = keepalive;
            if (alive != null) alive.pong(System.currentTimeMillis());
            webSocket.request(1);
            return null;
        }

        /** On the scheduler, every 30 s while this is the current connection: a ping, or giving up on a silent socket. */
        private void beat(WebSocket webSocket) {
            synchronized (IrcClient.this) {
                if (finished || !current(attempt) || socket != webSocket) {
                    pings.cancel(false);
                    return;
                }
            }
            if (keepalive.expired(System.currentTimeMillis())) {
                dead(webSocket);
                return;
            }
            queue(webSocket, ws -> ws.sendPing(ByteBuffer.allocate(0))).whenComplete((ws, error) -> {
                if (error != null) dead(webSocket);
            });
        }

        /** No pong in time, or the ping could not go out: drop the socket and reconnect as after any other close. */
        private void dead(WebSocket webSocket) {
            Log.debug("IRC connection silent, reconnecting");
            webSocket.abort();
            closed(webSocket, -1);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closed(webSocket, statusCode);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            closed(webSocket, -1);
        }

        private void closed(WebSocket webSocket, int code) {
            synchronized (IrcClient.this) {
                if (finished) return; // the keepalive already handled it, or the socket reported twice
                finished = true;
                if (pings != null) pings.cancel(false);
                if (attempt != generation) return; // a connection stop() already let go of
                if (socket == webSocket) socket = null;
                state.clear();
                // Replaced by another login of this account, or banned: no point reconnecting.
                if (code == CLOSE_REPLACED || code == CLOSE_BANNED) {
                    finish(attempt, code);
                    return;
                }
            }
            retry(attempt);
        }
    }
}
