package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.world.InteractionHand;
import vanita.client.impl.gui.viewmodel.ViewModelEditorScreen;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ActionSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's ViewModel: moves, scales and turns the first-person items (and optionally the arm), plus the small hand
 * tweaks under Misc. Adjust opens an editor that drags the hands with the mouse. The hooks live in
 * MixinItemInHandRenderer (FirstPersonHandsAndItemsRenderer) and MixinCamera (the hand FOV).
 */
@AutoService(Module.class)
public class ViewModel extends Module {
    public static ViewModel INSTANCE;

    /** Full sky and block light, as packed light coords. */
    public static final int FULL_BRIGHT = 15728880;

    public final ActionSetting adjust = action("Adjust", "Opens the editor: drag the hands with the mouse", this::openEditor);
    public final BooleanSetting instantSwap = bool("InstantSwap", "No lowering animation when the held item changes (not for a shield)", false);
    public final BooleanSetting eating = bool("Eating", "Keeps the offsets while eating or drinking; off puts the item back in the vanilla spot", true);
    public final BooleanSetting lighter = bool("Lighter", "Draws the hands and items at full brightness", false);

    public final GroupSetting mainHand = group("MainHand");
    public final BooleanSetting arm = bool("Arm", "Moves and scales the empty arm with the main hand values", false).in(mainHand);
    public final NumberSetting mainX = num("MainX", "Sideways offset", -1.0f, 1.0f, 0.0f, 0.01f).in(mainHand);
    public final NumberSetting mainY = num("MainY", "Vertical offset", -1.0f, 1.0f, 0.0f, 0.01f).in(mainHand);
    public final NumberSetting mainZ = num("MainZ", "Depth offset", -1.0f, 1.0f, 0.0f, 0.01f).in(mainHand);
    public final NumberSetting mainScaleX = num("MainScaleX", "Width", 0.0f, 2.0f, 1.0f, 0.01f).in(mainHand);
    public final NumberSetting mainScaleY = num("MainScaleY", "Height", 0.0f, 2.0f, 1.0f, 0.01f).in(mainHand);
    public final NumberSetting mainScaleZ = num("MainScaleZ", "Depth", 0.0f, 2.0f, 1.0f, 0.01f).in(mainHand);
    public final NumberSetting mainRotateX = num("MainRotateX", "Pitch", 0.0f, 360.0f, 0.0f, 1.0f).withSuffix("°").in(mainHand);
    public final NumberSetting mainRotateY = num("MainRotateY", "Yaw", 0.0f, 360.0f, 0.0f, 1.0f).withSuffix("°").in(mainHand);
    public final NumberSetting mainRotateZ = num("MainRotateZ", "Roll", 0.0f, 360.0f, 0.0f, 1.0f).withSuffix("°").in(mainHand);

    public final GroupSetting offHand = group("OffHand");
    public final NumberSetting offX = num("OffX", "Sideways offset", -1.0f, 1.0f, 0.0f, 0.01f).in(offHand);
    public final NumberSetting offY = num("OffY", "Vertical offset", -1.0f, 1.0f, 0.0f, 0.01f).in(offHand);
    public final NumberSetting offZ = num("OffZ", "Depth offset", -1.0f, 1.0f, 0.0f, 0.01f).in(offHand);
    public final NumberSetting offScaleX = num("OffScaleX", "Width", 0.0f, 2.0f, 1.0f, 0.01f).in(offHand);
    public final NumberSetting offScaleY = num("OffScaleY", "Height", 0.0f, 2.0f, 1.0f, 0.01f).in(offHand);
    public final NumberSetting offScaleZ = num("OffScaleZ", "Depth", 0.0f, 2.0f, 1.0f, 0.01f).in(offHand);
    public final NumberSetting offRotateX = num("OffRotateX", "Pitch", 0.0f, 360.0f, 0.0f, 1.0f).withSuffix("°").in(offHand);
    public final NumberSetting offRotateY = num("OffRotateY", "Yaw", 0.0f, 360.0f, 0.0f, 1.0f).withSuffix("°").in(offHand);
    public final NumberSetting offRotateZ = num("OffRotateZ", "Roll", 0.0f, 360.0f, 0.0f, 1.0f).withSuffix("°").in(offHand);

