package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec2;

/** Movement helpers shared by the Movement modules. Client thread, except noteSetback. */
public final class MoveUtil {
    /** When the server last moved the player (ClientboundPlayerPositionPacket). */
    private static volatile long lastSetback;

    private MoveUtil() {}

    /** MixinClientPacketListener: the server just set the player's position. */
    public static void noteSetback() {
        lastSetback = System.currentTimeMillis();
    }

    /** Milliseconds since the server last set the player's position. */
    public static long sinceSetback() {
        return System.currentTimeMillis() - lastSetback;
    }

    /** A movement key is held. */
    public static boolean moving(LocalPlayer player) {
        Vec2 input = player.input.getMoveVector();
        return input.x != 0f || input.y != 0f;
    }

    /** The horizontal motion {x, z} for the keys held and the player's yaw, {@code speed} long; zero without keys. */
    public static double[] strafe(LocalPlayer player, double speed) {
        Vec2 input = player.input.getMoveVector();
        return SpeedMath.direction(input.y, input.x, player.getYRot(), speed);
    }

    /** {@code speed} with Speed's bonus and, with {@code slowness}, Slowness' malus. */
    public static double potionSpeed(LocalPlayer player, double speed, boolean slowness) {
        return SpeedMath.potionSpeed(speed, amplifier(player, MobEffects.SPEED), slowness ? amplifier(player, MobEffects.SLOWNESS) : -1);
    }

    /** NCP's sprint speed with the potions. */
    public static double baseSpeed(LocalPlayer player, boolean slowness) {
        return potionSpeed(player, SpeedMath.BASE_SPEED, slowness);
    }

    /** What Jump Boost adds to a jump. */
    public static double jumpBoost(LocalPlayer player) {
        int amplifier = amplifier(player, MobEffects.JUMP_BOOST);
        return amplifier < 0 ? 0 : 0.1 * (amplifier + 1);
    }

    /** From {@code min} up to {@code max} over {@code seconds} since {@code startMs}. */
    public static double accelerated(double max, double min, double seconds, long startMs) {
        if (min >= max) return max;
        double share = Math.clamp((System.currentTimeMillis() - startMs) / (seconds * 1000.0), 0.0, 1.0);
        return Math.min(min + (max - min) * share, max);
    }

    public static int amplifier(LocalPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance instance = player.getEffect(effect);
        return instance == null ? -1 : instance.getAmplifier();
    }
}
