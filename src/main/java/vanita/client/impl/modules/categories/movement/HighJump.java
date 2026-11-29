package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.MoveUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's HighJump: your jump strength attribute, Strength instead of 0.42. Without InMovement, only standing still. */
@AutoService(Module.class)
public class HighJump extends Module {
    private static final double VANILLA = 0.42;

    public final NumberSetting strength = num("Strength", "Jump strength", 0, 5, 1, 0.05, null, null);
    public final BooleanSetting inMovement = bool("InMovement", "Also while moving", true);

    public HighJump() {
        super("HighJump", "Makes you jump higher", Category.MOVEMENT);
    }

    @Override
    public void onDisable() {
        setStrength(VANILLA);
    }

    @Override
    public void onTick() {
        if (MC.player == null) return;
        setStrength(!inMovement.get() && MoveUtil.moving(MC.player) ? VANILLA : strength.getDouble());
    }

    private static void setStrength(double value) {
        if (MC.player == null) return;
        AttributeInstance attribute = MC.player.getAttribute(Attributes.JUMP_STRENGTH);
        if (attribute != null) attribute.setBaseValue(value);
    }
}
