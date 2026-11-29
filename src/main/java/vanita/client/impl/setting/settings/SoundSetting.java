package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundBank;

import java.util.function.BooleanSupplier;

/** A sound of the sound folder, kept as {@code pack/name}; empty for none. */
public class SoundSetting extends Setting<String> {

    public SoundSetting(String name, String description, BooleanSupplier visibility, String defaultValue) {
        super(name, description, visibility, defaultValue);
    }

    public SoundSetting(String name, String description, String defaultValue) {
        this(name, description, null, defaultValue);
    }

    /** The sound, or null when none is picked or its file is gone. */
    public ClientSound getSound() {
        return SoundBank.get(get());
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element != null && element.isJsonPrimitive()) set(element.getAsString());
    }
}
