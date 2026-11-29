package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.gui.sound.SoundPickerScreen;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.sound.SoundBank;
import vanita.client.impl.util.sound.SoundPlayer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Your own sounds for client and game events. The files live in {@code vanita/Sounds}, a folder per pack; this module
 * only says which sound plays when, and how loud. Click a Sound row to pick from the folder, right click to clear it.
 */
@AutoService(Module.class)
public class Sounds extends Module {
    public static Sounds INSTANCE;

    /** What can play; each has its own sound and volume. */
    public enum Event {
        ENABLE, DISABLE, BIND, HOVER, EXPAND, GUI_OPEN, GUI_CLOSE,
        HIT, HURT, TOTEM_POP, ARMOR_BREAK, KILL
    }

    /** A crystal explosion hurts players up to 12 blocks from it. */
    private static final double CRYSTAL_REACH = 12.0;

    public final BooleanSetting overlay = bool("Overlay", "Cuts the sound that is playing instead of letting sounds play on top of each other", true);

    // ---- Interface ----

    public final GroupSetting enableGroup = group("Enable");
    public final SoundSetting enableSound = sound("Played when a module is turned on from the GUI", "OriginalSounds/enable").in(enableGroup);
    public final NumberSetting enableVolume = volume(100).in(enableGroup);

    public final GroupSetting disableGroup = group("Disable");
    public final SoundSetting disableSound = sound("Played when a module is turned off from the GUI", "OriginalSounds/disable").in(disableGroup);
    public final NumberSetting disableVolume = volume(100).in(disableGroup);

    public final GroupSetting bindGroup = group("Bind");
    public final SoundSetting bindSound = sound("Played when a keybind toggles a module, outside the GUI", "OriginalSounds/CHECK").in(bindGroup);
    public final NumberSetting bindVolume = volume(100).in(bindGroup);

    public final GroupSetting hoverGroup = group("Hover");
    public final SoundSetting hoverSound = sound("Played when the cursor enters a module", "gamecube/hover").in(hoverGroup);
    public final NumberSetting hoverVolume = volume(60).in(hoverGroup);

    public final GroupSetting expandGroup = group("Expand");
    public final SoundSetting expandSound = sound("Played when a module's settings are opened or closed", "gamecube/rclick").in(expandGroup);
    public final NumberSetting expandVolume = volume(100).in(expandGroup);

    public final GroupSetting guiOpenGroup = group("GuiOpen");
    public final SoundSetting guiOpenSound = sound("Played when the GUI opens", "OriginalSounds/SH2_Menu_Open").in(guiOpenGroup);
    public final NumberSetting guiOpenVolume = volume(100).in(guiOpenGroup);

    public final GroupSetting guiCloseGroup = group("GuiClose");
    public final SoundSetting guiCloseSound = sound("Played when the GUI closes", "OriginalSounds/SH2_Menu_Back").in(guiCloseGroup);
    public final NumberSetting guiCloseVolume = volume(100).in(guiCloseGroup);

    // ---- Combat ----

    public final GroupSetting hitGroup = group("Hit");
    public final SoundSetting hitSound = sound("Played when you hit a player, KillAura included", "OriginalSounds/skeet").in(hitGroup);
    public final NumberSetting hitVolume = volume(100).in(hitGroup);

    public final GroupSetting hurtGroup = group("Hurt");
    public final SoundSetting hurtSound = sound("Played when you take damage", "").in(hurtGroup);
    public final NumberSetting hurtVolume = volume(100).in(hurtGroup);

    public final GroupSetting popGroup = group("TotemPop");
    public final SoundSetting popSound = sound("Played when a player pops a totem", "OriginalSounds/neverlose").in(popGroup);
    public final NumberSetting popVolume = volume(100).in(popGroup);
    public final BooleanSetting popSelf = bool("Self", "Also plays when the totem that popped is yours", true).in(popGroup);

    public final GroupSetting armorGroup = group("ArmorBreak");
    public final SoundSetting armorSound = sound("Played when a piece of your armor breaks", "OriginalSounds/explode2").in(armorGroup);
    public final NumberSetting armorVolume = volume(100).in(armorGroup);

    public final GroupSetting killGroup = group("Kill");
    public final SoundSetting killSound = sound("Played when a player you hit, or caught with a crystal you broke, dies", "OriginalSounds/GW2_Killpop").in(killGroup);
    public final NumberSetting killVolume = volume(100).in(killGroup);
    public final NumberSetting killWindow = num("Window", "Seconds after your last hit or crystal that a death still counts as your kill", 1, 30, 5, 1, null, null).withSuffix("s").in(killGroup);

    // ---- Killstreak ----

