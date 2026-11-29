package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Plays a sound when someone whispers to you. MixinChatComponent hands it every new chat line. */
@AutoService(Module.class)
public class PMSound extends Module {
    public static PMSound INSTANCE;

    /** How servers show a whisper to you; the first group is the sender. */
    private static final List<Pattern> INCOMING = List.of(
            Pattern.compile("^From (\\w{3,16}): (.*)"),
            Pattern.compile("^from (\\w{3,16}): (.*)"),
            Pattern.compile("^(\\w{3,16}) whispers: (.*)"),
            Pattern.compile("^(\\w{3,16}) -> me (.*)"),
            Pattern.compile("^(\\w{3,16}) whispers to you: (.*)"),
            Pattern.compile("^(\\w{3,16}) says: (.*)"),
            Pattern.compile("^(\\w{3,16}) пишет: (.*)"),
            Pattern.compile("^(\\w{3,16}) -> (\\w{3,16}): (.*)"));

    public final SoundSetting type = register(new SoundSetting("Type", "The sound played on a private message", "OriginalSounds/message"));
    public final NumberSetting volume = num("Volume", "How loud the sound plays", 0, 100, 50, 1, null, null).withSuffix("%");

    public PMSound() {
        super("PMSound", "Plays a sound whenever you get a private message", Category.MISC);
        INSTANCE = this;
    }

    /** Whether {@code text} is a whisper someone sent you, not one you sent. */
    public static boolean isIncomingWhisper(String text) {
        if (text.toLowerCase(Locale.ROOT).startsWith(MC.getUser().getName().toLowerCase(Locale.ROOT))) return false;
        if (text.contains(" шепчет: ") || text.contains(" шепчет тебе: ")) return true;
        for (Pattern p : INCOMING) {
            if (p.matcher(text).find()) return true;
        }
        return false;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    public static void onMessage(String text) {
        if (!on() || !isIncomingWhisper(text)) return;
        ClientSound s = INSTANCE.type.getSound();
        if (s != null) SoundPlayer.play(s, INSTANCE.volume.getFloat() / 100f, false);
    }
}
