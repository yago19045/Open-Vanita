package vanita.client.impl.management.alts;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vanita.client.impl.util.log.Log;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/**
 * Microsoft sign-in with the OAuth device code flow: the screen shows a code, you type it at microsoft.com/link in your
 * own browser, and the client never sees the password. Then Xbox Live, XSTS and Minecraft services trade that for a
 * Minecraft access token.
 *
 * <p>Nothing here logs a token or a response body: they carry credentials. Errors are logged by exception class only.
 */
public final class MicrosoftAuth {
    /** The Minecraft launcher's client, which works with the live.com endpoints and a raw RPS ticket. */
    public static final String CLIENT_ID = "00000000402b5328";

    private static final String DEVICE_CODE_URL = "https://login.live.com/oauth20_connect.srf";
    private static final String TOKEN_URL = "https://login.live.com/oauth20_token.srf";
    private static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    private static final String XBL_URL = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String LOGIN_URL = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile";
    private static final String DEFAULT_LINK = "https://www.microsoft.com/link";

    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            // None of these endpoints redirects; following one could resend a bearer token to another host.
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private MicrosoftAuth() {}

    public enum Stage { REQUESTING, WAITING, AUTHENTICATING, DONE, FAILED, CANCELLED }

    /**
     * A sign-in in progress. Written by its own thread, read by the screen every tick, hence volatile. Every stage change
     * goes through a method synchronized on this object that refuses to leave CANCELLED, so a reply arriving just after
     * {@link #cancel()} can never revive the sign-in or publish a result.
     */
    public static final class Login {
        private volatile Stage stage = Stage.REQUESTING;
        private volatile String userCode = "";
        private volatile String verificationUri = DEFAULT_LINK;
        private volatile String message = "Asking Microsoft for a code...";
        private volatile Alt result;
        private volatile Thread thread;

        public Stage stage() { return stage; }
        public String userCode() { return userCode; }
        public String verificationUri() { return verificationUri; }
        public String message() { return message; }
        public Alt result() { return result; }

        public boolean running() {
            return stage == Stage.REQUESTING || stage == Stage.WAITING || stage == Stage.AUTHENTICATING;
        }

        /** Stops at once: the wait between polls is interrupted. Final: the stage never leaves CANCELLED. */
        public void cancel() {
            Thread t;
            synchronized (this) {
                if (!running()) return;
                stage = Stage.CANCELLED;
                message = "Sign-in cancelled.";
                t = thread;
            }
            if (t != null) t.interrupt();
        }

        /** The code is ready to show. False when cancelled meanwhile: the worker stops. */
        private synchronized boolean waiting(String code, String uri) {
            if (!running()) return false;
            userCode = code;
            verificationUri = uri;
            message = "Open the link, type the code, then come back.";
            stage = Stage.WAITING;
            return true;
        }

        /** False when cancelled meanwhile: the worker stops. */
        private synchronized boolean authenticating() {
            if (!running()) return false;
            message = "Signing in to Xbox Live...";
            stage = Stage.AUTHENTICATING;
            return true;
        }

        /** Publishes the account unless cancelled meanwhile, in which case it is dropped. */
        private synchronized void done(Alt alt) {
            if (!running()) return;
            result = alt;
            message = "Signed in as " + alt.getName() + ".";
            stage = Stage.DONE;
        }

        private synchronized void fail(String reason) {
            if (!running()) return;
            message = reason;
            stage = Stage.FAILED;
        }
    }

    public record RefreshResult(Status status, String message) {
        public enum Status { OK, REJECTED, FAILED }
    }

    /** Starts a sign-in on a daemon thread and returns the object the screen follows. Does not block. */
    public static Login startDeviceLogin() {
        Login login = new Login();
        Thread thread = new Thread(() -> run(login), "Vanita Microsoft Login");
        thread.setDaemon(true);
        login.thread = thread;
        thread.start();
        return login;
    }

