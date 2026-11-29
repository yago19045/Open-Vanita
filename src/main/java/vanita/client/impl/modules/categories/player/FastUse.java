package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import vanita.client.impl.event.events.TickPostEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.mixin.MinecraftAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's FastPlace: the right-click wait (4 ticks in vanilla) drops to Delay for the items picked. AutoPlace clicks
 * by itself each time the wait is over, unless you hold food.
 */
@AutoService(Module.class)
public class FastUse extends Module {
    public final NumberSetting delay = num("Delay", "Ticks between right clicks", 0, 4, 2, 1);
    public final BooleanSetting exp = bool("Exp", "Experience bottles", true);
    public final BooleanSetting rockets = bool("Rockets", "Firework rockets", false);
    public final BooleanSetting blocks = bool("Blocks", "Every block", false);
    public final BooleanSetting enderChests = bool("EnderChests", "Ender chests", true);
    public final BooleanSetting all = bool("All", "Every item", false);
    public final BooleanSetting autoPlace = bool("AutoPlace", "Right clicks by itself when the wait is over", false);

    public FastUse() {
        super("FastUse", "Removes the right-click delay for some items", Category.PLAYER);
        listen(TickPostEvent.class, e -> onTickPost());
    }

    /** Reach LiquidPlace: the wait after its place. */
    public static int placeDelay() {
        FastUse module = Manager.MODULE.get(FastUse.class);
        return module != null && module.isEnabled() && (module.all.get() || module.blocks.get()) ? module.delay.getInt() : 4;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        Item item = player.getMainHandItem().getItem();
        boolean fast = all.get() || (item instanceof ExperienceBottleItem && exp.get()) || (item instanceof FireworkRocketItem && rockets.get())
                || (item instanceof BlockItem && blocks.get()) || (item == Items.ENDER_CHEST && enderChests.get());
        if (!fast) return;
        MinecraftAccessor accessor = (MinecraftAccessor) MC;
        accessor.vanita$setRightClickDelay(Math.min(accessor.vanita$rightClickDelay(), delay.getInt()));
    }

    private void onTickPost() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gui.screen() != null || !autoPlace.get()) return;
        if (player.getMainHandItem().has(DataComponents.FOOD) || player.isUsingItem()) return;
        if (((MinecraftAccessor) MC).vanita$rightClickDelay() == 0) ((MinecraftAccessor) MC).vanita$startUseItem();
    }
}
