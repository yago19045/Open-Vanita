package vanita.client.impl.management.alts;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * One account in the alt manager. OFFLINE is a nickname whose UUID comes from the name, the way an offline-mode server
 * computes it. MICROSOFT is a real account: only its refresh token is stored; the access token and xuid live in memory.
 * Pure: no Minecraft.
 */
public final class Alt {
    public enum Type { OFFLINE, MICROSOFT }

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private final Type type;
    private String name;
    private UUID uuid;
    /** Secret. Never logged or shown. */
    private String refreshToken;
    private String accessToken;
    private String xuid;
    private boolean needsLogin;

    public Alt(Type type, String name, UUID uuid) {
        this.type = type;
        this.name = name;
        this.uuid = uuid;
    }

    public static Alt offline(String name) {
        return new Alt(Type.OFFLINE, name, UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)));
    }

    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /** A Microsoft account that has not traded its refresh token for an access token since the game started. */
    public boolean needsRefresh() {
        return type == Type.MICROSOFT && (accessToken == null || accessToken.isEmpty());
    }

    public Type getType() { return type; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public UUID getUuid() { return uuid; }
    public void setUuid(UUID uuid) { this.uuid = uuid; }
    public String getRefreshToken() { return refreshToken; }
    public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }
    public String getAccessToken() { return accessToken; }
    public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
    public String getXuid() { return xuid; }
    public void setXuid(String xuid) { this.xuid = xuid; }
    /** Set when Microsoft rejected the saved refresh token: the account has to sign in again. */
    public boolean needsLogin() { return needsLogin; }
    public void setNeedsLogin(boolean needsLogin) { this.needsLogin = needsLogin; }
}
