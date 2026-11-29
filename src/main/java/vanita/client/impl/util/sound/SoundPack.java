package vanita.client.impl.util.sound;

import java.util.List;

/** A folder of sounds; its name heads its column in the picker. */
public record SoundPack(String name, List<ClientSound> sounds) {}
