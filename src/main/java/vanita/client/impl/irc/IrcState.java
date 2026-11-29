package vanita.client.impl.irc;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Who is online in the IRC, by account; read by the render thread for the nametag logo. */
public final class IrcState {
    private final Map<String, IrcProtocol.IrcUser> byConta = new ConcurrentHashMap<>();
    private final Map<UUID, String> byUuid = new ConcurrentHashMap<>();

    public void apply(IrcProtocol.Incoming message) {
        switch (message) {
            case IrcProtocol.Online online -> {
                clear();
                online.users().forEach(this::put);
            }
            case IrcProtocol.Join join -> put(join.user());
            case IrcProtocol.Update update -> put(update.user());
            case IrcProtocol.Part part -> remove(part.user().conta());
            default -> {
            }
        }
    }

    public boolean hasUuid(UUID uuid) {
        return uuid != null && byUuid.containsKey(uuid);
    }

    public IrcProtocol.IrcUser byConta(String conta) {
        return byConta.get(conta);
    }

    public Collection<IrcProtocol.IrcUser> users() {
        return List.copyOf(byConta.values());
    }

    public void clear() {
        byConta.clear();
        byUuid.clear();
    }

    private void put(IrcProtocol.IrcUser user) {
        remove(user.conta());
        byConta.put(user.conta(), user);
        if (user.uuid() != null) byUuid.put(user.uuid(), user.conta());
    }

    private void remove(String conta) {
        IrcProtocol.IrcUser old = byConta.remove(conta);
        if (old != null && old.uuid() != null) byUuid.remove(old.uuid(), conta);
    }
}
