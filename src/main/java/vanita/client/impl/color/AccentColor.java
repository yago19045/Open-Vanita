package vanita.client.impl.color;

import java.awt.Color;

public final class AccentColor {

    private static final Object LOCK = new Object();

    private static Color base = new Color(167, 123, 234);
    private static boolean rainbow = false;
    private static float rainbowHzPerSecond = 0.1f;
    private static int rainbowSaturation = 100;
    private static int rainbowBrightness = 100;

    private static float rainbowHue = 0f;
    private static long lastTickNanos = 0L;

    public static Color get() {
        return get(base.getAlpha());
    }

    public static Color get(int alpha) {
        synchronized (LOCK) {
            if (!rainbow) {
                return new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.max(0, Math.min(255, alpha)));
            }
            return rainbowAt(rainbowHue, rainbowSaturation, rainbowBrightness, alpha);
        }
    }

    public static void tick() {
        synchronized (LOCK) {
            long now = System.nanoTime();
            if (lastTickNanos == 0L) {
                lastTickNanos = now;
                return;
            }
            double deltaSec = (now - lastTickNanos) / 1_000_000_000.0;
            lastTickNanos = now;
            if (rainbow) {
                rainbowHue = advanceHue(rainbowHue, deltaSec, rainbowHzPerSecond);
            }
        }
    }

    // Getters/setters used by config + future ClickGUI settings.
    public static Color getBase() { synchronized (LOCK) { return base; } }
    public static void setBase(Color c) { synchronized (LOCK) { if (c != null) base = c; } }
    public static boolean isRainbow() { synchronized (LOCK) { return rainbow; } }
    public static void setRainbow(boolean v) { synchronized (LOCK) { rainbow = v; } }
    public static float getRainbowHzPerSecond() { synchronized (LOCK) { return rainbowHzPerSecond; } }
    public static void setRainbowHzPerSecond(float v) { synchronized (LOCK) { rainbowHzPerSecond = Math.max(0f, v); } }
    public static int getRainbowSaturation() { synchronized (LOCK) { return rainbowSaturation; } }
    public static void setRainbowSaturation(int v) { synchronized (LOCK) { rainbowSaturation = Math.max(0, Math.min(100, v)); } }
    public static int getRainbowBrightness() { synchronized (LOCK) { return rainbowBrightness; } }
    public static void setRainbowBrightness(int v) { synchronized (LOCK) { rainbowBrightness = Math.max(0, Math.min(100, v)); } }

    private static java.nio.file.Path filePath() {
        java.nio.file.Path base = net.minecraft.client.Minecraft.getInstance()
                .gameDirectory.toPath()
                .resolve(vanita.client.EntryPoint.MOD_ID)
                .resolve("configs");
        return base.resolve("accent.json");
    }

    public static void load() {
        java.nio.file.Path path = filePath();
        if (!java.nio.file.Files.exists(path)) return;
        try (java.io.Reader r = java.nio.file.Files.newBufferedReader(path)) {
            com.google.gson.JsonObject obj = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
            synchronized (LOCK) {
                if (obj.has("rgba")) base = new Color(obj.get("rgba").getAsInt(), true);
                if (obj.has("rainbow")) rainbow = obj.get("rainbow").getAsBoolean();
                if (obj.has("hz")) rainbowHzPerSecond = Math.max(0f, obj.get("hz").getAsFloat());
                if (obj.has("saturation")) rainbowSaturation = Math.max(0, Math.min(100, obj.get("saturation").getAsInt()));
                if (obj.has("brightness")) rainbowBrightness = Math.max(0, Math.min(100, obj.get("brightness").getAsInt()));
            }
        } catch (Exception e) {
            vanita.client.impl.util.log.Log.error("Failed to load accent.json", e);
        }
    }

    public static void save() {
        java.nio.file.Path path = filePath();
        try {
            java.nio.file.Files.createDirectories(path.getParent());
            com.google.gson.JsonObject obj = new com.google.gson.JsonObject();
            synchronized (LOCK) {
                obj.addProperty("rgba", base.getRGB());
                obj.addProperty("rainbow", rainbow);
                obj.addProperty("hz", rainbowHzPerSecond);
                obj.addProperty("saturation", rainbowSaturation);
                obj.addProperty("brightness", rainbowBrightness);
            }
            try (java.io.Writer w = java.nio.file.Files.newBufferedWriter(path)) {
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj, w);
            }
        } catch (Exception e) {
            vanita.client.impl.util.log.Log.error("Failed to save accent.json", e);
        }
    }

    private AccentColor() {}

    static Color rainbowAt(float hue, int saturation100, int brightness100, int alpha) {
        float h = ((hue % 1.0f) + 1.0f) % 1.0f;
        float s = clamp01(saturation100 / 100.0f);
        float b = clamp01(brightness100 / 100.0f);
        int rgb = Color.HSBtoRGB(h, s, b);
        Color c = new Color(rgb);
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), clampByte(alpha));
    }

    static float advanceHue(float previousHue, double deltaSeconds, float hzPerSecond) {
        double advanced = previousHue + deltaSeconds * hzPerSecond;
        double wrapped = advanced - Math.floor(advanced);
        return (float) wrapped;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
