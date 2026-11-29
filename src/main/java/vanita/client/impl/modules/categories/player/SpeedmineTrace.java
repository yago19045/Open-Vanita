package vanita.client.impl.modules.categories.player;

import net.fabricmc.loader.api.FabricLoader;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Optional, non-blocking diagnostic stream for the dedicated Prism instance. */
final class SpeedmineTrace {
    private static final boolean ENABLED = Boolean.getBoolean("vanita.speedmine.trace");
    private static final long START = System.nanoTime();
    private static final ArrayBlockingQueue<String> QUEUE = new ArrayBlockingQueue<>(8192);
    private static volatile boolean started;

    private SpeedmineTrace() {}

    static boolean enabled() {
        return ENABLED;
    }

    static void log(int tick, String detail) {
        if (!ENABLED) return;
        if (!started) start();
        QUEUE.offer(String.format(java.util.Locale.ROOT, "%.1f wall=%d t%d %s",
                (System.nanoTime() - START) / 1_000_000.0, System.currentTimeMillis(), tick, detail));
    }

    private static synchronized void start() {
        if (started) return;
        started = true;
        Thread writer = new Thread(SpeedmineTrace::write, "vanita-speedmine-trace");
        writer.setDaemon(true);
        writer.start();
    }

    private static void write() {
        Path directory = FabricLoader.getInstance().getGameDir().resolve("fightlog");
        try {
            Files.createDirectories(directory);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            Path file = directory.resolve(stamp + "_vanita-speedmine.log");
            try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                out.write("# vanita speedmine trace 1; time=ms since trace initialized; wall=epoch ms; t=client tick\n");
                while (!Thread.currentThread().isInterrupted()) {
                    String line = QUEUE.poll(250, TimeUnit.MILLISECONDS);
                    if (line != null) {
                        out.write(line);
                        out.newLine();
                        for (int i = 0; i < 1024 && (line = QUEUE.poll()) != null; i++) {
                            out.write(line);
                            out.newLine();
                        }
                    }
                    out.flush();
                }
            }
        } catch (IOException | InterruptedException e) {
            System.err.println("Vanita Speedmine trace stopped: " + e);
            Thread.currentThread().interrupt();
        }
    }
}
