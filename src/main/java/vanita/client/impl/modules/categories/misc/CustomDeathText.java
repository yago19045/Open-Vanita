package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.network.chat.Component;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.StringSetting;

import java.util.concurrent.ThreadLocalRandom;

/** Mio's CustomDeathText: your own line, or a random insult, in place of the death message on the death screen. */
@AutoService(Module.class)
public class CustomDeathText extends Module {
    public enum Mode { Custom, Random }

    private static final String[] RANDOM = {
            "YOU USELESS SHITSTAIN", "GAME OVER MOTHERFUCKER! YOU SUCK!", "HOW THE HELL ARE YOU SO BAD AT THIS GAME?",
            "HOW DO YOU FUCK UP SO BADLY JESUS FUCKING CHRIST?", "YOU DIED! CONGRATS FUCKFACE",
            "OH MY GOD YOU SUCK! AUTO-UNINSTALLING", "HOLY FUCKING SHIT SERIOUSLY", "YOU DENSE FUCK"};

    public final EnumSetting<Mode> mode = enm("Mode", "Your own line or a random one", Mode.Custom);
    public final StringSetting message = str("Message", "The line", () -> mode.get() == Mode.Custom, "Uh oh.");

    public CustomDeathText() {
        super("CustomDeathText", "Shows your own message on the death screen", Category.MISC);
        drawn.set(false);
    }

    /** The death message to show, or null to keep the server's. */
    public static Component replacement() {
        CustomDeathText module = Manager.MODULE.get(CustomDeathText.class);
        if (module == null || !module.isEnabled()) return null;
        if (module.mode.get() == Mode.Random) return Component.literal(RANDOM[ThreadLocalRandom.current().nextInt(RANDOM.length)]);
        return Component.literal(module.message.get().trim());
    }
}
