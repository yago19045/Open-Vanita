package vanita.client.impl.modules.categories.render.tooltips;

import org.jetbrains.annotations.NotNull;

import java.io.DataOutput;

public class CountingDataOutput implements DataOutput {
    private int byteCount;

    public int getByteCount() {
        return this.byteCount;
    }

    @Override
    public void write(int value) {
        this.byteCount++;
    }

    @Override
    public void write(byte[] bytes) {
        this.byteCount += bytes.length;
    }

    @Override
    public void write(byte @NotNull [] bytes, int offset, int length) {
        this.byteCount += length;
    }

    @Override
    public void writeBoolean(boolean value) {
        this.byteCount++;
    }

    @Override
    public void writeByte(int value) {
        this.byteCount++;
    }

    @Override
    public void writeShort(int value) {
        this.byteCount += 2;
    }

    @Override
    public void writeChar(int value) {
        this.byteCount += 2;
    }

    @Override
    public void writeInt(int value) {
        this.byteCount += 4;
    }

    @Override
    public void writeLong(long value) {
        this.byteCount += 8;
    }

    @Override
    public void writeFloat(float value) {
        this.byteCount += 4;
    }

    @Override
    public void writeDouble(double value) {
        this.byteCount += 8;
    }

    @Override
    public void writeBytes(String value) {
        this.byteCount += value.length();
    }

    @Override
    public void writeChars(String value) {
        this.byteCount += value.getBytes().length;
    }

    @Override
    public void writeUTF(@NotNull String value) {
        int length = value.length();
        int utfLength = 0;
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            if (c >= 1 && c <= 127) {
                utfLength++;
            } else if (c > 2047) {
                utfLength += 3;
            } else {
                utfLength += 2;
            }
        }
        this.byteCount += utfLength + 2;
    }
}