    public final GroupSetting streakGroup = group("Killstreak");
    public final NumberSetting streakReset = num("Reset", "Seconds without a kill that end the streak", 1, 120, 12, 1, null, null).withSuffix("s").in(streakGroup);
    public final SoundSetting streak2Sound = streak("x2", "second", "killstreaks/doublekill_2/doublekill");
    public final NumberSetting streak2Volume = streakVolume("x2");
    public final SoundSetting streak3Sound = streak("x3", "third", "killstreaks/triplekill_3/triplekill");
    public final NumberSetting streak3Volume = streakVolume("x3");
    public final SoundSetting streak4Sound = streak("x4", "fourth", "killstreaks/dominating_4/dominating");
    public final NumberSetting streak4Volume = streakVolume("x4");
    public final SoundSetting streak5Sound = streak("x5", "fifth", "killstreaks/megakill_5/megakill");
    public final NumberSetting streak5Volume = streakVolume("x5");
    public final SoundSetting streak6Sound = streak("x6", "sixth", "killstreaks/unstoppable_6/unstoppable");
    public final NumberSetting streak6Volume = streakVolume("x6");
    public final SoundSetting streak7Sound = streak("x7", "seventh", "killstreaks/wickedsick_7/wickedsick");
    public final NumberSetting streak7Volume = streakVolume("x7");
    public final SoundSetting streak8Sound = streak("x8+", "eighth and later", "killstreaks/monsterkill_8up/godlike");
    public final NumberSetting streak8Volume = streakVolume("x8+");

    // ---- Folder ----

    public final BooleanSetting browse = bool("Browse", "Turn on to open the sound picker and listen to what is in the folder", false);
    public final BooleanSetting reload = bool("Reload", "Turn on to read the vanita/Sounds folder again; it turns itself back off", false);

    private record Blast(Vec3 position, long timeMs) {}

    /** Players you hit, by UUID, and when: a death of theirs within Window is your kill. */
    private final Map<UUID, Long> hits = new HashMap<>();
    /** Crystals you hit and when; their explosions count toward kills. */
    private final Deque<Blast> blasts = new ArrayDeque<>();
    private int streak;
    private long lastKillMs;

