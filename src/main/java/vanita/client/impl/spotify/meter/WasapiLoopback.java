package vanita.client.impl.spotify.meter;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import vanita.client.impl.util.log.Log;

import java.util.Arrays;

/**
 * What Windows plays on its default output, read back through WASAPI loopback: works with any speaker or headset
 * (Bluetooth too) and needs no "Stereo Mix". Raw COM calls through JNA, all on the capture thread.
 */
final class WasapiLoopback implements AudioCapture.Source {

    private static final GUID CLSID_MM_DEVICE_ENUMERATOR = new GUID("{BCDE0395-E52F-467C-8E3D-C4579291692E}");
    private static final GUID IID_IMM_DEVICE_ENUMERATOR = new GUID("{A95664D2-9614-4F35-A746-DE8DB63617E6}");
    private static final GUID IID_IAUDIO_CLIENT = new GUID("{1CB9AD4C-DBFA-4C32-B178-C2F568A703B2}");
    private static final GUID IID_IAUDIO_CAPTURE_CLIENT = new GUID("{C8ADBD64-E71E-48A0-A4DE-185C395CD317}");
    private static final int CLSCTX_ALL = 0x17;
    private static final int COINIT_MULTITHREADED = 0;
    private static final int E_RENDER = 0;
    private static final int E_CONSOLE = 0;
    private static final int SHAREMODE_SHARED = 0;
    private static final int STREAMFLAGS_LOOPBACK = 0x00020000;
    private static final long BUFFER_HNS = 2_000_000; // 200 ms
    private static final int BUFFERFLAGS_SILENT = 0x2;
    private static final int WAVE_FORMAT_IEEE_FLOAT = 3;
    private static final int WAVE_FORMAT_EXTENSIBLE = 0xFFFE;
    /** With nothing playing no packets come: hand out this much silence now and then, so the meter falls. */
    private static final long SILENCE_AFTER_MS = 12;
    private static final int SILENCE_SAMPLES = 512;

    private Pointer enumerator;
    private Pointer device;
    private Pointer client;
    private Pointer capture;
    private int channels;
    private int bits;
    private boolean floats;
    private int rate;
    private long lastDataAt;

    /** Null when loopback cannot start (not Windows, no output device...). */
    static WasapiLoopback open() {
        if (!Platform.isWindows()) return null;
        WasapiLoopback loopback = new WasapiLoopback();
        try {
            if (loopback.start()) return loopback;
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            Log.warn("Audio loopback could not start: {}", e.getClass().getSimpleName());
        }
        loopback.close();
        return null;
    }

    private boolean start() {
        int hr = Ole32.INSTANCE.CoInitializeEx(null, COINIT_MULTITHREADED).intValue();
        // S_OK, S_FALSE (already) and RPC_E_CHANGED_MODE all leave COM usable on this thread.
        if (hr < 0 && hr != 0x80010106) return failed("CoInitializeEx", hr);
        PointerByReference out = new PointerByReference();
        hr = Ole32.INSTANCE.CoCreateInstance(CLSID_MM_DEVICE_ENUMERATOR, null, CLSCTX_ALL, IID_IMM_DEVICE_ENUMERATOR, out).intValue();
        if (hr < 0) return failed("CoCreateInstance", hr);
        enumerator = out.getValue();

        hr = call(enumerator, 4, E_RENDER, E_CONSOLE, out); // GetDefaultAudioEndpoint
        if (hr < 0) return failed("GetDefaultAudioEndpoint", hr);
        device = out.getValue();

        hr = call(device, 3, IID_IAUDIO_CLIENT, CLSCTX_ALL, Pointer.NULL, out); // Activate
        if (hr < 0) return failed("Activate", hr);
        client = out.getValue();

        hr = call(client, 8, out); // GetMixFormat
        if (hr < 0) return failed("GetMixFormat", hr);
        Pointer format = out.getValue();
        int tag = format.getShort(0) & 0xFFFF;
        channels = format.getShort(2) & 0xFFFF;
        rate = format.getInt(4);
        bits = format.getShort(14) & 0xFFFF;
        floats = tag == WAVE_FORMAT_IEEE_FLOAT || (tag == WAVE_FORMAT_EXTENSIBLE && format.getInt(24) == WAVE_FORMAT_IEEE_FLOAT);
        hr = call(client, 3, SHAREMODE_SHARED, STREAMFLAGS_LOOPBACK, BUFFER_HNS, 0L, format, Pointer.NULL); // Initialize
        Ole32.INSTANCE.CoTaskMemFree(format);
        if (hr < 0) return failed("Initialize", hr);
        if (channels <= 0 || !(floats && bits == 32 || !floats && (bits == 16 || bits == 32))) {
            Log.warn("Audio loopback: unsupported format ({} channels, {} bits)", channels, bits);
            return false;
        }

        hr = call(client, 14, IID_IAUDIO_CAPTURE_CLIENT, out); // GetService
        if (hr < 0) return failed("GetService", hr);
        capture = out.getValue();
        hr = call(client, 10); // Start
        if (hr < 0) return failed("Start", hr);
        lastDataAt = System.currentTimeMillis();
        Log.info("Audio capture: default output (loopback, {} Hz, {} channels)", rate, channels);
        return true;
    }

