package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ChoiceSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.GifDecoder;
import vanita.client.mixin.AbstractTextureAccessor;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Plays an animated GIF on the HUD, with no box behind it. The GIFs are the files in {@code <gameDir>/vanita/gifs/};
 * drop more in there and pick one with the Gif setting.
 */
@AutoService(Module.class)
public class Gifs extends Hud {

    /** How long the folder listing is trusted before it is read again. */
    private static final long LIST_REFRESH_MS = 2000;

    public final ChoiceSetting gif = register(new ChoiceSetting("Gif", "Which GIF of the vanita/gifs folder plays", null, this::files));
    public final NumberSetting size = num("Size", "Height of the GIF on screen", 16, 300, 64, 1);
    public final NumberSetting speed = num("Speed", "Playback speed", 0.25, 4.0, 1.0, 0.05).withSuffix("x");

    private List<String> files = List.of();
    private long listedAt;

    /** The GIF on the GPU: one texture per frame. */
    private String loadedName;
    private final List<Identifier> frameIds = new ArrayList<>();
    private int[] delays = new int[0];
    private int totalMs;
    private int gifWidth;
    private int gifHeight;
    /** A file that failed to load is not read again every frame. */
    private String failedName;
    private long startedAt;

    public Gifs() {
        super("Gifs", "Plays an animated GIF from the vanita/gifs folder", 64, 64);
    }


    private static Path folder() {
        return MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("gifs");
    }

    private List<String> files() {
        long now = System.currentTimeMillis();
        if (now - listedAt < LIST_REFRESH_MS) return files;
        listedAt = now;
        List<String> found = new ArrayList<>();
        try {
            Files.createDirectories(folder());
            try (DirectoryStream<Path> dir = Files.newDirectoryStream(folder())) {
                for (Path file : dir) {
                    String name = file.getFileName().toString();
                    if (Files.isRegularFile(file) && name.toLowerCase(Locale.ROOT).endsWith(".gif")) found.add(name);
                }
            }
        } catch (IOException e) {
            Log.error("Could not list {}: {}", folder(), e.toString());
        }
        found.sort(String.CASE_INSENSITIVE_ORDER);
        files = List.copyOf(found);
        return files;
    }

    @Override
    public void onDisable() {
        unload();
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        String name = gif.current();
        if (!name.equals(loadedName)) load(name);

        int height = size.getInt();
        if (frameIds.isEmpty()) {
            // Nothing to play: the HUD editor still gets a box to drag.
            setWidth(height);
            setHeight(height);
            return;
        }
        int width = Math.max(1, Math.round(height * gifWidth / (float) gifHeight));
        setWidth(width);
        setHeight(height);

        long elapsed = (long) ((System.currentTimeMillis() - startedAt) * speed.getDouble());
        int frame = frameAt((int) (elapsed % totalMs));
        context.blit(RenderPipelines.GUI_TEXTURED, frameIds.get(frame), (int) getX(), (int) getY(), 0f, 0f, width, height,
                gifWidth, gifHeight, gifWidth, gifHeight, 0xFFFFFFFF);
    }

    private int frameAt(int timeMs) {
        for (int i = 0; i < delays.length; i++) {
            timeMs -= delays[i];
            if (timeMs < 0) return i;
        }
        return delays.length - 1;
    }

    private void load(String name) {
        unload();
        loadedName = name;
        if (name.isEmpty() || name.equals(failedName)) return;
        try {
            GifDecoder.Gif decoded = GifDecoder.read(folder().resolve(name));
            gifWidth = decoded.width();
            gifHeight = decoded.height();
            delays = decoded.delaysMs();
            totalMs = Math.max(1, decoded.totalMs());
            for (int i = 0; i < decoded.frames().size(); i++) {
                NativeImage image = new NativeImage(gifWidth, gifHeight, false);
                int[] pixels = decoded.frames().get(i);
                for (int y = 0; y < gifHeight; y++)
                    for (int x = 0; x < gifWidth; x++) image.setPixel(x, y, pixels[y * gifWidth + x]);
                Identifier id = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, "gifs/frame_" + i);
                DynamicTexture texture = new DynamicTexture(() -> "vanita gif " + name, image);
                // Drawn smaller than it is: smooth sampling keeps it from looking jagged.
                ((AbstractTextureAccessor) texture).setSampler(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                MC.getTextureManager().register(id, texture);
                frameIds.add(id);
            }
            startedAt = System.currentTimeMillis();
        } catch (Throwable t) {
            // Throwable: a huge GIF can run out of memory, and must not be retried every frame.
            unload();
            loadedName = name;
            failedName = name;
            Log.error("GIF {} could not be loaded: {}", name, t.toString());
        }
    }

    private void unload() {
        for (Identifier id : frameIds) MC.getTextureManager().release(id);
        frameIds.clear();
        delays = new int[0];
        loadedName = null;
    }
}
