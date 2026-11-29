package vanita.client.impl.gui.splash;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import vanita.client.EntryPoint;
import vanita.client.mixin.AbstractTextureAccessor;

/**
 * Puts the splash's pictures on the GPU and draws them. Images can be built on any thread (they are plain memory);
 * registering, releasing and drawing happen on the render thread.
 */
final class SplashTextures {
    private SplashTextures() {}

    /** ARGB pixels, row by row, as an image. */
    static NativeImage image(int[] argb, int width, int height) {
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) image.setPixel(x, y, argb[y * width + x]);
        }
        return image;
    }

    /**
     * A mask as white with its alpha: the draw colour tints it. White under the clear pixels too, or linear filtering
     * would blend their black into the edges as a dark rim.
     */
    static NativeImage image(SplashImages.Mask mask) {
        NativeImage image = new NativeImage(mask.width(), mask.height(), false);
        for (int y = 0; y < mask.height(); y++) {
            for (int x = 0; x < mask.width(); x++) {
                int alpha = Math.clamp(Math.round(mask.at(x, y) * 255), 0, 255);
                image.setPixel(x, y, alpha << 24 | 0xFFFFFF);
            }
        }
        return image;
    }

    /** Uploads {@code image}, which the texture then owns, as vanita:{@code path}. */
    static Identifier register(String path, NativeImage image) {
        Identifier id = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, path);
        DynamicTexture texture = new DynamicTexture(id::toString, image);
        // Drawn scaled and at fractional positions: smooth sampling keeps the edges clean.
        ((AbstractTextureAccessor) texture).setSampler(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        Minecraft.getInstance().getTextureManager().register(id, texture);
        return id;
    }

    static void release(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
    }

    /**
     * Draws all of {@code texture}, {@code width} by {@code height} pixels, at ({@code x}, {@code y}) one GUI unit to
     * the pixel: the pose places and sizes it. Nothing when {@code color} is clear.
     */
    static void blit(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int width, int height, int color) {
        if (ARGB.alpha(color) == 0) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, width, height, width, height, color);
    }

    /** {@code rgb} at {@code alpha}, which may stray a hair outside 0 to 1. */
    static int color(float alpha, int rgb) {
        return ARGB.color(Math.clamp(alpha, 0f, 1f), rgb);
    }
}
