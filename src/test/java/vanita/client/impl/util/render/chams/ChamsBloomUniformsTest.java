package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class ChamsBloomUniformsTest {

    @Test
    void writesFactorAndOverlapAtTheirStd140Offsets() {
        ByteBuffer out = ByteBuffer.allocate(ChamsBloomUniforms.SIZE).order(ByteOrder.nativeOrder());
        out.putInt(8, 7).putInt(12, 7);
        ChamsBloomUniforms.write(out, 1.5f, 0.25f);
        assertEquals(16, ChamsBloomUniforms.SIZE);
        assertEquals(1.5f, out.getFloat(0));
        assertEquals(0.25f, out.getFloat(4));
        assertEquals(0, out.getInt(8));
        assertEquals(0, out.getInt(12));
        assertEquals(0, out.position());
    }

    @Test
    void shortBufferThrows() {
        ByteBuffer out = ByteBuffer.allocate(ChamsBloomUniforms.SIZE - 1).order(ByteOrder.nativeOrder());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ChamsBloomUniforms.write(out, 1f, 1f));
        assertEquals("Uniform buffer needs 16 bytes, has 15", e.getMessage());
    }

    @Test
    void foreignByteOrderThrows() {
        ByteOrder foreign = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        ByteBuffer out = ByteBuffer.allocate(ChamsBloomUniforms.SIZE).order(foreign);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ChamsBloomUniforms.write(out, 1f, 1f));
        assertEquals("Uniform buffer must use the native byte order", e.getMessage());
    }
}
