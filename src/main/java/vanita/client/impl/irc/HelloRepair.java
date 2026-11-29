package vanita.client.impl.irc;

/**
 * Whether a {@code bad_message} means the hub never got this connection's hello (it sends no ack, and a seat without
 * a nick refuses every chat with {@code bad_message}). Asks for a new hello at most once per connection, so a chat
 * the hub refuses for itself (too long) cannot spend the rate limit on hellos.
 */
public final class HelloRepair {
    private boolean lastWasChat;
    private boolean used;

    /** A new connection: its hello comes next. */
    public void opened() {
        lastWasChat = false;
        used = false;
    }

    public void sentHello() {
        lastWasChat = false;
    }

    public void sentChat() {
        lastWasChat = true;
    }

    /** The hub answered {@code bad_message}: true when a new hello should be sent. */
    public boolean badMessage() {
        if (!lastWasChat || used) return false;
        used = true;
        return true;
    }
}
