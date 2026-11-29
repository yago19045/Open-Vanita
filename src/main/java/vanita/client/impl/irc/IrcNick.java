package vanita.client.impl.irc;

/** The nick the hub accepts (license-server/src/hub/rules.ts NICK): 1 to 16 of [A-Za-z0-9_]. */
public final class IrcNick {
    public static final int MAX = 16;
    public static final String FALLBACK = "Player";

    private IrcNick() {}

    /** {@code name} without the characters the hub refuses, cut to 16; {@link #FALLBACK} when nothing is left. */
    public static String clean(String name) {
        if (name == null) return FALLBACK;
        StringBuilder out = new StringBuilder(MAX);
        for (int i = 0; i < name.length() && out.length() < MAX; i++) {
            char c = name.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') out.append(c);
        }
        return out.isEmpty() ? FALLBACK : out.toString();
    }
}
