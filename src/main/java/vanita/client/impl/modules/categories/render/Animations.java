package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;

/**
 * Player and end crystal animation tweaks. Every value is a multiplier on vanilla, so 1.0 is
 * vanilla. The hooks live in the mixins (MixinAvatarRenderer, MixinHumanoidModel,
 * MixinEndCrystalModel, MixinEndCrystalRenderer); they ask the static getters here.
 */
@AutoService(Module.class)
public class Animations extends Module {
    public static Animations INSTANCE;

    public final BooleanSetting player = bool("Player", "Tweak every player's model", true);
    public final NumberSetting playerScale = num("Scale", "Player model size", 0.1f, 3.0f, 1.0f, 0.05f).withSuffix("x").in(player);
    public final BooleanSetting playerStatic = bool("Static", "No limb, swing, idle or head animation", false).in(player);
    public final BooleanSetting crystal = bool("Crystal", "Tweak end crystals", true);
    public final NumberSetting crystalSpeed = num("Speed", "Rotation speed; 0 stops it", 0.0f, 10.0f, 1.0f, 0.1f).withSuffix("x").in(crystal);
    public final NumberSetting crystalScale = num("Scale", "Crystal size", 0.1f, 3.0f, 1.0f, 0.05f).withSuffix("x").in(crystal);
    public final NumberSetting crystalBounce = num("Bounce", "Bounce height; 0 keeps it still", 0.0f, 3.0f, 1.0f, 0.1f).withSuffix("x").in(crystal);

    public Animations() {
        super("Animations", "Player scale and pose, crystal spin, size and bounce", Category.RENDER);
        INSTANCE = this;
    }

    public static float playerScale() {
        Animations module = INSTANCE;
        return module == null ? 1f : factor(module.isEnabled(), module.player, module.playerScale);
    }

    public static boolean playerStatic() {
        Animations module = INSTANCE;
        return module != null && module.isEnabled() && module.player.get() && module.playerStatic.get();
    }

    public static float crystalSpeed() {
        Animations module = INSTANCE;
        return module == null ? 1f : factor(module.isEnabled(), module.crystal, module.crystalSpeed);
    }

    public static float crystalScale() {
        Animations module = INSTANCE;
        return module == null ? 1f : factor(module.isEnabled(), module.crystal, module.crystalScale);
    }

    public static float crystalBounce() {
        Animations module = INSTANCE;
        return module == null ? 1f : factor(module.isEnabled(), module.crystal, module.crystalBounce);
    }

    /**
     * EndCrystalModel's lift, getY(age) * 16, swings between -22.4 (s = 0 in getY) and -9.6, and a
     * higher value is higher in the world. Scaling the lift itself would lift the crystal at 0 and
     * sink it into its block above 1, so only the swing above the lowest point is scaled: 0 rests
     * the crystal where vanilla's bounce bottoms out, and any factor only bounces it upwards.
     */
    public static final float CRYSTAL_LOWEST_LIFT = -1.4f * 16f;

    public static float crystalLift(float lift, float factor) {
        return CRYSTAL_LOWEST_LIFT + (lift - CRYSTAL_LOWEST_LIFT) * factor;
    }

    /** The setting's multiplier while the module and its group are on, otherwise vanilla's 1. */
    static float factor(boolean enabled, BooleanSetting group, NumberSetting value) {
        return enabled && group.get() ? value.getFloat() : 1f;
    }
}