    private static void run(Login login) {
        try {
            Reply device = post(DEVICE_CODE_URL, form("client_id", CLIENT_ID, "scope", SCOPE, "response_type", "device_code"));
            if (device.json() == null || !device.json().has("device_code")) {
                login.fail(httpError(device, "Microsoft"));
                return;
            }
            JsonObject d = device.json();
            if (!login.waiting(string(d, "user_code", ""), string(d, "verification_uri", DEFAULT_LINK))) return;

            int interval = Math.max(1, d.has("interval") ? d.get("interval").getAsInt() : 5);
            long deadline = System.currentTimeMillis() + (d.has("expires_in") ? d.get("expires_in").getAsLong() : 900L) * 1000L;
            JsonObject token = poll(login, d.get("device_code").getAsString(), interval, deadline);
            if (token == null) return;

            if (!login.authenticating()) return;
            Chain chain = exchange(token.get("access_token").getAsString());
            if (chain.error() != null) {
                login.fail(chain.error());
                return;
            }
            Alt alt = chain.alt();
            alt.setRefreshToken(string(token, "refresh_token", null));
            login.done(alt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // A cancel interrupts the HTTP call, which then throws: that is not a failure worth logging.
            if (login.stage() == Stage.CANCELLED) return;
            Log.error("Microsoft sign-in failed ({})", e.getClass().getSimpleName());
            login.fail("Sign-in failed: " + e.getClass().getSimpleName());
        }
    }

    /** Asks every {@code interval} seconds whether you authorized, until you do, decline, the code expires or cancel. */
    private static JsonObject poll(Login login, String deviceCode, int interval, long deadline) throws Exception {
        while (login.stage == Stage.WAITING) {
            if (System.currentTimeMillis() > deadline) {
                login.fail("The code expired. Start again.");
                return null;
            }
            Thread.sleep(interval * 1000L);
            if (login.stage != Stage.WAITING) return null;

            Reply reply = post(TOKEN_URL, form("client_id", CLIENT_ID, "device_code", deviceCode,
                    "grant_type", "urn:ietf:params:oauth:grant-type:device_code"));
            JsonObject json = reply.json();
            if (json == null) continue;
            if (json.has("access_token")) return json;

            switch (string(json, "error", "")) {
                case "authorization_pending" -> { }
                case "slow_down" -> interval += 5;
                case "authorization_declined" -> {
                    login.fail("You declined the sign-in.");
                    return null;
                }
                case "expired_token" -> {
                    login.fail("The code expired. Start again.");
                    return null;
                }
                default -> {
                    login.fail("Microsoft refused the sign-in.");
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * Trades the saved refresh token for a session. Microsoft usually sends back a rotated refresh token; it is stored on
     * the alt only when the whole chain (Xbox Live, XSTS, Minecraft) succeeds, otherwise the alt keeps the token it had,
     * which generally stays valid after a rotation. Blocking: call it from its own thread. The caller saves the file.
     */
    public static RefreshResult refresh(Alt alt) {
        if (alt.getRefreshToken() == null || alt.getRefreshToken().isEmpty()) {
            alt.setNeedsLogin(true);
            return new RefreshResult(RefreshResult.Status.REJECTED, "No saved token. Sign in with Microsoft again.");
        }
        try {
            Reply reply = post(TOKEN_URL, refreshForm(alt.getRefreshToken()));
            JsonObject token = reply.json();
            if (token == null || !token.has("access_token")) {
                // The error code only ("invalid_grant"...): the description may quote the request.
                String error = string(token, "error", "none");
                Log.warn("Microsoft refused the refresh: HTTP {}, error {}", reply.status(), error);
                if ("invalid_grant".equals(error)) {
                    alt.setNeedsLogin(true);
                    return new RefreshResult(RefreshResult.Status.REJECTED, "Microsoft rejected the saved token. Sign in again.");
                }
                return new RefreshResult(RefreshResult.Status.FAILED, httpError(reply, "Microsoft") + " (" + error + ")");
            }
            Chain chain = exchange(token.get("access_token").getAsString());
            if (chain.error() != null) return new RefreshResult(RefreshResult.Status.FAILED, chain.error());

            Alt fresh = chain.alt();
            alt.setName(fresh.getName());
            alt.setUuid(fresh.getUuid());
            alt.setAccessToken(fresh.getAccessToken());
            alt.setXuid(fresh.getXuid());
            alt.setRefreshToken(string(token, "refresh_token", alt.getRefreshToken()));
            alt.setNeedsLogin(false);
            return new RefreshResult(RefreshResult.Status.OK, "");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new RefreshResult(RefreshResult.Status.FAILED, "Interrupted.");
        } catch (Exception e) {
            Log.error("Microsoft refresh failed ({})", e.getClass().getSimpleName());
            return new RefreshResult(RefreshResult.Status.FAILED, "Refresh failed: " + e.getClass().getSimpleName());
        }
    }

    /**
     * The refresh request. The scope must be the one the sign-in asked for: without it Microsoft does not hand back a
     * token for Xbox Live, and the account looks invalid after every restart.
     */
    static String refreshForm(String refreshToken) {
        return form("client_id", CLIENT_ID, "scope", SCOPE, "grant_type", "refresh_token", "refresh_token", refreshToken);
    }

    /** Either the signed-in account (access token, xuid, name, UUID filled) or a sentence saying why not. */
    private record Chain(Alt alt, String error) {
        static Chain fail(String error) { return new Chain(null, error); }
    }

    private static Chain exchange(String microsoftToken) throws Exception {
        JsonObject xblProps = new JsonObject();
        xblProps.addProperty("AuthMethod", "RPS");
        xblProps.addProperty("SiteName", "user.auth.xboxlive.com");
        // live.com + MBI_SSL: the ticket goes raw. A v2.0 token would need "d=" in front.
        xblProps.addProperty("RpsTicket", microsoftToken);
        JsonObject xblBody = new JsonObject();
        xblBody.add("Properties", xblProps);
        xblBody.addProperty("RelyingParty", "http://auth.xboxlive.com");
        xblBody.addProperty("TokenType", "JWT");
        Reply xbl = postJson(XBL_URL, xblBody, null);
        if (xbl.json() == null || !xbl.json().has("Token")) return Chain.fail(httpError(xbl, "Xbox Live"));
        String[] xblClaims = claims(xbl.json());

        JsonObject xstsProps = new JsonObject();
        xstsProps.addProperty("SandboxId", "RETAIL");
        JsonArray tokens = new JsonArray();
        tokens.add(xbl.json().get("Token").getAsString());
        xstsProps.add("UserTokens", tokens);
        JsonObject xstsBody = new JsonObject();
        xstsBody.add("Properties", xstsProps);
        xstsBody.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        xstsBody.addProperty("TokenType", "JWT");
        Reply xsts = postJson(XSTS_URL, xstsBody, null);
        if (xsts.json() == null || !xsts.json().has("Token")) {
            String code = xsts.json() != null && xsts.json().has("XErr") ? xsts.json().get("XErr").getAsString() : null;
            return Chain.fail(code != null ? xstsError(code) : httpError(xsts, "XSTS"));
        }
        String[] xstsClaims = claims(xsts.json());
        String userHash = xstsClaims[0] != null ? xstsClaims[0] : xblClaims[0];
        if (userHash == null) return Chain.fail("Xbox Live did not return a user hash.");

        JsonObject mcBody = new JsonObject();
        mcBody.addProperty("identityToken", "XBL3.0 x=" + userHash + ";" + xsts.json().get("Token").getAsString());
        Reply login = postJson(LOGIN_URL, mcBody, null);
        if (login.json() == null || !login.json().has("access_token")) return Chain.fail(httpError(login, "Minecraft services"));
        String mcToken = login.json().get("access_token").getAsString();

        Reply profile = get(PROFILE_URL, mcToken);
        if (profile.status() == 404) return Chain.fail("This account does not own Minecraft: Java Edition.");
        JsonObject p = profile.json();
        if (p == null || !p.has("id") || !p.has("name")) return Chain.fail(httpError(profile, "Minecraft profile"));

        Alt alt = new Alt(Alt.Type.MICROSOFT, p.get("name").getAsString(), dashed(p.get("id").getAsString()));
        alt.setAccessToken(mcToken);
        alt.setXuid(xstsClaims[1] != null ? xstsClaims[1] : xblClaims[1]);
        return new Chain(alt, null);
    }

    /** {uhs, xid} from DisplayClaims.xui[0]; either may be null. */
    private static String[] claims(JsonObject response) {
        if (!response.has("DisplayClaims")) return new String[2];
        JsonElement xui = response.getAsJsonObject("DisplayClaims").get("xui");
        if (xui == null || !xui.isJsonArray() || xui.getAsJsonArray().isEmpty()) return new String[2];
        JsonObject first = xui.getAsJsonArray().get(0).getAsJsonObject();
        return new String[]{string(first, "uhs", null), string(first, "xid", null)};
    }

    static String xstsError(String code) {
        if (code == null) return "Xbox Live refused the sign-in.";
        return switch (code) {
            case "2148916233" -> "This account has no Xbox profile. Create one at xbox.com first.";
            case "2148916235" -> "Xbox Live is not available in this account's country.";
            case "2148916236", "2148916237" -> "This account needs adult verification.";
            case "2148916238" -> "This is a child account. Add it to a family first.";
            default -> "Xbox Live refused the sign-in.";
        };
    }

    /** The profile id comes without dashes; {@code UUID.fromString} needs them. */
    static UUID dashed(String id) {
        if (id.contains("-")) return UUID.fromString(id);
        return UUID.fromString(id.replaceFirst(
                "(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)", "$1-$2-$3-$4-$5"));
    }

    static String form(String... pairs) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (!builder.isEmpty()) builder.append('&');
            builder.append(URLEncoder.encode(pairs[i], StandardCharsets.UTF_8)).append('=')
                    .append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8));
        }
        return builder.toString();
    }

    /** Status plus the parsed body (null when empty or not a JSON object). The body is never logged. */
    private record Reply(int status, JsonObject json) {
        /** The JSON carries tokens: never print it. */
        @Override
        public String toString() {
            return "Reply[status=" + status + "]";
        }
    }

    private static String httpError(Reply reply, String service) {
        return "HTTP " + reply.status() + " from " + service + ".";
    }

    private static Reply post(String url, String body) throws Exception {
        return send(request(url, null).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build());
    }

    private static Reply postJson(String url, JsonObject body, String bearer) throws Exception {
        return send(request(url, bearer).header("Content-Type", "application/json").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build());
    }

    private static Reply get(String url, String bearer) throws Exception {
        return send(request(url, bearer).GET().build());
    }

    private static HttpRequest.Builder request(String url, String bearer) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("User-Agent", "Vanita");
        if (bearer != null) builder.header("Authorization", "Bearer " + bearer);
        return builder;
    }

    /** The body is read on 4xx too: authorization_pending and XErr come back that way. */
    private static Reply send(HttpRequest request) throws Exception {
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        String body = response.body();
        JsonObject json = null;
        if (body != null && !body.isBlank()) {
            try {
                JsonElement parsed = JsonParser.parseString(body);
                if (parsed.isJsonObject()) json = parsed.getAsJsonObject();
            } catch (Exception ignored) {
                // Not JSON: the status alone tells what went wrong.
            }
        }
        return new Reply(response.statusCode(), json);
    }

    private static String string(JsonObject object, String key, String fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) return fallback;
        return object.get(key).getAsString();
    }
}
