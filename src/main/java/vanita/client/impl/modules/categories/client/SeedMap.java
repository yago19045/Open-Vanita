package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;

/** Settings of the SeedMap page (the arrow on the left of the ClickGUI). The page works with the module off. */
@AutoService(Module.class)
public class SeedMap extends Module {

    public static SeedMap INSTANCE;

    public final BooleanSetting relief = bool("Relief", "Shades the map by height (approximate)", true);
    public final BooleanSetting slime = bool("Slime Chunks", "Green squares where slimes spawn, when zoomed in", false);
    public final BooleanSetting grid = bool("Grid", "Chunk and region lines", true);
    public final BooleanSetting waypoints = bool("Waypoints", "This server's waypoints as pins on the map", true);
    public final NumberSetting iconSize = num("Icon Size", "Size of the structure icons", 8, 20, 12, 1);
    public final NumberSetting opacity = num("Map Opacity", "How opaque the map is", 0.3, 1.0, 0.9, 0.05);

    public SeedMap() {
        super("SeedMap", "Settings of the SeedMap page, the arrow on the left of the ClickGUI", Category.CLIENT);
        INSTANCE = this;
    }
}
