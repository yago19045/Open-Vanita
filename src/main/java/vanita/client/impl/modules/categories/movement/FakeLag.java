package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.event.Priority;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Queue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's FakeLag: the chosen packets (and pongs, always) are held back. Blink sends them when you turn it off, Pulse
 * every Timeout, or at once when the server teleports an entity. The box shows where the server has you.
 */
@AutoService(Module.class)
public class FakeLag extends Module {
    public enum Mode { Blink, Pulse }

    public final EnumSetting<Mode> mode = enm("Mode", "Hold until off, or send every Timeout", Mode.Blink);
    public final NumberSetting timeout = num("Timeout", "Pulse: time between sends", () -> mode.get() == Mode.Pulse, 50, 1000, 200, 10, null, null).withSuffix("ms");
    public final GroupSetting packets = group("Packets");
    public final BooleanSetting movement = bool("Movement", "Movement packets", true).in(packets);
    public final BooleanSetting interact = bool("Interact", "Block placing and using", true).in(packets);
    public final BooleanSetting swing = bool("Swing", "Arm swings", true).in(packets);
    public final BooleanSetting swap = bool("Swap", "Hotbar slot changes", true).in(packets);
    public final BooleanSetting interactEntity = bool("InteractEntity", "Hits and entity uses", false).in(packets);
    public final BooleanSetting digging = bool("Digging", "Mining and item actions", false).in(packets);
    public final BooleanSetting all = bool("All", "Every packet", false).in(packets);
    public final BooleanSetting autoDisable = bool("AutoDisable", "Turns off after a while", false);
    public final NumberSetting disableTime = num("DisableTime", "How long it stays on", 0, 5, 1, 0.1, null, null).withSuffix("s").in(autoDisable);
    public final BooleanSetting render = bool("Render", "Shows where the server has you", true);
    public final ColorSetting fill = color("Fill", "The box's fill", new Color(0x50bd99ff, true), true).in(render);
    public final ColorSetting outline = color("Outline", "The box's outline", new Color(0x46bd99ff, true), true).in(render);
    public final NumberSetting lineWidth = num("LineWidth", "The outline's width", 0.1, 2, 1, 0.1, null, null).in(render);

    private final Queue<Packet<?>> queue = new ArrayDeque<>();
    private AABB box;
    private long enabledAt;
    private long lastPulse;
    /** Set on the network thread by an entity teleport: Pulse sends now. */
    private volatile boolean pulseNow;
    private boolean flushing;

    public FakeLag() {
        super("FakeLag", "Holds back packets until toggled off", Category.MOVEMENT);
        listen(PacketEvent.Send.class, Priority.LOWEST, this::onSend);
        listen(PacketEvent.Receive.class, e -> {
            if (e.packet() instanceof ClientboundTeleportEntityPacket && mode.get() == Mode.Pulse) pulseNow = true;
        });
        listen(DisconnectEvent.class, e -> {
            queue.clear();
            disable();
        });
    }

    @Override
    public void onEnable() {
        queue.clear();
        if (MC.player == null) {
            disable();
            return;
        }
        box = MC.player.getBoundingBox();
        enabledAt = lastPulse = System.currentTimeMillis();
        pulseNow = false;
    }

    @Override
    public void onDisable() {
        flush();
    }

    @Override
    public void onTick() {
        if (mode.get() == Mode.Pulse && (pulseNow || System.currentTimeMillis() - lastPulse >= timeout.getInt())) {
            pulseNow = false;
            flush();
            lastPulse = System.currentTimeMillis();
        }
        if (autoDisable.get() && System.currentTimeMillis() - enabledAt >= disableTime.getDouble() * 1000) disable();
    }

    private void onSend(PacketEvent.Send event) {
        if (flushing || event.isCancelled() || !holds(event.packet())) return;
        queue.add(event.packet());
        event.setCancelled(true);
    }

    private boolean holds(Packet<?> packet) {
        return all.get() || packet instanceof ServerboundPongPacket
                || (packet instanceof ServerboundMovePlayerPacket && movement.get())
                || (packet instanceof ServerboundUseItemOnPacket && interact.get())
                || ((packet instanceof ServerboundInteractPacket || packet instanceof ServerboundAttackPacket) && interactEntity.get())
                || (packet instanceof ServerboundPlayerActionPacket && digging.get())
                || (packet instanceof ServerboundPunchPacket && swing.get())
                || (packet instanceof ServerboundSetCarriedItemPacket && swap.get());
    }

    private void flush() {
        LocalPlayer player = MC.player;
        if (player == null) {
            queue.clear();
            return;
        }
        flushing = true;
        try {
            while (!queue.isEmpty()) player.connection.send(queue.poll());
        } finally {
            flushing = false;
        }
        box = player.getBoundingBox();
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || box == null || MC.player == null) return;
        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            fills.box(box, fill.get().getRGB());
        }
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            lines.box(box, outline.get().getRGB(), lineWidth.getFloat());
        }
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