    public final GroupSetting misc = group("Misc");
    public final NumberSetting eatMultiplier = num("EatMultiplier", "How much the item bobs while eating; 0 keeps it still", 0.0f, 1.0f, 1.0f, 0.05f).in(misc);
    public final BooleanSetting noSway = bool("NoSway", "The hands no longer lag behind when you turn", false).in(misc);
    public final BooleanSetting noTridentAnim = bool("NoTridentAnim", "No spin pose while riptiding", false).in(misc);
    public final BooleanSetting swingProgress = bool("SwingProgress", "Holds the swing at a fixed point", false).in(misc);
    public final BooleanSetting swingStatic = bool("Static", "Ignores the real swing, so the hand stays at the amount", false).in(swingProgress);
    public final BooleanSetting swingMainHand = bool("SwingMainHand", "Applies to the main hand", false).in(swingProgress);
    public final NumberSetting swingMainAmount = num("SwingProgressAmount", "Swing point of the main hand", 0.0f, 1.0f, 1.0f, 0.05f).in(swingMainHand);
    public final BooleanSetting swingOffHand = bool("SwingOffHand", "Applies to the offhand", false).in(swingProgress);
    public final NumberSetting swingOffAmount = num("SwingProgressAmountOffHand", "Swing point of the offhand", 0.0f, 1.0f, 1.0f, 0.05f).in(swingOffHand);
    public final BooleanSetting viewModelFov = bool("ViewModelFov", "Own FOV for the hands", false).in(misc);
    public final NumberSetting fovAmount = num("FovAmount", "Hand FOV", 70, 180, 90).in(viewModelFov);

    public ViewModel() {
        super("ViewModel", "Moves, scales and turns your first-person hands", Category.RENDER);
        INSTANCE = this;
    }

    private void openEditor() {
        MC.gui.setScreen(new ViewModelEditorScreen(this, MC.gui.screen()));
    }

    public static ViewModel active() {
        ViewModel module = INSTANCE;
        return module != null && module.isEnabled() ? module : null;
    }

    public NumberSetting[] position(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? new NumberSetting[]{mainX, mainY, mainZ} : new NumberSetting[]{offX, offY, offZ};
    }

    public NumberSetting[] scale(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? new NumberSetting[]{mainScaleX, mainScaleY, mainScaleZ} : new NumberSetting[]{offScaleX, offScaleY, offScaleZ};
    }

    public NumberSetting[] rotation(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? new NumberSetting[]{mainRotateX, mainRotateY, mainRotateZ} : new NumberSetting[]{offRotateX, offRotateY, offRotateZ};
    }

    /** SwingProgress: the swing of {@code hand} held at least at its amount, from 0 when Static. */
    public float swing(InteractionHand hand, float progress) {
        if (!swingProgress.get()) return progress;
        if (MC.player != null && MC.player.getItemInHand(hand).is(net.minecraft.world.item.Items.END_CRYSTAL) && swingStatic.get()) {
            return progress;
        }
        if (hand == InteractionHand.MAIN_HAND && swingMainHand.get()) return swingOverride(progress, swingStatic.get(), swingMainAmount.getFloat());
        if (hand == InteractionHand.OFF_HAND && swingOffHand.get()) return swingOverride(progress, swingStatic.get(), swingOffAmount.getFloat());
        return progress;
    }

    static float swingOverride(float progress, boolean stuck, float amount) {
        return Math.max(stuck ? 0.0f : progress, amount);
    }

    /** Degrees kept in [0, 360), as the rotate sliders take them. */
    public static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0f;
        return wrapped < 0.0f ? wrapped + 360.0f : wrapped;
    }
}
