package vanita.client.impl.gui.splash;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.GifDecoder;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * The animated Vanita moon (vanita.gif) of the loading screens, on Vanita's dark blue instead of the Mojang Studios
 * logo on red, with a glow made from its silhouette. The GIF is read from the jar (the resource manager is what is
 * loading): on a worker after {@link #prefetch()}, else on the first draw. Frames are uploaded and drawn on the
 * render thread only.
 */
public final class LoadingLogo {
    /** The dark blue behind the moon. */
    public static final int BACKGROUND = 0xFF0A0E22;

    private static final String GIF = "/assets/vanita/textures/loading/vanita.gif";
    /** The glow is the moon's silhouette shrunk to this size (pixels) and blurred by this radius. */
    private static final int GLOW_SIZE = 128, GLOW_RADIUS = 6;

    /** The GIF read into images, none of it on the GPU yet. */
    private record Decoded(int width, int height, NativeImage[] frames, int[] delaysMs, SplashImages.Box ink,
                           NativeImage glow) {}

    private static CompletableFuture<Decoded> decoding;
    private static Identifier[] frames;
    private static Identifier glow;
    private static int[] delays;
    private static int totalMs, width, height;
    private static SplashImages.Box ink;
    private static long start;
    private static boolean failed;

    private LoadingLogo() {}

    /** Starts reading the GIF on a worker, unless it is read (or being read) already. */
    public static void prefetch() {
        if (decoding == null && frames == null && !failed) {
            decoding = CompletableFuture.supplyAsync(LoadingLogo::decode, SplashImages.WORKER);
        }
    }

    /** True once the frames are on the GPU, uploading them if the worker has just read them; never waits for it. */
    static boolean poll() {
        if (frames != null) return true;
        if (failed || decoding == null || !decoding.isDone()) return false;
        return upload(decoding::join);
    }

    static boolean failed() {
        return failed;
    }

    /**
     * Draws the frame of now, as a square of {@code size} centred on ({@code centerX}, {@code centerY}), in
     * {@code color} (white, with the overlay's fade as alpha). False when the GIF could not be loaded.
     */
    public static boolean draw(GuiGraphicsExtractor graphics, int centerX, int centerY, int size, int color) {
        if (!load()) return false;
        graphics.blit(RenderPipelines.GUI_TEXTURED, frame(), centerX - size / 2, centerY - size / 2, 0, 0, size, size, size, size, color);
        return true;
    }

    /** Draws the frame of now at (0, 0), one GUI unit per GIF pixel: the caller's pose places and sizes it. */
    static void drawFrame(GuiGraphicsExtractor graphics, int color) {
        SplashTextures.blit(graphics, frame(), 0, 0, width, height, color);
    }

    /** Draws the glow lined up with {@link #drawFrame} (it spreads past the frame's square). */
    static void drawGlow(GuiGraphicsExtractor graphics, int color) {
        if (ARGB.alpha(color) == 0) return;
        int margin = SplashImages.glowMargin(GLOW_RADIUS), size = GLOW_SIZE + 2 * margin;
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        // The glow was made at GLOW_SIZE for the whole frame: back to frame pixels, its margin included.
        pose.scale(width / (float) GLOW_SIZE, height / (float) GLOW_SIZE);
        SplashTextures.blit(graphics, glow, -margin, -margin, size, size, color);
        pose.popMatrix();
    }

    /** Where the moon is in its frames, as fractions of their size. */
    static SplashImages.Box ink() {
        return ink;
    }

    static int width() {
        return width;
    }

    static int height() {
        return height;
    }

    private static Identifier frame() {
        int t = (int) ((Util.getMillis() - start) % totalMs);
        int index = 0;
        while (index < delays.length - 1 && t >= delays[index]) t -= delays[index++];
        return frames[index];
    }

    /** Uploads the frames: the worker's, waiting for it if it is still reading, or read right here. */
    private static boolean load() {
        if (frames != null) return true;
        if (failed) return false;
        return upload(decoding != null ? decoding::join : LoadingLogo::decode);
    }

    private static boolean upload(Supplier<Decoded> source) {
        try {
            Decoded decoded = source.get();
            NativeImage[] images = decoded.frames();
            Identifier[] ids = new Identifier[images.length];
            for (int i = 0; i < ids.length; i++) ids[i] = SplashTextures.register("loading/frame_" + i, images[i]);
            glow = SplashTextures.register("loading/moon_glow", decoded.glow());
            width = decoded.width();
            height = decoded.height();
            ink = decoded.ink();
            delays = decoded.delaysMs();
            totalMs = Math.max(1, Arrays.stream(delays).sum());
            start = Util.getMillis();
            frames = ids;
            return true;
        } catch (Throwable t) {
            // Throwable: the loading screen must come up even if the GIF does not.
            failed = true;
            Throwable cause = t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
            Log.error("Vanita loading logo could not be loaded; the Mojang logo is kept: {}", cause.toString());
            return false;
        } finally {
            decoding = null;
        }
    }

    /** Reads the GIF into images, with the moon's ink box and glow from its first frame. Any thread. */
    private static Decoded decode() {
        GifDecoder.Gif gif;
        try (InputStream in = LoadingLogo.class.getResourceAsStream(GIF)) {
            if (in == null) throw new IllegalStateException("missing " + GIF);
            gif = GifDecoder.read(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        int[] first = gif.frames().getFirst();
        SplashImages.Box box = SplashImages.inkBounds(first, gif.width(), gif.height());
        SplashImages.Mask silhouette = SplashImages.downsample(first, gif.width(), gif.height(), GLOW_SIZE);
        List<NativeImage> images = new ArrayList<>();
        try {
            for (int[] pixels : gif.frames()) images.add(SplashTextures.image(pixels, gif.width(), gif.height()));
            images.add(SplashTextures.image(SplashImages.glow(silhouette, GLOW_RADIUS)));
        } catch (Throwable t) {
            images.forEach(NativeImage::close);
            throw t;
        }
        NativeImage glowImage = images.removeLast();
        return new Decoded(gif.width(), gif.height(), images.toArray(NativeImage[]::new), gif.delaysMs(), box, glowImage);
    }
}
