package vanita.client.impl.util.font;

import com.mojang.blaze3d.font.GlyphBitmap;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EmptyGlyph;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.function.Supplier;

public final class AwtGlyph implements UnbakedGlyph {
    private final Supplier<GlyphRaster> rasterSource;
    private final GlyphInfo info;

    public AwtGlyph(GlyphRaster raster) {
        this(Objects.requireNonNull(raster, "raster").advance(), 1.0f, () -> raster);
    }

    /** @param effectOffset how far, in GUI units, a shadow or a bold stroke sits from the glyph */
    public AwtGlyph(float advance, float effectOffset, Supplier<GlyphRaster> rasterSource) {
        this.rasterSource = Objects.requireNonNull(rasterSource, "rasterSource");
        this.info = new Info(advance, effectOffset);
    }

    private record Info(float advance, float offset) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public float getBoldOffset() {
            return offset;
        }

        @Override
        public float getShadowOffset() {
            return offset;
        }
    }

    @Override
    public GlyphInfo info() {
        return info;
    }

    @Override
    public BakedGlyph bake(Stitcher stitcher) {
        GlyphRaster raster = rasterSource.get();
        if (raster.width() == 0 || raster.height() == 0) {
            return new EmptyGlyph(raster.advance()).bake(stitcher);
        }
        return stitcher.stitch(info, new GlyphBitmap() {
            @Override
            public int getPixelWidth() {
                return raster.width();
            }

            @Override
            public int getPixelHeight() {
                return raster.height();
            }

            @Override
            public void upload(int x, int y, GpuTexture texture) {
                try (NativeImage image = createUploadImage(raster)) {
                    // Mip level, layer and destination; 26.3 takes the extent from the image (raster-sized).
                    RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image, 0, 0, x, y);
                }
            }

            @Override
            public boolean isColored() {
                return false;
            }

            @Override
            public float getOversample() {
                return raster.oversample();
            }

            @Override
            public float getBearingLeft() {
                return raster.bearingLeft();
            }

            @Override
            public float getBearingTop() {
                return raster.bearingTop();
            }
        });
    }

    NativeImage createUploadImage() {
        return createUploadImage(rasterSource.get());
    }

    private static NativeImage createUploadImage(GlyphRaster raster) {
        // Uncolored FontTexture atlases use RED8 in 1.21.11; the shader treats this channel as coverage.
        int[] pixels = raster.argb();
        // LUMINANCE is 1 byte per pixel, so the native view is exactly width * height bytes. A raster whose ARGB
        // array does not match that size is rejected before anything touches native memory.
        int size = Math.multiplyExact(raster.width(), raster.height());
        if (pixels.length != size) {
            throw new IllegalArgumentException("Glyph raster has " + pixels.length + " pixels, expected "
                    + raster.width() + "x" + raster.height() + " = " + size);
        }
        NativeImage image = new NativeImage(NativeImage.Format.LUMINANCE, raster.width(), raster.height(), false);
        try {
            ByteBuffer coverage = MemoryUtil.memByteBuffer(image.getPointer(), size);
            for (int index = 0; index < pixels.length; index++) {
                coverage.put(index, (byte) (pixels[index] >>> 24));
            }
            return image;
        } catch (RuntimeException | Error failure) {
            image.close();
            throw failure;
        }
    }
}