    public Sounds() {
        super("Sounds", "Plays your own sounds for client and combat events", Category.CLIENT);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    private SoundSetting sound(String description, String defaultSound) {
        return register(new SoundSetting("Sound", description, defaultSound));
    }

    private NumberSetting volume(int defaultValue) {
        return num("Volume", "How loud the sound plays", 0, 100, defaultValue, 1, null, null).withSuffix("%");
    }

    private SoundSetting streak(String name, String which, String defaultSound) {
        return register(new SoundSetting(name, "Played on the " + which + " kill of a streak", defaultSound)).in(streakGroup);
    }

    private NumberSetting streakVolume(String name) {
        return num(name + " Volume", "How loud the sound plays", 0, 100, 100, 1, null, null).withSuffix("%").in(streakGroup);
    }

    // ---- Playing ----

    /** Plays the event's sound if one is picked and the module is on; from any thread. */
    public static void trigger(Event event) {
        Sounds module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        module.play(event);
    }

    private void play(Event event) {
        switch (event) {
            case ENABLE -> play(enableSound, enableVolume);
            case DISABLE -> play(disableSound, disableVolume);
            case BIND -> play(bindSound, bindVolume);
            case HOVER -> play(hoverSound, hoverVolume);
            case EXPAND -> play(expandSound, expandVolume);
            case GUI_OPEN -> play(guiOpenSound, guiOpenVolume);
            case GUI_CLOSE -> play(guiCloseSound, guiCloseVolume);
            case HIT -> play(hitSound, hitVolume);
            case HURT -> play(hurtSound, hurtVolume);
            case TOTEM_POP -> play(popSound, popVolume);
            case ARMOR_BREAK -> play(armorSound, armorVolume);
            case KILL -> play(killSound, killVolume);
        }
    }

    /** False when no sound is picked, or its file is gone. */
    private boolean play(SoundSetting sound, NumberSetting volume) {
        if (sound.getSound() == null) return false;
        SoundPlayer.play(sound.getSound(), volume.getFloat() / 100f, overlay.get());
        return true;
    }

    /** The picker previews a sound at the volume of the event it is picked for. */
    public float volumeOf(SoundSetting sound) {
        NumberSetting volume = null;
        if (sound == enableSound) volume = enableVolume;
        else if (sound == disableSound) volume = disableVolume;
        else if (sound == bindSound) volume = bindVolume;
        else if (sound == hoverSound) volume = hoverVolume;
        else if (sound == expandSound) volume = expandVolume;
        else if (sound == guiOpenSound) volume = guiOpenVolume;
        else if (sound == guiCloseSound) volume = guiCloseVolume;
        else if (sound == hitSound) volume = hitVolume;
        else if (sound == hurtSound) volume = hurtVolume;
        else if (sound == popSound) volume = popVolume;
        else if (sound == armorSound) volume = armorVolume;
        else if (sound == killSound) volume = killVolume;
        else if (sound == streak2Sound) volume = streak2Volume;
        else if (sound == streak3Sound) volume = streak3Volume;
        else if (sound == streak4Sound) volume = streak4Volume;
        else if (sound == streak5Sound) volume = streak5Volume;
        else if (sound == streak6Sound) volume = streak6Volume;
        else if (sound == streak7Sound) volume = streak7Volume;
        else if (sound == streak8Sound) volume = streak8Volume;
        return volume == null ? 1f : volume.getFloat() / 100f;
    }

    // ---- Folder switches ----

    @Override
    public void onTick() {
        // Reload and Browse are switches that turn themselves off: the GUI has no action buttons.
        if (reload.get()) {
            reload.set(false);
            SoundBank.reload();
            ChatUtil.sendMessage("Sounds: reloaded " + SoundBank.getPacks().size() + " sound packs.");
        }
        if (browse.get()) {
            browse.set(false);
            MC.gui.setScreen(new SoundPickerScreen(null, MC.gui.screen()));
        }
    }

    @Override
    public void onEnable() {
        SoundBank.getPacks();
    }

    @Override
    public void onDisable() {
        hits.clear();
        blasts.clear();
        streak = 0;
    }

    // ---- Game ----

    private void onSend(PacketEvent.Send event) {
        if (!EntityIds.isAttackPacket(event.packet())) return;
        if (MC.level == null || MC.player == null) return;
        Entity target = MC.level.getEntity(((ServerboundAttackPacket) event.packet()).entityId());
        long now = System.currentTimeMillis();
        if (target instanceof EndCrystal crystal) {
            Vec3 position = crystal.position();
            MC.execute(() -> {
                blasts.addLast(new Blast(position, now));
                while (blasts.size() > 64) blasts.removeFirst();
            });
        } else if (target instanceof Player player && player != MC.player && player.isAlive()) {
            UUID id = player.getUUID();
            MC.execute(() -> hits.put(id, now));
            play(Event.HIT);
        }
    }

    private void onReceive(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundDamageEventPacket packet) {
            if (MC.player != null && packet.entityId() == MC.player.getId()) play(Event.HURT);
            return;
        }
        if (!(event.packet() instanceof ClientboundEntityEventPacket packet)) return;
        byte id = packet.getEventId();
        // 3: death; 35: a totem saved it; 49-52 and 65: an armor piece broke (head, chest, legs, feet, body).
        boolean armor = id >= 49 && id <= 52 || id == 65;
        if (id != 3 && id != 35 && !armor) return;
        MC.execute(() -> {
            if (MC.level == null || MC.player == null) return;
            Entity entity = packet.getEntity(MC.level);
            if (armor) {
                if (entity == MC.player) play(Event.ARMOR_BREAK);
                return;
            }
            if (!(entity instanceof Player player)) return;
            if (id == 35) {
                if (popSelf.get() || player != MC.player) play(Event.TOTEM_POP);
            } else {
                onDeath(player);
            }
        });
    }

    private void onDeath(Player player) {
        long now = System.currentTimeMillis();
        if (player == MC.player) {
            // Dying ends the streak, whatever the time.
            streak = 0;
            hits.clear();
            blasts.clear();
            return;
        }
        if (!yours(player, now)) return;
        hits.remove(player.getUUID());
        // With Overlay one voice plays: the tier would cut the kill sound, so the tier, the more specific, wins.
        boolean tier = playStreak(now);
        if (!tier || !overlay.get()) play(Event.KILL);
    }

    /** You hit {@code player}, or broke a crystal near it, within Window. */
    private boolean yours(Player player, long now) {
        long window = killWindow.getInt() * 1000L;
        Long hitAt = hits.get(player.getUUID());
        if (hitAt != null && now - hitAt <= window) return true;
        blasts.removeIf(blast -> now - blast.timeMs() > window);
        Vec3 at = player.position();
        for (Blast blast : blasts) {
            if (blast.position().distanceTo(at) <= CRYSTAL_REACH) return true;
        }
        return false;
    }

    /** True when this kill's tier had a sound and it played. */
    private boolean playStreak(long now) {
        if (now - lastKillMs > streakReset.getInt() * 1000L) streak = 0;
        lastKillMs = now;
        streak++;
        return switch (Math.min(streak, 8)) {
            case 2 -> play(streak2Sound, streak2Volume);
            case 3 -> play(streak3Sound, streak3Volume);
            case 4 -> play(streak4Sound, streak4Volume);
            case 5 -> play(streak5Sound, streak5Volume);
            case 6 -> play(streak6Sound, streak6Volume);
            case 7 -> play(streak7Sound, streak7Volume);
            case 8 -> play(streak8Sound, streak8Volume);
            default -> false;
        };
    }
}
