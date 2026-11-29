package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.world.level.Level;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's CoordLogger: copies where you were to the clipboard when you leave the server or die. */
@AutoService(Module.class)
public class CoordLogger extends Module {
    public final BooleanSetting log = bool("Log", "Copies them when you leave or get kicked", true);
    public final BooleanSetting death = bool("Death", "Copies them when you die", true);

    /** Kept from the last tick: the death packet arrives on the network thread. */
    private volatile String text;

    public CoordLogger() {
        super("CoordLogger", "Copies your coordinates when you log out or die", Category.MISC);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(DisconnectEvent.class, e -> {
            if (log.get() && MC.player != null) copy(coords(MC.player));
        });
    }

    @Override
    public void onTick() {
        if (MC.player != null && MC.level != null) text = coords(MC.player);
    }

    private void onReceive(PacketEvent.Receive event) {
        if (!death.get() || !(event.packet() instanceof ClientboundPlayerCombatKillPacket kill)) return;
        LocalPlayer player = MC.player;
        if (player == null || kill.playerId() != player.getId()) return;
        String coords = text;
        if (coords != null) MC.execute(() -> copy(coords));
    }

    private static void copy(String coords) {
        MC.keyboardHandler.setClipboard(coords);
    }

    private static String coords(LocalPlayer player) {
        return "X: %d, Y: %d, Z: %d in The %s".formatted(player.getBlockX(), player.getBlockY(), player.getBlockZ(), dimension(player.level()));
    }

    private static String dimension(Level level) {
        if (level.dimension() == Level.OVERWORLD) return "Overworld";
        if (level.dimension() == Level.NETHER) return "Nether";
        if (level.dimension() == Level.END) return "End";
        return level.dimension().identifier().getPath();
    }
}
