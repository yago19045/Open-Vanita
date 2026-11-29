package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.world.Holes;

import java.util.Collections;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Covers you in obsidian (Mio's SelfTrap): AutoTrap with you as the target. */
@AutoService(Module.class)
public class SelfTrap extends AutoTrap {
    public final BooleanSetting complete = bool("Complete", "Turns off once the trap is finished", false).in(autoDisable);
    public final BooleanSetting onlyHole = bool("OnlyHole", "Only while you stand in a hole", false);
    public final BooleanSetting smart = bool("Smart", "Only with an enemy near", false);
    public final NumberSetting enemyRange = num("EnemyRange", "How near the enemy must be", 1.0, 6.0, 3.0, 0.5, null, null).withSuffix("m").in(smart);

    public SelfTrap() {
        super("SelfTrap", "Covers you with blocks", true);
        hide(range, antiStep, ignoreNakeds, logout);
        ownSettingsFirst();
        moveAfter(rubberBand, complete);
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        if (onlyHole.get() && !Holes.inHole(player.level(), player)) return Collections.emptyList();
        if (smart.get() && !enemyNear(player)) return Collections.emptyList();
        List<BlockPos> spots = super.positions(player);
        if (on(autoDisable) && complete.get() && target != null
                && spots.stream().noneMatch(pos -> player.level().getBlockState(pos).canBeReplaced())) {
            MC.execute(() -> {
                if (isEnabled()) disable("the trap is complete");
            });
        }
        return spots;
    }

    @Override
    protected Player target(LocalPlayer player) {
        return player;
    }

    private boolean enemyNear(LocalPlayer player) {
        for (Player other : MC.level.players()) {
            if (enemy(player, other) && player.distanceTo(other) <= enemyRange.getDouble()) return true;
        }
        return false;
    }
}
