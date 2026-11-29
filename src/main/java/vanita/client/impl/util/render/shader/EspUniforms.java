package vanita.client.impl.util.render.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * std140 layout of the ESP shaders' uniform blocks. Must match {@code EspConfig} and
 * {@code EspBlur} in assets/vanita/shaders/post/.
 */
public final class EspUniforms {

    /** EspConfig: 72 bytes of members, rounded up to a multiple of 16. */
    public static final int SIZE = 80;
    /** EspBlur: one vec2, rounded up to 16. */
    public static final int BLUR_SIZE = 16;

    public static final int FLAG_INNER = 1;
    public static final int FLAG_SMOOTH = 2;
    public static final int FLAG_IMAGE = 4;

    /**
     * @param mode      Shader.Mode ordinal (0 Solid, 1 Rainbow, 2 Gradient, 3 Bloom, 4 Custom)
     * @param decorator Shader.Decorator ordinal (0 None, 1 Dots, 2 Grid)
     */
    public record Values(int fillArgb, int outlineArgb, float screenWidth, float screenHeight, float time,
                         float lineWidth, int mode, int flags, int decorator, float decoratorRadius,
                         float decoratorAlpha, float glowWeight) {
    }

    private EspUniforms() {}

    /** Absolute puts: {@code out}'s position is left alone. */
    public static void write(ByteBuffer out, Values v) {
        check(out, SIZE);
        putColor(out, 0, v.fillArgb());
        putColor(out, 16, v.outlineArgb());
        out.putFloat(32, v.screenWidth());
        out.putFloat(36, v.screenHeight());
        out.putFloat(40, v.time());
        out.putFloat(44, v.lineWidth());
        out.putInt(48, v.mode());
        out.putInt(52, v.flags());
        out.putInt(56, v.decorator());
        out.putFloat(60, v.decoratorRadius());
        out.putFloat(64, v.decoratorAlpha());
        out.putFloat(68, v.glowWeight());
        out.putInt(72, 0);
        out.putInt(76, 0);
    }

    /** One blur direction; the step is in UV units of the target being written. */
    public static void writeBlur(ByteBuffer out, float stepX, float stepY) {
        check(out, BLUR_SIZE);
        out.putFloat(0, stepX);
        out.putFloat(4, stepY);
        out.putInt(8, 0);
        out.putInt(12, 0);
    }

    private static void check(ByteBuffer out, int size) {
        if (out.limit() < size) {
            throw new IllegalArgumentException("Uniform buffer needs " + size + " bytes, has " + out.limit());
        }
        if (out.order() != ByteOrder.nativeOrder()) {
            throw new IllegalArgumentException("Uniform buffer must use the native byte order");
        }
    }

    private static void putColor(ByteBuffer out, int offset, int argb) {
        out.putFloat(offset, ((argb >> 16) & 0xFF) / 255f);
        out.putFloat(offset + 4, ((argb >> 8) & 0xFF) / 255f);
        out.putFloat(offset + 8, (argb & 0xFF) / 255f);
        out.putFloat(offset + 12, ((argb >>> 24) & 0xFF) / 255f);
    }
}
