package vanita.client.impl.irc;

import java.util.regex.Pattern;

/** Where a typed chat message goes: the server, or the IRC (prefix, or the IRC mode the toggle turns on). */
public final class ChatRoute {
    public record Decision(boolean irc, String text) {}

    private ChatRoute() {}

    public static Decision decide(String message, String ircPrefix, String commandPrefix, boolean ircMode) {
        if (!commandPrefix.isEmpty() && message.startsWith(commandPrefix)) return new Decision(false, message);
        if (!ircPrefix.isEmpty() && message.startsWith(ircPrefix)) {
            return new Decision(true, message.substring(ircPrefix.length()).trim());
        }
        if (ircMode) return new Decision(true, message.trim());
        return new Decision(false, message);
    }

    /** {@code conta} as a whole word in {@code text}, any case. */
    public static boolean mentions(String text, String conta) {
        if (conta == null || conta.isEmpty()) return false;
        return Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(conta) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE)
                .matcher(text).find();
    }
}
