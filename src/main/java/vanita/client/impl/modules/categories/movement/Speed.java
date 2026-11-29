package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.SpeedMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Faster movement. Vanilla and Strafe rewrite the player's own move (MixinLocalPlayer); Grim adds the entity
 * collision push to the motion before the move; the Strafe timer goes through GameTimer.
 */
@AutoService(Module.class)
public class Speed extends Module {

    public enum Mode { Vanilla, Strafe, StrafeStrict, Grim }

    public static Speed INSTANCE;

    /** NCP's low hop: a hair under the vanilla 0.42 jump. */
    private static final double HOP = 0.3999999463558197;
    /** Grim lets each living entity touching the player push it this much. */
    private static final double COLLISION_PUSH = 0.08;

    public final EnumSetting<Mode> mode = enm("Mode", "Speed method", Mode.Strafe);
    public final NumberSetting vanillaSpeed = num("VanillaSpeed", "Vanilla: speed", () -> mode.get() == Mode.Vanilla, 1, 50, 10, 0.5, null, null).withSuffix("b/s");
    public final BooleanSetting vanillaOnGround = bool("OnGround", "Vanilla: only on the ground", () -> mode.get() == Mode.Vanilla, false);
    public final BooleanSetting useTimer = bool("UseTimer", "Strafe: speeds up the game a little while strafing", this::strafe, false);
    public final BooleanSetting timerBypass = bool("Bypass", "Strafe: timer only in part of the cycle", () -> strafe() && useTimer.get(), true);
    public final NumberSetting threshold = num("Threshold", "Strafe: cycle tick where the timer starts", () -> strafe() && useTimer.get() && timerBypass.get(), 15, 30, 25, 1, null, null);
    public final NumberSetting timerMultiplier = num("TimerMultiplier", "Strafe: timer speed", () -> strafe() && useTimer.get(), 1.0f, 1.2f, 1.08f, 0.01f, null, null).withSuffix("x");
    public final BooleanSetting speedInWater = bool("SpeedInWater", "Strafe: also in water and lava", this::strafe, false);
    public final BooleanSetting autoJump = bool("AutoJump", "Grim: jumps while moving on the ground", () -> mode.get() == Mode.Grim, false);

    /** Horizontal distance moved last tick. */
    private double distance;
    private float lastForward;
    private int stage;
    /** The 50-tick cycle behind the speed cap and the timer window. */
    private int ticks;
    private boolean pressedJump;
    private boolean timerSet;
    /** Set on the network thread by a setback; the next tick restarts the cycle. */
    private volatile boolean lagback;

