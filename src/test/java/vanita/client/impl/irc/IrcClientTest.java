package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLSession;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocketHandshakeException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IrcClientTest {
    @Test
    void subjectIsTheSubOfThePayload() {
        // {"sub":"ana"} in base64url
        assertEquals("ana", IrcClient.subject("eyJzdWIiOiJhbmEifQ.x"));
    }

    @Test
    void subjectOfJunkIsNull() {
        assertNull(IrcClient.subject("lixo"));
        assertNull(IrcClient.subject("!!!.x"));
        assertNull(IrcClient.subject("e30.x")); // {} has no sub
    }

    @Test
    void hubUriSwapsTheScheme() {
        assertEquals(URI.create("wss://example.dev/hub"), IrcClient.hubUri(URI.create("https://example.dev")));
        assertEquals(URI.create("ws://localhost:8787/hub"), IrcClient.hubUri(URI.create("http://localhost:8787/")));
    }

    @Test
    void handshakeStatusIsFoundUnderTheCompletionException() {
        Throwable refused = new CompletionException(new WebSocketHandshakeException(response(403)));
        assertEquals(403, IrcClient.handshakeStatus(refused));
        assertEquals(401, IrcClient.handshakeStatus(new WebSocketHandshakeException(response(401))));
        assertEquals(-1, IrcClient.handshakeStatus(new CompletionException(new IOException("down"))));
    }

    @Test
    void only403EndsTheReconnects() {
        assertTrue(IrcClient.endsReconnects(403));
        assertFalse(IrcClient.endsReconnects(401));
        assertFalse(IrcClient.endsReconnects(-1));
    }

    private static HttpResponse<Object> response(int status) {
        return new HttpResponse<>() {
            @Override public int statusCode() { return status; }
            @Override public HttpRequest request() { return null; }
            @Override public Optional<HttpResponse<Object>> previousResponse() { return Optional.empty(); }
            @Override public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (a, b) -> true); }
            @Override public Object body() { return null; }
            @Override public Optional<SSLSession> sslSession() { return Optional.empty(); }
            @Override public URI uri() { return URI.create("wss://example.dev/hub"); }
            @Override public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
        };
    }
}
