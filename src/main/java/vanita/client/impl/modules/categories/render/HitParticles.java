package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.util.combat.EntityIds;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Glowing orbs or custom particles where you hit an entity. */
@AutoService(Module.class)
public class HitParticles extends OrbParticles {

    public enum ParticleType { Orbs, Normal, Blood, Hearts, Firework, Lightning }

    public final EnumSetting<ParticleType> particleType = enm("Type", "Style of particles spawned on hit.", ParticleType.Orbs);
    public final BooleanSetting players = bool("Players", "Hits on players.", true);
    public final BooleanSetting monsters = bool("Monsters", "Hits on monsters.", true);
    public final BooleanSetting animals = bool("Animals", "Hits on animals.", false);
    public final BooleanSetting others = bool("Others", "Hits on any other entity.", false);

    public HitParticles() {
        super("HitParticles", "Particles where you hit an entity.",
                new Defaults(Mode.Burst, new Color(120, 190, 255), new Color(200, 110, 255), 16, 30));
        listen(PacketEvent.Send.class, this::onSend);
    }

    private void onSend(PacketEvent.Send event) {
        if (!EntityIds.isAttackPacket(event.packet())) return;
        ClientLevel level = MC.level;
        if (level == null || MC.player == null) return;
        Entity target = level.getEntity(((ServerboundAttackPacket) event.packet()).entityId());
        if (target != null && wanted(target)) {
            if (particleType.get() == ParticleType.Orbs) {
                spawn(target);
            } else {
                spawnCustomParticles(level, target);
            }
        }
    }

    private void spawnCustomParticles(ClientLevel level, Entity target) {
        SimpleParticleType type = switch (particleType.get()) {
            case Normal -> ParticleTypes.CRIT;
            case Blood -> ParticleTypes.DAMAGE_INDICATOR;
            case Hearts -> ParticleTypes.HEART;
            case Firework -> ParticleTypes.FIREWORK;
            case Lightning -> ParticleTypes.ELECTRIC_SPARK;
            default -> ParticleTypes.CRIT;
        };
        int count = amount.getInt();
        double cx = target.getX();
        double cy = target.getY() + target.getBbHeight() * 0.5;
        double cz = target.getZ();
        double spd = speed.getDouble() * 0.2;
        for (int i = 0; i < count; i++) {
            double rx = (random.nextFloat() - 0.5) * target.getBbWidth();
            double ry = (random.nextFloat() - 0.5) * target.getBbHeight() * 0.5;
            double rz = (random.nextFloat() - 0.5) * target.getBbWidth();
            double vx = (random.nextFloat() - 0.5) * spd;
            double vy = (random.nextFloat() * 0.5) * spd;
            double vz = (random.nextFloat() - 0.5) * spd;
            level.addParticle(type, cx + rx, cy + ry, cz + rz, vx, vy, vz);
        }
    }

    private boolean wanted(Entity target) {
        if (target instanceof Player) return players.get();
        if (target instanceof Monster) return monsters.get();
        if (target instanceof Animal) return animals.get();
        return others.get();
    }
}
