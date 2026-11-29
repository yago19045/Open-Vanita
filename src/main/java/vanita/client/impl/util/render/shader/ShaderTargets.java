package vanita.client.impl.util.render.shader;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

/** Maps an entity to its Shader target; the first matching rule wins. */
public final class ShaderTargets {

    private ShaderTargets() {}

    /** @return the target, or null for entities the Shader never draws, the local player included */
    public static ShaderTarget classify(Entity entity) {
        if (entity instanceof LocalPlayer) return null;
        if (entity instanceof Player) return ShaderTarget.PLAYER;
        if (entity instanceof EndCrystal) return ShaderTarget.CRYSTAL;
        if (entity instanceof ItemEntity) return ShaderTarget.ITEM;
        if (entity instanceof ExperienceOrb) return ShaderTarget.EXP;
        if (entity instanceof ThrownEnderpearl) return ShaderTarget.PEARL;
        if (entity instanceof AbstractMinecart) return ShaderTarget.MINECART;
        if (entity instanceof Enemy) return ShaderTarget.HOSTILE;
        if (entity instanceof Mob) return ShaderTarget.ANIMAL;
        return null;
    }
}
