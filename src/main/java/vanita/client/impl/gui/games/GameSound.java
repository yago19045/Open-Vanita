package vanita.client.impl.gui.games;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The games' sounds, borrowed from Minecraft's own and played as UI sounds; the menu can switch them off. */
final class GameSound {

    static final String SETTING = "settings.sound";

    private static boolean on = true;

    private GameSound() {
    }

    static boolean on() {
        return on;
    }

    static void set(boolean value) {
        on = value;
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        if (!on || MC == null || MC.getSoundManager() == null) return;
        MC.getSoundManager().play(SimpleSoundInstance.forUI(sound, Math.max(0.5f, Math.min(2, pitch)), volume));
    }

    private static void play(Holder<SoundEvent> sound, float pitch, float volume) {
        play(sound.value(), pitch, volume);
    }

    /** A short note; {@code pitch} 0.5-2. */
    static void blip(float pitch) {
        play(SoundEvents.NOTE_BLOCK_PLING, pitch, 0.35f);
    }

    static void tick() {
        play(SoundEvents.NOTE_BLOCK_HAT, 1.4f, 0.3f);
    }

    static void click() {
        play(SoundEvents.UI_BUTTON_CLICK, 1.2f, 0.25f);
    }

    static void hit(float pitch) {
        play(SoundEvents.NOTE_BLOCK_XYLOPHONE, pitch, 0.4f);
    }

    static void bounce(float pitch) {
        play(SoundEvents.NOTE_BLOCK_BASEDRUM, pitch, 0.35f);
    }

    static void pickup() {
        play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.35f);
    }

    static void bonus() {
        play(SoundEvents.NOTE_BLOCK_BELL, 1.5f, 0.45f);
    }

    static void chime() {
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 0.6f);
    }

    static void shatter() {
        play(SoundEvents.AMETHYST_BLOCK_BREAK, 1.1f, 0.5f);
    }

    static void pop() {
        play(SoundEvents.FIREWORK_ROCKET_BLAST, 1.3f, 0.3f);
    }

    static void boom() {
        play(SoundEvents.GENERIC_EXPLODE, 1.2f, 0.25f);
    }

    static void lose() {
        play(SoundEvents.NOTE_BLOCK_BASS, 0.6f, 0.5f);
    }

    static void win() {
        play(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.4f);
    }

    static void place() {
        play(SoundEvents.WOODEN_BUTTON_CLICK_ON, 1.0f, 0.4f);
    }
}
