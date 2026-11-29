package vanita.client.impl.spotify;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;
import vanita.client.mixin.AbstractTextureAccessor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Album covers as textures: downloaded and decoded off the game thread, uploaded on it, the 64 used most recently
 * kept. Also keeps each cover's average colour for the meter.
 */
public final class CoverCache {

    private static final int MAX = 64;

    private static CoverCache instance;

    public static CoverCache get() {
        if (instance == null) instance = new CoverCache();
        return instance;
    }

    private static final class Entry {
        Identifier id;
        int width;
        int height;
        int color;
        boolean released;
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ExecutorService loader = Executors.newFixedThreadPool(2, task -> {
        Thread worker = new Thread(task, "Vanita Spotify covers");
        worker.setDaemon(true);
        return worker;
    });
    /** Access order: the first entry is the one drawn longest ago. Render thread only. */
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);
    private int nextId;

    private CoverCache() {
    }

    /** Draws the cover at {@code size}×{@code size}; false while it is still loading (or failed). Render thread. */
    public boolean draw(GuiGraphicsExtractor g, String url, float x, float y, int size, int alpha) {
        Entry entry = entry(url);
        if (entry == null || entry.id == null) return false;
        g.blit(RenderPipelines.GUI_TEXTURED, entry.id, Math.round(x), Math.round(y), 0f, 0f, size, size,
                entry.width, entry.height, entry.width, entry.height, (Math.max(0, Math.min(255, alpha)) << 24) | 0xFFFFFF);
        return true;
    }

    /** The cover's average colour (opaque), or 0 until it is loaded. Render thread. */
    public int color(String url) {
        Entry entry = entry(url);
        return entry == null ? 0 : entry.color;
    }

    private Entry entry(String url) {
        if (url == null || url.isEmpty()) return null;
        Entry entry = entries.get(url);
        if (entry != null) return entry;
        entry = new Entry();
        entries.put(url, entry);
        load(url, entry);
        trim();
        return entry;
    }

    private void trim() {
        Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator();
        while (entries.size() > MAX && it.hasNext()) {
            Entry old = it.next().getValue();
            it.remove();
            old.released = true;
            if (old.id != null) MC.getTextureManager().release(old.id);
        }
    }

    private void load(String url, Entry entry) {
        loader.execute(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).build();
                HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) return;
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(response.body()));
                if (image == null) return;
                int width = image.getWidth();
                int height = image.getHeight();
                int[] argb = image.getRGB(0, 0, width, height, null, 0, width);
                int color = average(argb);
                MC.execute(() -> upload(entry, width, height, argb, color));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Log.error("Spotify cover failed: {}", e.getClass().getSimpleName());
            }
        });
    }

    private void upload(Entry entry, int width, int height, int[] argb, int color) {
        if (entry.released) return;
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) image.setPixel(x, y, argb[y * width + x] | 0xFF000000);
        Identifier id = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, "spotify/cover_" + nextId++);
        DynamicTexture texture = new DynamicTexture(() -> "vanita spotify cover", image);
        ((AbstractTextureAccessor) texture).setSampler(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        MC.getTextureManager().register(id, texture);
        entry.id = id;
        entry.width = width;
        entry.height = height;
        entry.color = color;
    }

    static int average(int[] argb) {
        long r = 0, g = 0, b = 0;
        for (int pixel : argb) {
            r += (pixel >> 16) & 0xFF;
            g += (pixel >> 8) & 0xFF;
            b += pixel & 0xFF;
        }
        int n = Math.max(1, argb.length);
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }
}
