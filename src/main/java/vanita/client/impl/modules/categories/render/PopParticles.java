package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;

import java.awt.Color;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Glowing orbs where an entity pops a totem. */
@AutoService(Module.class)
public class PopParticles extends OrbParticles {

    public enum ParticleType { Orbs, Normal }

    public final EnumSetting<ParticleType> particleType = enm("Type", "Orbs: glowing shader orbs. Normal: vanilla totem particles with custom color.", ParticleType.Orbs);
    public final BooleanSetting self = bool("Self", "Your own pops.", true);
    public final BooleanSetting players = bool("Players", "Other players' pops.", true);
    public final BooleanSetting others = bool("Others", "Pops of any other entity.", false);

    private static PopParticles INSTANCE;

    /** Pop packets, from the network thread to the client thread. */
    private final Queue<ClientboundEntityEventPacket> popped = new ConcurrentLinkedQueue<>();

    public PopParticles() {
        super("PopParticles", "Glowing orbs or custom colored totem particles where an entity pops a totem.",
                new Defaults(Mode.Fountain, new Color(255, 215, 80), new Color(90, 255, 130), 40, 40));
        listen(PacketEvent.Receive.class, this::onReceive);
        INSTANCE = this;
    }

    /** Whether vanilla's totem particles stay off, so they do not cover the orbs. */
    public static boolean hidesVanilla() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.particleType.get() == ParticleType.Orbs;
    }

    public static boolean isNormalActive() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.particleType.get() == ParticleType.Normal;
    }

    public static float[] getNormalColor() {
        if (INSTANCE == null) return new float[]{1.0f, 1.0f, 1.0f};
        Color c = INSTANCE.color.get();
        return new float[]{c.getRed() / 255.0f, c.getGreen() / 255.0f, c.getBlue() / 255.0f};
    }

    /** Network thread: only queues the pop; onTick spawns the orbs. */
    private void onReceive(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundEntityEventPacket packet && packet.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) {
            popped.add(packet);
        }
    }

    @Override
    public void onTick() {
        ClientLevel level = MC.level;
        if (level != null && MC.player != null) {
            for (ClientboundEntityEventPacket packet; (packet = popped.poll()) != null; ) {
                Entity entity = packet.getEntity(level);
                if (entity != null && wanted(entity)) {
                    if (particleType.get() == ParticleType.Orbs) {
                        spawn(entity);
                    }
                }
            }
        } else {
            popped.clear();
        }
        super.onTick();
    }

    @Override
    public void onDisable() {
        popped.clear();
        super.onDisable();
    }

    private boolean wanted(Entity entity) {
        if (entity == MC.player) return self.get();
        if (entity instanceof Player) return players.get();
        return others.get();
    }
}
