package vanita.client.impl.util.sound;

import net.minecraft.client.Minecraft;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The sound folder, {@code <gameDir>/vanita/Sounds}. Every folder at its root is a pack; whatever audio is inside it,
 * however deep, belongs to that pack, named by its path (the killstreak sounds come in a folder per tier). Loose files
 * at the root go to a pack called {@code Sounds}.
 *
 * <p>The first run seeds the folder with the {@code packs.zip} inside the mod. From then on it is yours: nothing is
 * rewritten, so deleting a pack deletes it, and adding one is unzipping it there and turning on Reload.
 */
public final class SoundBank {
    private static final String BUNDLED = "/assets/vanita/sounds/packs.zip";
    private static final String LOOSE_PACK = "Sounds";

    private static final List<SoundPack> PACKS = new ArrayList<>();
    private static final Map<String, ClientSound> BY_ID = new HashMap<>();
    private static boolean loaded;

    private SoundBank() {
    }

    public static synchronized List<SoundPack> getPacks() {
        if (!loaded) reload();
        return PACKS;
    }

    /** The sound {@code pack/name}, or null when there is none. */
    public static synchronized ClientSound get(String id) {
        if (id == null || id.isEmpty()) return null;
        if (!loaded) reload();
        return BY_ID.get(id);
    }

    public static Path directory() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("Sounds");
    }

    /** Reads the folder from scratch, seeding it with the bundled packs when it does not exist yet. */
    public static synchronized void reload() {
        loaded = true;
        PACKS.clear();
        BY_ID.clear();
        Path root = directory();
        try {
            if (!Files.isDirectory(root)) {
                Files.createDirectories(root);
                install(root);
            }
            scan(root);
        } catch (Throwable throwable) {
            Log.warn("Sounds: could not read {}: {}", root, throwable.toString());
        }
        PACKS.sort(Comparator.comparing(pack -> pack.name().toLowerCase(Locale.ROOT)));
        for (SoundPack pack : PACKS) {
            for (ClientSound sound : pack.sounds()) BY_ID.put(sound.getId(), sound);
        }
    }

    private static void scan(Path root) throws Exception {
        List<ClientSound> loose = new ArrayList<>();
        try (Stream<Path> entries = Files.list(root)) {
            for (Path entry : entries.toList()) {
                if (Files.isDirectory(entry)) {
                    SoundPack pack = readPack(entry);
                    if (pack != null) PACKS.add(pack);
                } else if (SoundDecoder.isSupported(entry.getFileName().toString())) {
                    loose.add(new ClientSound(LOOSE_PACK, stripExtension(entry.getFileName().toString()), entry));
                }
            }
        }
        if (!loose.isEmpty()) {
            loose.sort(Comparator.comparing(sound -> sound.getName().toLowerCase(Locale.ROOT)));
            PACKS.add(new SoundPack(LOOSE_PACK, loose));
        }
    }

    /** Null when the folder holds no audio. */
    private static SoundPack readPack(Path directory) throws Exception {
        String name = directory.getFileName().toString();
        List<ClientSound> sounds = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(directory)) {
            for (Path file : walk.toList()) {
                if (!Files.isRegularFile(file) || !SoundDecoder.isSupported(file.getFileName().toString())) continue;
                // A sound in a subfolder keeps the path in its name, so equal names on different levels stay apart.
                String relative = directory.relativize(file).toString().replace('\\', '/');
                sounds.add(new ClientSound(name, stripExtension(relative), file));
            }
        }
        if (sounds.isEmpty()) return null;
        sounds.sort(Comparator.comparing(sound -> sound.getName().toLowerCase(Locale.ROOT)));
        return new SoundPack(name, sounds);
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    private static void install(Path root) {
        try (InputStream resource = SoundBank.class.getResourceAsStream(BUNDLED)) {
            if (resource == null) {
                Log.warn("Sounds: {} is missing from the jar, starting with an empty folder", BUNDLED);
                return;
            }
            int written = 0;
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(resource))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    Path target = root.resolve(entry.getName()).normalize();
                    // Never outside the folder.
                    if (!target.startsWith(root.normalize())) continue;
                    Files.createDirectories(target.getParent());
                    Files.copy(zip, target);
                    written++;
                }
            }
            Log.info("Sounds: installed {} default sounds into {}", written, root);
        } catch (Throwable throwable) {
            Log.warn("Sounds: could not install the default packs: {}", throwable.toString());
        }
    }
}