    public Speed() {
        super("Speed", "Makes you move faster than normal", Category.MOVEMENT);
        INSTANCE = this;
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public void onEnable() {
        restart();
        lagback = false;
    }

    @Override
    public void onDisable() {
        setTimer(1.0f);
        releaseJump();
    }

    /** Minecraft tick start, before the player moves: last tick's distance, the timer and the Grim push. */
    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) {
            setTimer(1.0f);
            return;
        }
        if (lagback) {
            lagback = false;
            restart();
            setTimer(1.0f);
            return;
        }
        Mode m = mode.get();
        if (m != Mode.Grim) releaseJump();
        switch (m) {
            case Strafe, StrafeStrict -> {
                distance = Math.hypot(player.getX() - player.xOld, player.getZ() - player.zOld);
                boolean timerOk = moving(player) && !player.isCrouching() && !player.isInWater() && !player.isInLava()
                        && player.fallDistance < 5.0;
                setTimer(useTimer.get() && timerOk && (ticks > threshold.getInt() || !timerBypass.get())
                        ? timerMultiplier.getFloat() : 1.0f);
            }
            case Grim -> {
                setTimer(1.0f);
                grim(player);
            }
            case Vanilla -> setTimer(1.0f);
        }
    }

    /** MixinLocalPlayer, the player's own move: the movement to use instead. */
    public static Vec3 move(Vec3 movement) {
        Speed module = INSTANCE;
        if (module == null || !module.isEnabled()) return movement;
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return movement;
        return switch (module.mode.get()) {
            case Vanilla -> module.vanilla(player, movement);
            case Strafe, StrafeStrict -> module.strafe(player, movement);
            case Grim -> movement;
        };
    }

    private void onReceive(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundPlayerPositionPacket) lagback = true;
    }

    private Vec3 vanilla(LocalPlayer player, Vec3 movement) {
        if (!moving(player) || player.getAbilities().flying || player.isFallFlying()) return movement;
        if (vanillaOnGround.get() && !player.onGround()) return movement;
        Vec2 input = player.input.getMoveVector();
        double[] v = SpeedMath.direction(input.y, input.x, player.getYRot(), vanillaSpeed.getDouble() / 20.0);
        return new Vec3(v[0], movement.y, v[1]);
    }

    /** hackware's NCP strafe: hop, brake to 0.66 the tick after, then decay by 1/159 until the next landing. */
    private Vec3 strafe(LocalPlayer player, Vec3 movement) {
        if (player.fallDistance >= 5.0 || player.isCrouching() || player.onClimbable()
                || MC.level.getBlockState(player.blockPosition()).is(Blocks.COBWEB)
                || player.getAbilities().flying || player.isFallFlying() || player.isPassenger()
                || ((player.isInWater() || player.isInLava()) && !speedInWater.get())) {
            return movement;
        }
        Vec2 input = player.input.getMoveVector();
        double base = potionSpeed(player, SpeedMath.BASE_SPEED);
        double speed = base * (input.y <= 0 && lastForward > 0 ? 0.66 : 1.0);
        double y = movement.y;

        if (stage == 1 && moving(player) && player.verticalCollision) {
            y = SpeedMath.jumpHeight(HOP, amplifier(player, MobEffects.JUMP_BOOST));
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, y, motion.z);
            speed *= 2.149;
            stage = 2;
        } else if (stage == 2) {
            speed = distance - 0.66 * (distance - base);
            stage = 3;
        } else {
            if (!MC.level.noCollision(player, player.getBoundingBox().move(0, player.getDeltaMovement().y, 0))
                    || player.verticalCollision) {
                stage = 1;
            }
            speed = distance - distance / 159.0;
        }

        speed = Math.max(speed, base);
        boolean strict = mode.get() == Mode.StrafeStrict || input.y < 1;
        double ncp = potionSpeed(player, strict ? 0.465 : 0.576);
        double bypass = potionSpeed(player, strict ? 0.44 : 0.57);
        speed = Math.min(speed, ticks > 25 ? ncp : bypass);
        if (ticks++ > 50) ticks = 0;

        double[] v = SpeedMath.direction(input.y, input.x, player.getYRot(), speed);
        lastForward = input.y;
        return new Vec3(v[0], y, v[1]);
    }

    /** Pushes forward by 0.08 per living entity (not armor stands) within a block of the player's box. */
    private void grim(LocalPlayer player) {
        if (autoJump.get() && moving(player) && player.onGround() && !pressedJump) {
            MC.options.keyJump.setDown(true);
            pressedJump = true;
        } else if (!autoJump.get() || !player.onGround()) {
            releaseJump();
        }
        if (!moving(player) || player.isPassenger() || player.isFallFlying()) return;

        int collisions = MC.level.getEntities(player, player.getBoundingBox().inflate(1.0),
                e -> e instanceof LivingEntity && !(e instanceof ArmorStand)).size();
        if (collisions == 0) return;
        Vec2 input = player.input.getMoveVector();
        double[] push = SpeedMath.direction(input.y, input.x, player.getYRot(), COLLISION_PUSH * collisions);
        player.setDeltaMovement(player.getDeltaMovement().add(push[0], 0, push[1]));
    }

    private void restart() {
        stage = 1;
        ticks = 0;
        distance = 0;
        lastForward = 0;
    }

    /** Only touches GameTimer while Speed owns it, so another module's timer is not reset every tick. */
    private void setTimer(float value) {
        if (value == 1.0f && !timerSet) return;
        GameTimer.set(value);
        timerSet = value != 1.0f;
    }

    private void releaseJump() {
        if (!pressedJump) return;
        MC.options.keyJump.setDown(false);
        pressedJump = false;
    }

    private static boolean moving(LocalPlayer player) {
        Vec2 input = player.input.getMoveVector();
        return input.x != 0f || input.y != 0f;
    }

    private static double potionSpeed(LocalPlayer player, double speed) {
        return SpeedMath.potionSpeed(speed, amplifier(player, MobEffects.SPEED), amplifier(player, MobEffects.SLOWNESS));
    }

    private static int amplifier(LocalPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance instance = player.getEffect(effect);
        return instance == null ? -1 : instance.getAmplifier();
    }

    private boolean strafe() {
        return mode.get() == Mode.Strafe || mode.get() == Mode.StrafeStrict;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
