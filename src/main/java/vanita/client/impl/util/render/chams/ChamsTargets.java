package vanita.client.impl.util.render.chams;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/** Maps an entity to its Chams target; the first matching rule wins. */
public final class ChamsTargets {

    private ChamsTargets() {}

    /** @return the target, or null for entities the Chams never draws */
    public static ChamsTarget classify(Entity entity) {
        if (entity instanceof LocalPlayer) return ChamsTarget.SELF;
        if (entity instanceof Player) return ChamsTarget.PLAYER;
        if (entity instanceof EndCrystal) return ChamsTarget.CRYSTAL;
        if (entity instanceof Enemy) return ChamsTarget.HOSTILE;
        if (entity instanceof Mob) return ChamsTarget.ANIMAL;
        return null;
    }
}
