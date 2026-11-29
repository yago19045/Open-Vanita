package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.GameTimer;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Step extends Module {

    public enum Mode { Vanilla, Normal, NCP }

    public static Step INSTANCE;

    public final EnumSetting<Mode> mode = enm("Mode", Mode.Normal);
    public final NumberSetting height = num("Height", 0.0f, 4.0f, 2.0f);
    public final BooleanSetting safeHole = bool("SafeHole", "Pauses step when inside a 1x1 hole during PvP", true);
    public final BooleanSetting useTimer = bool("UseTimer", this::isPacketStep, true);
    public final NumberSetting timerSpeed = num("TimerSpeed", 0.05f, 1.0f, 0.45f, () -> isPacketStep() && useTimer.get());

    private static final double DEFAULT_STEP = 0.6D;
    private boolean usingTimer;

    public Step() {
        super("Step", "Step up blocks smoothly without jumping", Category.MOVEMENT);
        INSTANCE = this;
        listen(DisconnectEvent.class, e -> resetTimer());
    }

    @Override
    public void onTick() {
        if (usingTimer) {
            resetTimer();
        }
    }

    @Override
    public void onDisable() {
        resetTimer();
    }

    private void resetTimer() {
        if (usingTimer) {
            GameTimer.reset();
            usingTimer = false;
        }
    }

    public boolean isPacketStep() {
        return mode.get() == Mode.Normal || mode.get() == Mode.NCP;
    }

    public boolean isNCP() {
        return mode.get() == Mode.NCP;
    }

    public boolean canStep() {
        if (!isEnabled() || MC.player == null || MC.level == null) return false;
        if (HoleSnap.pausesStep()) return false;
        LocalPlayer player = MC.player;
        if (!player.onGround() || player.fallDistance > 0.1f) return false;
        if (player.isInWater() || player.isInLava() || player.isFallFlying()) return false;
        if (player.isPassenger() || player.onClimbable() || player.isCrouching()) return false;

        if (safeHole.get()) {
            net.minecraft.core.BlockPos pos = player.blockPosition();
            net.minecraft.world.level.block.state.BlockState north = MC.level.getBlockState(pos.north());
            net.minecraft.world.level.block.state.BlockState south = MC.level.getBlockState(pos.south());
            net.minecraft.world.level.block.state.BlockState east = MC.level.getBlockState(pos.east());
            net.minecraft.world.level.block.state.BlockState west = MC.level.getBlockState(pos.west());
            if (!north.isAir() && !south.isAir() && !east.isAir() && !west.isAir()) {
                return false; // Safely protect player inside hole!
            }
        }

        return true;
    }

    public float getStepHeightValue() {
        return height.getFloat();
    }

    public void onStepCollision(LocalPlayer player, double steppedHeight) {
        if (steppedHeight <= DEFAULT_STEP || !isPacketStep()) return;
        if (steppedHeight > height.getFloat() + 0.1D) return;

        double[] offsets = getOffsets(steppedHeight);
        if (offsets == null || offsets.length == 0) return;

        double x = player.getX();
        double baseY = player.getY();
        double z = player.getZ();

        for (double offset : offsets) {
            player.connection.send(new ServerboundMovePlayerPacket.Pos(
                    x,
                    baseY + offset,
                    z,
                    false,
                    player.horizontalCollision
            ));
        }

        if (useTimer.get() && !player.isInWater()) {
            GameTimer.set(timerSpeed.getFloat());
            usingTimer = true;
        }
    }

    public double[] getOffsets(double steppedHeight) {
        if (mode.get() == Mode.Normal) {
            // Modern smooth packet step curves (Mio / Meteor clean values)
            if (steppedHeight <= 1.0D) {
                return new double[]{0.41999998688698D * steppedHeight, 0.7531999805212D * steppedHeight};
            } else if (steppedHeight <= 1.5D) {
                return new double[]{0.42D, 0.75D, 1.0D, 1.16D, 1.23D, 1.2D};
            } else if (steppedHeight <= 2.0D) {
                return new double[]{0.42D, 0.78D, 0.63D, 0.51D, 0.9D, 1.21D, 1.45D, 1.43D};
            } else {
                return new double[]{0.425D, 0.821D, 0.699D, 0.599D, 1.022D, 1.372D, 1.652D, 1.869D, 2.019D};
            }
        }

        // Legacy NCP fallback
        if (steppedHeight <= 1.0D) {
            return new double[]{0.42D * steppedHeight, 0.7532D * steppedHeight};
        } else if (steppedHeight <= 1.5D) {
            return new double[]{0.42D, 0.75D, 1.0D, 1.16D, 1.23D, 1.2D};
        } else if (steppedHeight <= 2.0D) {
            return new double[]{0.42D, 0.78D, 0.63D, 0.51D, 0.9D, 1.21D, 1.45D, 1.43D};
        } else {
            return new double[]{0.425D, 0.821D, 0.699D, 0.599D, 1.022D, 1.372D, 1.652D, 1.869D, 2.019D, 1.907D};
        }
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
