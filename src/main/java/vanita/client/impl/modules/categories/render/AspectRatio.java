package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;

@AutoService(Module.class)
public class AspectRatio extends Module {
    public static AspectRatio INSTANCE;

    public enum Mode {
        Custom("Custom"),
        FourByThree("4:3"),
        SixteenByNine("16:9"),
        SixteenByTen("16:10"),
        OneByOne("1:1"),
        FiveByFour("5:4"),
        TwentyOneByNine("21:9");

        private final String name;

        Mode(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public final EnumSetting<Mode> mode = enm("Mode", "Aspect ratio preset or custom value", Mode.FourByThree);
    public final NumberSetting ratio = num("Ratio", "Custom aspect ratio value", () -> mode.get() == Mode.Custom, 0.1f, 3.0f, 1.33f, 0.01f, null, null);

    public AspectRatio() {
        super("AspectRatio", "Stretches or modifies camera aspect ratio", Category.RENDER);
        INSTANCE = this;
    }

    public float getRatio() {
        return switch (mode.get()) {
            case FourByThree -> 4.0f / 3.0f;
            case SixteenByNine -> 16.0f / 9.0f;
            case SixteenByTen -> 16.0f / 10.0f;
            case OneByOne -> 1.0f;
            case FiveByFour -> 5.0f / 4.0f;
            case TwentyOneByNine -> 21.0f / 9.0f;
            case Custom -> ratio.getFloat();
        };
    }
}

