package vanita.client.impl.gui.splash;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.util.log.Log;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static vanita.client.impl.gui.splash.SplashTextures.color;

/**
 * Vanita's boot splash: the intro that replaces the Mojang Studios screen while the game starts, with
 * {@link SplashTimeline}'s choreography. Renders the centered animated Vanita moon with its neon glow and halo,
 * without text, smoothly fading out onto the TitleScreen once loading finishes.
 * Render thread only.
 */
public final class BootSplash {
    /**
     * Sizes against vanilla's logo height (the "unit"): the moon's square; halo size relative to moon.
     */
    private static final float MOON = 1.15f, HALO = 3.2f;
    /** The progress line: its width to the moon's, its thickness to the unit, its drop below the moon. */
    private static final float BAR_WIDTH = 0.8f, BAR_HEIGHT = 0.012f, BAR_DROP = 0.35f;
    private static final int HALO_SIZE = 256;

    private static final int HALO_RGB = 0x2B5BFF, MOON_GLOW_RGB = 0x4F86FF, BAR_RGB = 0xC4D6FF;
    private static final float HALO_ALPHA = 0.32f, MOON_GLOW_ALPHA = 0.95f;
    private static final float TRACK_ALPHA = 0.12f, BAR_ALPHA = 0.9f;

    /** How closely the progress line follows the loading: the time it takes to cover most of a jump. */
    private static final float PROGRESS_LAG_MS = 150;

    /** The halo, made on a worker, not on the GPU yet. */
    private record Pending(NativeImage halo) {
        void close() {
            halo.close();
        }
    }

    /** The halo texture, uploaded. */
    private record Art(Identifier halo) {}

    private static long firstFrame = -1, start = -1, lastFrame = -1;
    private static float progress;
    private static CompletableFuture<Pending> pending;
    private static Art art;
    private static boolean failed;

    private BootSplash() {}

    /** False once the splash could not be made: the loading screen is then vanilla's (with the moon, if it loaded). */
    public static boolean available() {
        return !failed;
    }

    /** Whether the boot overlay may start fading out, loading being done: once the intro has played. */
    public static boolean introPlayed(long now) {
        if (failed || firstFrame < 0) return true;
        if (start >= 0) return SplashTimeline.introPlayed(now - start);
        return now - firstFrame >= SplashTimeline.INTRO_MS;
    }

