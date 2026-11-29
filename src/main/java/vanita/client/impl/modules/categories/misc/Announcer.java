package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import vanita.client.impl.event.events.BlockBreakEvent;
import vanita.client.impl.event.events.FinishUsingEvent;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Announcer: says in chat how far you walked, what you broke and what you ate, and who joined or left. At most
 * one message per Delay, counting your own chat messages. ClientSide shows the messages only to you.
 */
@AutoService(Module.class)
public class Announcer extends Module {
    public final BooleanSetting clientSide = bool("ClientSide", "Only you see the messages", false);
    public final BooleanSetting compact = bool("Compact", "Short join and leave messages", false).in(clientSide);
    public final BooleanSetting joins = bool("Joins", "Players joining and leaving", false);
    public final BooleanSetting friends = bool("Friends", "Your friends", true).in(joins);
    public final BooleanSetting others = bool("Others", "Everyone else", true).in(joins);
    public final BooleanSetting move = bool("Move", "How far you walked", true);
    public final BooleanSetting breaks = bool("Break", "The blocks you broke", true);
    public final BooleanSetting eat = bool("Eat", "The food you ate", true);
    public final NumberSetting delay = num("Delay", "Time between messages", 1, 30, 10, 1, null, null).withSuffix("s");

    private static final String[] MOVE = {
            "I just flew over {blocks} blocks thanks to Vanita!",
            "Dank Vanita bin ich gerade über {blocks} Blöcke geflogen!",
            "Jag hoppade precis över {blocks} blocks tack vare Vanita!",
            "Właśnie przeleciałem ponad {blocks} bloki dzięki Vanita!",
            "Ho appena camminato per {blocks} blocchi grazie a Vanita!",
            "Acabei de voar {blocks} blocos graças ao Vanita!",
            "I just fwew ovew {blocks} bwoccs thanks to Vanita! :3",
    };
    private static final String[] BREAK = {
            "I just destroyed {amount} {name} with the power of Vanita!",
            "Ich habe gerade {amount} {name} mit der Kraft von Vanita zerstört!",
            "Jag förstörde precis {amount} {name} tack vare Vanita!",
            "Właśnie zniszczyłem {amount} {name} za pomocą Vanita!",
            "Ho appena distrutto {amount} {name} grazie al potere di Vanita!",
            "Acabei de quebrar {amount} {name} com o poder do Vanita!",
            "I just destwoyed {amount} {name} with the powew of Vanita! :3",
    };
    private static final String[] EAT = {
            "I just ate {amount} {name} thanks to Vanita!",
            "Ich habe gerade {amount} {name} dank Vanita gegessen!",
            "Jag åt precis {amount} {name} tack vare Vanita!",
            "Właśnie zjadłem {amount} {name} dzięki Vanita!",
            "Ho appena mangiato {amount} {name} grazie a Vanita!",
            "Acabei de comer {amount} {name} graças ao Vanita!",
            "I just ate {amount} {name} thanks to Vanita! ^-^",
    };

    private long lastMessage;
    private double walked;
    private int eaten;
    private int broken;

    public Announcer() {
        super("Announcer", "Lets the others know what you're doing", Category.MISC);
        drawn.set(false);
        listen(PacketEvent.Send.class, e -> {
            if (e.packet() instanceof ServerboundChatPacket) lastMessage = System.currentTimeMillis();
        });
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(FinishUsingEvent.class, this::onEat);
        listen(BlockBreakEvent.class, e -> onBreak(e.state().getBlock().getName().getString()));
        listen(MineEvent.Broken.class, e -> {
            if (MC.level != null) onBreak(MC.level.getBlockState(e.pos()).getBlock().getName().getString());
        });
    }

    @Override
    public void onEnable() {
        eaten = 0;
        broken = 0;
        walked = 0;
        lastMessage = System.currentTimeMillis();
    }

    private boolean ready() {
        return System.currentTimeMillis() - lastMessage >= delay.getDouble() * 1000;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        walked += Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
        if (walked >= 1000) walked = 0;
        if (!move.get() || walked < 1 || !ready()) return;
        announce(pick(MOVE).replace("{blocks}", String.format(Locale.ROOT, "%.2f", walked)));
        walked = 0;
    }

    private void onEat(FinishUsingEvent event) {
        if (!eat.get() || MC.player == null || !event.stack().has(DataComponents.FOOD)) return;
        eaten++;
        if (eaten < ThreadLocalRandom.current().nextInt(1, 7) || !ready()) return;
        announce(pick(EAT).replace("{amount}", String.valueOf(eaten)).replace("{name}", event.stack().getHoverName().getString()));
        eaten = 0;
    }

    private void onBreak(String block) {
        if (MC.player == null) return;
        broken++;
        if (!breaks.get() || broken < ThreadLocalRandom.current().nextInt(1, 7) || !ready()) return;
        String[] names = {block, "Air", "Bedrock", "Barrier"};
        announce(pick(BREAK).replace("{amount}", String.valueOf(broken)).replace("{name}", pick(names)));
        broken = 0;
    }

    /** On the network thread: reads the packet, then hands the messages to the client thread. */
    private void onReceive(PacketEvent.Receive event) {
        if (!joins.get() || !ready()) return;
        LocalPlayer player = MC.player;
        if (player == null) return;
        List<String> lines = new ArrayList<>();
        if (event.packet() instanceof ClientboundPlayerInfoUpdatePacket update
                && update.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
            for (ClientboundPlayerInfoUpdatePacket.Entry entry : update.newEntries()) {
                if (entry.profile() == null || !entry.listed()) continue;
                String name = entry.profile().name();
                if (name.equals(player.getGameProfile().name()) || !announces(name)) continue;
                lines.add(joinLine(name, true));
            }
        } else if (event.packet() instanceof ClientboundPlayerInfoRemovePacket remove) {
            for (UUID id : remove.profileIds()) {
                PlayerInfo info = player.connection.getPlayerInfo(id);
                if (info == null || !announces(info.getProfile().name())) continue;
                lines.add(joinLine(info.getProfile().name(), false));
            }
        }
        if (lines.isEmpty()) return;
        lastMessage = System.currentTimeMillis();
        MC.execute(() -> lines.forEach(this::announce));
    }

    private boolean announces(String name) {
        return Manager.FRIEND.contains(name) ? friends.get() : others.get();
    }

    private String joinLine(String name, boolean joined) {
        boolean friend = Manager.FRIEND.contains(name);
        if (clientSide.get() && compact.get()) return name + (joined ? " joined" : " left") + (friend ? " [friend]" : "");
        return (friend ? "My friend " + name : name) + (joined ? " has joined the game!" : " has left the game!");
    }

    private void announce(String text) {
        if (MC.player == null) return;
        lastMessage = System.currentTimeMillis();
        if (clientSide.get()) ChatUtil.sendMessage(text);
        else MC.player.connection.sendChat(text);
    }

    private static String pick(String[] options) {
        return options[ThreadLocalRandom.current().nextInt(options.length)];
    }
}
