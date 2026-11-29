package vanita.client.impl.irc;

import java.util.regex.Pattern;

/** Chat buttons run client commands (".irc aceitar ..."); vanilla would send them to the server. */
public final class ClickRoute {
    /** The only commands a chat button may run here: answering an invite and opening the match. */
    private static final Pattern ALLOWED = Pattern.compile(
            "irc (?:(?:aceitar|recusar) [0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|partida)");

    private ClickRoute() {}

    /** The command without the client prefix when it is one of the allowed ones, else null (it goes to the server). */
    public static String clientCommand(String command, String prefix) {
        String text = command.startsWith("/") ? command.substring(1) : command;
        if (!text.startsWith(prefix)) return null;
        String rest = text.substring(prefix.length());
        return ALLOWED.matcher(rest).matches() ? rest : null;
    }
}