    /**
     * Extracts the splash over whatever the overlay drew under it: the background, then the centered moon and halo as far
     * into the intro as {@code now} is, all at the overlay's fade.
     *
     * @param fadeOutStart the overlay's fade out start, -1 until loading is done and the intro has played
     * @param loadProgress how far loading is, 0 to 1
     * @return true once the fade out is over: the overlay should go
     */
    public static boolean extract(GuiGraphicsExtractor graphics, long now, long fadeOutStart, float loadProgress) {
        if (firstFrame < 0) begin(now);
        long sinceFadeOut = fadeOutStart > -1L ? now - fadeOutStart : -1L;
        float alpha = SplashTimeline.overlayAlpha(sinceFadeOut);
        float shownProgress = followProgress(now, loadProgress);

        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), color(alpha, LoadingLogo.BACKGROUND));

        // The intro starts once its art is up, and never in the middle of the fade out.
        if (start < 0 && sinceFadeOut < 0) tryStart(now);
        if (start >= 0) {
            try {
                long barClock = (fadeOutStart > -1L ? fadeOutStart : now) - start;
                drawCenteredLogo(graphics, now - start, sinceFadeOut, barClock, alpha, shownProgress);
            } catch (Throwable t) {
                fail("could not be drawn", t);
            }
        }
        return SplashTimeline.fadedOut(sinceFadeOut);
    }

    /** The overlay is gone: frees the splash's own textures (the moon stays for reloads) and rewinds the clock. */
    public static void finish() {
        if (art != null) {
            SplashTextures.release(art.halo());
            art = null;
        }
        if (pending != null) {
            pending.thenAccept(Pending::close);
            pending = null;
        }
        firstFrame = start = lastFrame = -1;
        progress = 0;
    }

    /** The first frame: starts loading the moon GIF and generating the radial halo on a worker thread. */
    private static void begin(long now) {
        firstFrame = now;
        LoadingLogo.prefetch();
        pending = CompletableFuture.supplyAsync(() -> new Pending(SplashTextures.image(SplashImages.halo(HALO_SIZE))), SplashImages.WORKER);
    }

    /** Uploads the art once the workers are done, and starts the clock. */
    private static void tryStart(long now) {
        boolean moon = LoadingLogo.poll();
        if (LoadingLogo.failed()) {
            fail("has no moon", null);
            return;
        }
        if (!moon || !pending.isDone()) return;
        try {
            Pending ready = pending.join();
            pending = null;
            art = new Art(SplashTextures.register("loading/halo", ready.halo()));
        } catch (Throwable t) {
            fail("could not be prepared", t);
            return;
        }
        start = Math.max(firstFrame, now - SplashTimeline.MOON_IN);
    }

    /**
     * The moon, perfectly centered in the screen with its radial halo and glowing silhouette.
     */
    private static void drawCenteredLogo(GuiGraphicsExtractor graphics, long t, long sinceFadeOut, long barClock, float alpha,
                                         float shownProgress) {
        float centerX = graphics.guiWidth() / 2f, centerY = graphics.guiHeight() / 2f;
        // Vanilla's logo height: the same share of the window at any GUI scale.
        float unit = Math.min(graphics.guiWidth() * 0.75f, graphics.guiHeight()) * 0.25f;

        SplashImages.Box moonInk = LoadingLogo.ink();
        float moonSize = MOON * unit;
        float moonHeight = moonInk.height() * moonSize;

        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(centerX, centerY);
        pose.scale(SplashTimeline.exitZoom(sinceFadeOut));
        pose.translate(-centerX, -centerY);

        // The moon, centred on its ink in the middle of the screen, with its halo and glow under it.
        float glow = SplashTimeline.glow(t) * alpha;
        pose.pushMatrix();
        pose.translate(centerX, centerY);
        pose.scale(SplashTimeline.moonScale(t));
        if (art != null) {
            drawCentered(graphics, art.halo(), HALO_SIZE, HALO * moonSize, color(HALO_ALPHA * glow, HALO_RGB));
        }
        pose.translate(-moonInk.centerX() * moonSize, -moonInk.centerY() * moonSize);
        pose.scale(moonSize / LoadingLogo.width(), moonSize / LoadingLogo.height());
        LoadingLogo.drawGlow(graphics, color(MOON_GLOW_ALPHA * glow, MOON_GLOW_RGB));
        LoadingLogo.drawFrame(graphics, ARGB.white(Math.clamp(SplashTimeline.moonAlpha(t) * alpha, 0f, 1f)));
        pose.popMatrix();

        // A thin progress line under the moon, only for a load that outlasts the intro.
        float bar = SplashTimeline.barAlpha(barClock) * alpha;
        if (bar > 0) {
            float barWidth = BAR_WIDTH * moonSize, barHeight = BAR_HEIGHT * unit;
            float barX = centerX - barWidth / 2, barY = centerY + moonHeight / 2 + BAR_DROP * moonHeight;
            rect(graphics, barX, barY, barWidth, barHeight, color(TRACK_ALPHA * bar, 0xFFFFFF));
            rect(graphics, barX, barY, barWidth * shownProgress, barHeight, color(BAR_ALPHA * bar, BAR_RGB));
        }
        pose.popMatrix();
    }

    /** A square texture of {@code pixels} drawn {@code size} GUI units wide, centred on the pose's origin. */
    private static void drawCentered(GuiGraphicsExtractor graphics, Identifier texture, int pixels, float size, int color) {
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.scale(size / pixels);
        SplashTextures.blit(graphics, texture, -pixels / 2, -pixels / 2, pixels, pixels, color);
        pose.popMatrix();
    }

    /** A rectangle at fractional GUI coordinates: a one-unit fill, stretched by the pose. */
    private static void rect(GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color) {
        if (width <= 0 || height <= 0 || ARGB.alpha(color) == 0) return;
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(width, height);
        graphics.fill(0, 0, 1, 1, color);
        pose.popMatrix();
    }

    /** Eases the shown progress toward the loading's, by elapsed time so the speed is the same at any frame rate. */
    private static float followProgress(long now, float actual) {
        float elapsed = lastFrame < 0 ? 0 : now - lastFrame;
        lastFrame = now;
        progress += (Math.clamp(actual, 0f, 1f) - progress) * (1 - (float) Math.exp(-elapsed / PROGRESS_LAG_MS));
        return progress;
    }

    /** Gives up on the splash for the session; {@code t} may be null when the reason was logged already. */
    private static void fail(String what, Throwable t) {
        failed = true;
        if (t == null) {
            Log.warn("Vanita boot splash {}; the plain loading screen is shown instead", what);
            return;
        }
        Throwable cause = t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
        Log.error("Vanita boot splash {}; the plain loading screen is shown instead: {}", what, cause.toString());
    }
}
