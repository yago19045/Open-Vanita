package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.player.SpeedMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Full speed from the first tick and a dead stop on release: the player's own move (MixinLocalPlayer) is set to
 * NCP's base speed, potions included, in the direction of the keys. Steps aside while Speed is on.
 */
@AutoService(Module.class)
public class Accelerate extends Module {

    public static Accelerate INSTANCE;

    public final BooleanSetting air = bool("Air", "Also while off the ground", true);
    public final BooleanSetting speedInWater = bool("SpeedInWater", "Also in water and lava", false);

    public Accelerate() {
        super("Accelerate", "Instant acceleration and stop", Category.MOVEMENT);
        INSTANCE = this;
    }

    /** MixinLocalPlayer, the player's own move: the movement to use instead. */
    public static Vec3 move(Vec3 movement) {
        Accelerate module = INSTANCE;
        if (module == null || !module.isEnabled()) return movement;
        Speed speed = Speed.INSTANCE;
        if (speed != null && speed.isEnabled()) return movement;
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return movement;
        return module.accelerate(player, movement);
    }

    private Vec3 accelerate(LocalPlayer player, Vec3 movement) {
        if (player.fallDistance >= 5.0 || player.isCrouching() || player.onClimbable()
                || MC.level.getBlockState(player.blockPosition()).is(Blocks.COBWEB)
                || player.getAbilities().flying || player.isFallFlying() || player.isPassenger()) {
            return movement;
        }
        if (!player.onGround() && !air.get()) return movement;
        if ((player.isInWater() || player.isInLava()) && !speedInWater.get()) return movement;

        Vec2 input = player.input.getMoveVector();
        double speed = SpeedMath.potionSpeed(SpeedMath.BASE_SPEED, amplifier(player.getEffect(MobEffects.SPEED)),
                amplifier(player.getEffect(MobEffects.SLOWNESS)));
        double[] v = SpeedMath.direction(input.y, input.x, player.getYRot(), speed);
        return new Vec3(v[0], movement.y, v[1]);
    }

    private static int amplifier(MobEffectInstance instance) {
        return instance == null ? -1 : instance.getAmplifier();
    }
}
