package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.FinishUsingEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Queue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's ChorusControl: after a chorus fruit you stay where you ate it, and the teleport the server picked waits
 * (its accept and your moves are held back) while a box shows where it would take you. Sneak to take it. Smart takes
 * it at once, unless an enemy stands within Range of the spot. Yaw sets where you look afterwards.
 */
@AutoService(Module.class)
public class ChorusControl extends Module {
    public enum Yaw { Keep, Invert, Pos }

    public final EnumSetting<Yaw> yaw = enm("Yaw", "Where you look after the teleport: as before, away from or toward where you ate", Yaw.Keep);
    public final BooleanSetting smart = bool("Smart", "Teleports at once unless an enemy is near the spot", true);
    public final NumberSetting range = num("Range", "How near the enemy must be", 1, 10, 4, 0.5, null, null).withSuffix("m").in(smart);
    public final BooleanSetting render = bool("Render", "Shows where the teleport goes", true);
    public final ColorSetting fill = color("Fill", "The box's fill", new Color(255, 255, 255, 26), true).in(render);
    public final ColorSetting outline = color("Outline", "The box's outline", new Color(255, 255, 255, 180), true).in(render);
    public final NumberSetting lineWidth = num("LineWidth", "The outline's width", 0.1, 3.0, 1.0, 0.1, null, null).in(render);

    private final Queue<Packet<?>> held = new ArrayDeque<>();
    /** Holding: a chorus fruit was eaten and the teleport waits. */
    private boolean holding;
    private boolean movedBack;
    private Vec3 origin;
    /** Where the server put you; written on the network thread. */
    private volatile Vec3 target;

    public ChorusControl() {
        super("ChorusControl", "Lets you choose whether to take a chorus teleport. Sneak to teleport", Category.MISC);
        listen(FinishUsingEvent.class, this::onEat);
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(MoveEvent.class, e -> {
            if (holding) e.set(0, 0, 0);
        });
        listen(DisconnectEvent.class, e -> reset());
    }

    @Override
    public void onDisable() {
        if (holding) release();
        reset();
    }

    private void reset() {
        holding = false;
        movedBack = false;
        origin = null;
        target = null;
        held.clear();
    }

    private void onEat(FinishUsingEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || !event.stack().is(Items.CHORUS_FRUIT) || player.isShiftKeyDown()) return;
        origin = player.position();
        target = null;
        movedBack = false;
        holding = true;
    }

    private void onSend(PacketEvent.Send event) {
        if (!holding || MC.player == null || MC.player.isShiftKeyDown()) return;
        if (event.packet() instanceof ServerboundAcceptTeleportationPacket || event.packet() instanceof ServerboundMovePlayerPacket) {
            held.add(event.packet());
            event.setCancelled(true);
        }
    }

    /** On the network thread: only notes where the teleport goes. */
    private void onReceive(PacketEvent.Receive event) {
        LocalPlayer player = MC.player;
        if (!holding || player == null || !(event.packet() instanceof ClientboundPlayerPositionPacket packet)) return;
        Vec3 to = packet.change().position();
        target = new Vec3(packet.relatives().contains(Relative.X) ? player.getX() + to.x : to.x,
                packet.relatives().contains(Relative.Y) ? player.getY() + to.y : to.y,
                packet.relatives().contains(Relative.Z) ? player.getZ() + to.z : to.z);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (!holding || player == null || MC.level == null) return;
        Vec3 to = target;
        // The client took the teleport; it goes back to where you ate, once.
        if (to != null && !movedBack && player.position().distanceTo(origin) > 1) {
            player.setPos(origin);
            movedBack = true;
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.zza = 0;
        player.xxa = 0;
        if (to == null) return;
        if (player.isShiftKeyDown() || !player.isAlive() || (smart.get() && !enemyNear(to))) release();
    }

    private boolean enemyNear(Vec3 spot) {
        for (Player other : MC.level.players()) {
            if (other == MC.player || !other.isAlive() || Manager.FRIEND.contains(other.getGameProfile().name())) continue;
            if (other.distanceTo(MC.player) > 15) continue;
            if (spot.add(0, 0.5, 0).distanceTo(other.getBoundingBox().getCenter()) < range.getDouble()) return true;
        }
        return false;
    }

    /** Sends what was held: the server gets the accept and you land where it put you. */
    private void release() {
        LocalPlayer player = MC.player;
        holding = false;
        target = null;
        if (player == null) {
            held.clear();
            return;
        }
        while (!held.isEmpty()) player.connection.send(held.poll());
        if (origin != null && yaw.get() != Yaw.Keep) {
            float look = RotationMath.rotation(player.getX(), player.getEyeY(), player.getZ(), origin.x, origin.y, origin.z)[0];
            player.setYRot(yaw.get() == Yaw.Invert ? look + 180 : look);
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        Vec3 to = target;
        LocalPlayer player = MC.player;
        if (!render.get() || !holding || to == null || player == null) return;
        AABB size = player.getBoundingBox();
        AABB box = new AABB(0, 0, 0, size.getXsize(), size.getYsize(), size.getZsize())
                .move(to.x - size.getXsize() / 2, to.y, to.z - size.getZsize() / 2);
        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            fills.box(box, fill.get().getRGB());
        }
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            lines.box(box, outline.get().getRGB(), lineWidth.getFloat());
        }
    }
}
