package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;

@AutoService(Module.class)
public class ViewClip extends Module {

    public static ViewClip INSTANCE;

    public final NumberSetting range = num("Distance", "Third person camera distance.", 1, 10, 4);

    public ViewClip() {
        super("ViewClip", "Change player camera distance and disable collision", Category.RENDER);
        INSTANCE = this;
    }
}