package vanita.client.impl.util.media;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.ptr.IntByReference;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Polls the Spotify window title off the render thread, once a second. Windows only;
 * elsewhere {@link #current()} stays empty.
 */
public final class SpotifyWatcher {

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows");

    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "Vanita Spotify");
        thread.setDaemon(true);
        return thread;
    });

    private static ScheduledFuture<?> task;
    private static volatile String current;

    private SpotifyWatcher() {}

    public static synchronized void start() {
        if (!WINDOWS || task != null) return;
        task = EXECUTOR.scheduleWithFixedDelay(SpotifyWatcher::poll, 0, 1, TimeUnit.SECONDS);
    }

    public static synchronized void stop() {
        if (task != null) task.cancel(false);
        task = null;
        current = null;
    }

    public static Optional<String> current() {
        return Optional.ofNullable(current);
    }

    private static void poll() {
        try {
            current = findSong();
        } catch (Throwable t) {
            // JNA missing or the window vanished mid-read: show nothing rather than kill the poller.
            current = null;
        }
    }

    /** Compares the file name only, so no path separator (or escape) is involved. */
    static boolean isSpotifyExecutable(String command) {
        return java.nio.file.Path.of(command).getFileName().toString().equalsIgnoreCase("Spotify.exe");
    }

    private static String findSong() {
        Set<Long> pids = ProcessHandle.allProcesses()
                .filter(p -> p.info().command().map(SpotifyWatcher::isSpotifyExecutable).orElse(false))
                .map(ProcessHandle::pid)
                .collect(Collectors.toSet());
        if (pids.isEmpty()) return null;

        String[] song = new String[1];
        IntByReference pid = new IntByReference();
        char[] buffer = new char[512];
        User32.INSTANCE.EnumWindows((HWND hwnd, com.sun.jna.Pointer data) -> {
            if (!User32.INSTANCE.IsWindowVisible(hwnd)) return true;
            User32.INSTANCE.GetWindowThreadProcessId(hwnd, pid);
            if (!pids.contains((long) pid.getValue())) return true;
            int length = User32.INSTANCE.GetWindowText(hwnd, buffer, buffer.length);
            Optional<String> found = SpotifyTitle.song(Native.toString(java.util.Arrays.copyOf(buffer, length)));
            if (found.isEmpty()) return true;
            song[0] = found.get();
            return false;
        }, null);
        return song[0];
    }
}
