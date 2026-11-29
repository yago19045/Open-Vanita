package vanita.client.impl.util.render.shader;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.DynamicTexture;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The Shader's fill images from {@code <gameDir>/vanita/images/}, cached by file name. Render thread only. */
public final class ImageTextures {

    private static final Map<String, DynamicTexture> TEXTURES = new HashMap<>();
    /** Names that already failed; each is logged once until {@link #clear()}. */
    private static final Set<String> FAILED = new HashSet<>();

    private ImageTextures() {}

    public static Optional<GpuTextureView> get(String name) {
        DynamicTexture cached = TEXTURES.get(name);
        if (cached != null) return Optional.of(cached.getTextureView());
        // Unsafe names are not logged: the setting passes through them on every keystroke.
        if (!ImageNames.isSafe(name) || FAILED.contains(name)) return Optional.empty();
        try {
            Path dir = MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("images");
            Files.createDirectories(dir);
            try (InputStream in = Files.newInputStream(dir.resolve(name))) {
                DynamicTexture texture = new DynamicTexture(() -> "vanita shader image " + name, NativeImage.read(in));
                TEXTURES.put(name, texture);
                return Optional.of(texture.getTextureView());
            }
        } catch (Throwable t) {
            // Throwable, not Exception: an OutOfMemoryError on a huge PNG must land in FAILED too,
            // or get() re-reads the file every frame.
            FAILED.add(name);
            Log.error("Shader image {} could not be loaded: {}", name, t.toString());
            return Optional.empty();
        }
    }

    /** Drops every texture, so the next get() reads the file again. */
    public static void clear() {
        for (DynamicTexture texture : TEXTURES.values()) texture.close();
        TEXTURES.clear();
        FAILED.clear();
    }
}
