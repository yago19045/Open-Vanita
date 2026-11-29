package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import vanita.client.impl.event.events.InputEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's SafeWalk: you stop at block edges as if sneaking (MixinPlayer). Sneak instead really sneaks over air, and
 * for Delay after.
 */
@AutoService(Module.class)
public class SafeWalk extends Module {
    public final BooleanSetting sneak = bool("Sneak", "Sneaks at edges instead", false);
    public final NumberSetting delay = num("Delay", "How long it keeps sneaking after", 0, 1000, 0, 10, null, null).withSuffix("ms").in(sneak);

    private long lastAir;

    public SafeWalk() {
        super("SafeWalk", "Helps not to fall from blocks", Category.MOVEMENT);
        listen(InputEvent.class, e -> {
            if (sneak.get() && System.currentTimeMillis() - lastAir < delay.getInt() + 1) e.shift(true);
        });
    }

    /** MixinPlayer: the local player stops at edges. */
    public static boolean clipsAtEdges() {
        SafeWalk module = Manager.MODULE.get(SafeWalk.class);
        LocalPlayer player = MC.player;
        if (module == null || !module.isEnabled() || module.sneak.get() || player == null) return false;
        return !player.isSwimming() && !player.isInWater() && !player.isInLava();
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (!sneak.get() || player == null || MC.level == null) return;
        BlockPos below = BlockPos.containing(player.position()).below();
        BlockState state = MC.level.getBlockState(below);
        if (state.isAir() || state.getCollisionShape(MC.level, below).isEmpty()) lastAir = System.currentTimeMillis();
    }
}
