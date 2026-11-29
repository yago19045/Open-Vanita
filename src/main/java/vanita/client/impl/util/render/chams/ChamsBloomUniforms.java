package vanita.client.impl.util.render.chams;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** std140 layout of the ChamsBloom block in assets/vanita/shaders/post/chams_bloom_blit.fsh. Pure: no Minecraft. */
public final class ChamsBloomUniforms {
    /** Two floats, rounded up to 16. */
    public static final int SIZE = 16;

    private ChamsBloomUniforms() {}

    /** Absolute puts: {@code out}'s position is left alone. */
    public static void write(ByteBuffer out, float factor, float overlap) {
        check(out);
        out.putFloat(0, factor);
        out.putFloat(4, overlap);
        out.putInt(8, 0);
        out.putInt(12, 0);
    }

    private static void check(ByteBuffer out) {
        if (out.limit() < SIZE) {
            throw new IllegalArgumentException("Uniform buffer needs " + SIZE + " bytes, has " + out.limit());
        }
        if (out.order() != ByteOrder.nativeOrder()) {
            throw new IllegalArgumentException("Uniform buffer must use the native byte order");
        }
    }
}
