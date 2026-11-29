package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import vanita.client.impl.event.events.InputEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's AutoWalk: holds forward for you (and jump, with AutoJump). StuckNotify tells you when you stop moving. */
@AutoService(Module.class)
public class AutoWalk extends Module {
    public final BooleanSetting autoJump = bool("AutoJump", "Also holds jump", false);
    public final BooleanSetting stuckNotify = bool("StuckNotify", "Tells you when you get stuck", false);
    public final SoundSetting sound = register(new SoundSetting("Sound", "The sound", "OriginalSounds/playerping")).in(stuckNotify);
    public final NumberSetting volume = num("Volume", "How loud", 0, 100, 100, 1, null, null).withSuffix("%").in(stuckNotify);

    /** Already stuck: told once until you move again. */
    private boolean stuck = true;

    public AutoWalk() {
        super("AutoWalk", "Lets your forward key rest", Category.MOVEMENT);
        listen(InputEvent.class, e -> {
            e.forward(true);
            if (autoJump.get()) e.jump(true);
        });
    }

    @Override
    public void onEnable() {
        stuck = true;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        if (Math.hypot(player.getX() - player.xOld, player.getZ() - player.zOld) != 0) {
            stuck = false;
            return;
        }
        if (!stuck && stuckNotify.get()) {
            ChatUtil.sendError("You are stuck!");
            ClientSound s = sound.getSound();
            if (s != null) SoundPlayer.play(s, volume.getFloat() / 100f, false);
        }
        stuck = true;
    }
}