    @Override
    public int read(float[] out) throws InterruptedException {
        IntByReference size = new IntByReference();
        int hr = call(capture, 5, size); // GetNextPacketSize
        if (hr < 0) {
            failed("GetNextPacketSize", hr); // The device went away (headset switched off...): start over.
            return -1;
        }
        if (size.getValue() == 0) {
            long now = System.currentTimeMillis();
            if (now - lastDataAt >= SILENCE_AFTER_MS) {
                lastDataAt = now;
                int n = Math.min(out.length, SILENCE_SAMPLES);
                Arrays.fill(out, 0, n, 0f);
                return n;
            }
            Thread.sleep(3);
            return 0;
        }
        PointerByReference data = new PointerByReference();
        IntByReference frames = new IntByReference();
        IntByReference flags = new IntByReference();
        hr = call(capture, 3, data, frames, flags, Pointer.NULL, Pointer.NULL); // GetBuffer
        if (hr < 0) {
            failed("GetBuffer", hr);
            return -1;
        }
        int count = frames.getValue();
        int n = Math.min(count, out.length);
        boolean silent = (flags.getValue() & BUFFERFLAGS_SILENT) != 0;
        Pointer buffer = data.getValue();
        int bytes = bits / 8;
        for (int i = 0; i < n; i++) {
            float sum = 0;
            if (!silent) {
                for (int c = 0; c < channels; c++) {
                    long at = (long) (i * channels + c) * bytes;
                    if (floats) sum += buffer.getFloat(at);
                    else if (bits == 16) sum += buffer.getShort(at) / 32768f;
                    else sum += buffer.getInt(at) / 2147483648f;
                }
            }
            out[i] = sum / channels;
        }
        call(capture, 4, count); // ReleaseBuffer
        lastDataAt = System.currentTimeMillis();
        return n;
    }

    @Override
    public void close() {
        if (client != null && capture != null) call(client, 11); // Stop
        release(capture);
        release(client);
        release(device);
        release(enumerator);
        capture = client = device = enumerator = null;
    }

    private static void release(Pointer object) {
        if (object != null) call(object, 2);
    }

    /** Method {@code index} of the COM object's vtable, called with the object first. */
    private static int call(Pointer object, int index, Object... args) {
        Pointer vtable = object.getPointer(0);
        Function function = Function.getFunction(vtable.getPointer((long) index * Native.POINTER_SIZE), Function.ALT_CONVENTION);
        Object[] all = new Object[args.length + 1];
        all[0] = object;
        System.arraycopy(args, 0, all, 1, args.length);
        return function.invokeInt(all);
    }

    private static boolean failed(String what, int hr) {
        Log.warn("Audio loopback: {} failed (0x{})", what, Integer.toHexString(hr));
        return false;
    }
}
