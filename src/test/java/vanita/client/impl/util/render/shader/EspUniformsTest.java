package vanita.client.impl.util.render.shader;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EspUniformsTest {

    /** Fill 167,123,234 alpha 100 (the default); outline 0x10,0x20,0x30 opaque. */
    private static final EspUniforms.Values SAMPLE = new EspUniforms.Values(
            0x64A77BEA, 0xFF102030, 1920f, 1080f, 2.5f, 1.5f,
            3, EspUniforms.FLAG_INNER | EspUniforms.FLAG_IMAGE, 2, 5f, 0.75f, 1.25f);

    private static ByteBuffer dirty(int size) {
        ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder());
        for (int i = 0; i < size; i++) buffer.put(i, (byte) 0x7F);
        return buffer;
    }

    private static ByteOrder otherOrder() {
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
    }

    @Test
    void sizesAreStd140Rounded() {
        assertEquals(80, EspUniforms.SIZE);
        assertEquals(16, EspUniforms.BLUR_SIZE);
    }

    @Test
    void colorsAreRgbaInUnitRange() {
        ByteBuffer out = dirty(EspUniforms.SIZE);
        EspUniforms.write(out, SAMPLE);

        assertEquals(167 / 255f, out.getFloat(0), 1e-6);
        assertEquals(123 / 255f, out.getFloat(4), 1e-6);
        assertEquals(234 / 255f, out.getFloat(8), 1e-6);
        assertEquals(100 / 255f, out.getFloat(12), 1e-6);
        assertEquals(0x10 / 255f, out.getFloat(16), 1e-6);
        assertEquals(0x20 / 255f, out.getFloat(20), 1e-6);
        assertEquals(0x30 / 255f, out.getFloat(24), 1e-6);
        assertEquals(1f, out.getFloat(28), 1e-6);
    }

    @Test
    void scalarsSitAtTheirStd140Offsets() {
        ByteBuffer out = dirty(EspUniforms.SIZE);
        EspUniforms.write(out, SAMPLE);

        assertEquals(1920f, out.getFloat(32));
        assertEquals(1080f, out.getFloat(36));
        assertEquals(2.5f, out.getFloat(40));
        assertEquals(1.5f, out.getFloat(44));
        assertEquals(3, out.getInt(48));
        assertEquals(5, out.getInt(52));
        assertEquals(2, out.getInt(56));
        assertEquals(5f, out.getFloat(60));
        assertEquals(0.75f, out.getFloat(64));
        assertEquals(1.25f, out.getFloat(68));
        assertEquals(0, out.getInt(72));
        assertEquals(0, out.getInt(76));
        assertEquals(0, out.position());
    }

    @Test
    void flagBitsAreDistinct() {
        assertEquals(1, EspUniforms.FLAG_INNER);
        assertEquals(2, EspUniforms.FLAG_SMOOTH);
        assertEquals(4, EspUniforms.FLAG_IMAGE);
    }

    @Test
    void rejectsShortOrForeignOrderBuffers() {
        assertThrows(IllegalArgumentException.class,
                () -> EspUniforms.write(ByteBuffer.allocate(64).order(ByteOrder.nativeOrder()), SAMPLE));
        assertThrows(IllegalArgumentException.class,
                () -> EspUniforms.write(ByteBuffer.allocate(EspUniforms.SIZE).order(otherOrder()), SAMPLE));
        assertThrows(IllegalArgumentException.class,
                () -> EspUniforms.writeBlur(ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()), 1f, 0f));
    }

    @Test
    void blurStepLayout() {
        ByteBuffer out = dirty(EspUniforms.BLUR_SIZE);
        EspUniforms.writeBlur(out, 0.5f, 0.25f);

        assertEquals(0.5f, out.getFloat(0));
        assertEquals(0.25f, out.getFloat(4));
        assertEquals(0, out.getInt(8));
        assertEquals(0, out.getInt(12));
    }
}
