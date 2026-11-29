package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.network.chat.Component;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import javax.imageio.ImageIO;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's ExtraScreenshot: a screenshot also goes to your clipboard as an image (Copy), or is uploaded to Imgur and its
 * link put on your clipboard (Imgur). DeleteFile keeps it out of the screenshots folder. MixinScreenshot hands over
 * the image.
 */
@AutoService(Module.class)
public class ExtraScreenshot extends Module {
    public enum Mode { None, Copy, Imgur }

    public final EnumSetting<Mode> mode = enm("Mode", "Where the screenshot goes", Mode.Copy);
    public final BooleanSetting deleteFile = bool("DeleteFile", "Does not save the screenshot to the folder", () -> mode.get() != Mode.None, false);
    public final BooleanSetting sound = bool("Sound", "Plays a sound when you take one", false);
    public final SoundSetting path = register(new SoundSetting("Path", "The sound", "OriginalSounds/playerping")).in(sound);
    public final NumberSetting volume = num("Volume", "How loud", 0, 100, 100, 1, null, null).withSuffix("%").in(sound);

    private static final String IMGUR_CLIENT = "Client-ID e7c0b6a4c926098";
    private static final long IMGUR_COOLDOWN = 1500;
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private long lastUpload;

    public ExtraScreenshot() {
        super("ExtraScreenshot", "Copies your screenshots to the clipboard or uploads them to Imgur", Category.MISC);
        // Minecraft starts AWT headless, which has no clipboard; this only works before AWT first checks the flag.
        System.setProperty("java.awt.headless", "false");
    }

    private static ExtraScreenshot active() {
        // MixinScreenshot calls this on every screenshot, also before Manager.init(), when there are no modules yet
        if (Manager.MODULE == null) return null;
        ExtraScreenshot module = Manager.MODULE.get(ExtraScreenshot.class);
        return module != null && module.isEnabled() && module.mode.get() != Mode.None ? module : null;
    }

    /** MixinScreenshot: whether the screenshot should still be saved to the folder. */
    public static boolean keepsFile() {
        ExtraScreenshot module = active();
        return module == null || !module.deleteFile.get();
    }

    /** MixinScreenshot, on the render thread: copies the pixels, then copies or uploads them on the IO pool. */
    public static void capture(NativeImage image) {
        ExtraScreenshot module = active();
        if (module == null) return;
        if (module.mode.get() == Mode.Imgur) {
            long wait = IMGUR_COOLDOWN - (System.currentTimeMillis() - module.lastUpload);
            if (wait > 0) {
                ChatUtil.sendSilentMessage(Component.literal("Wait " + wait + "ms before uploading a screenshot").withStyle(ChatFormatting.YELLOW));
                return;
            }
            module.lastUpload = System.currentTimeMillis();
        }
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) copy.setRGB(x, y, image.getPixel(x, y));
        }
        module.ping();
        Mode mode = module.mode.get();
        Util.ioPool().execute(() -> {
            if (mode == Mode.Copy) copy(copy);
            else upload(copy);
        });
    }

    private static void copy(BufferedImage image) {
        try {
            if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("AWT is headless");
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageSelection(image), null);
            say(Component.literal("Copied screenshot to clipboard"));
        } catch (Exception e) {
            say(Component.literal("Failed to copy the screenshot").withStyle(ChatFormatting.RED));
        }
    }

    private static void upload(BufferedImage image) {
        say(Component.literal("Uploading screenshot..."));
        try {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(image, "png", png);
            String body = "image=" + URLEncoder.encode(Base64.getEncoder().encodeToString(png.toByteArray()), StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(new URI("https://api.imgur.com/3/image"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Authorization", IMGUR_CLIENT)
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            JsonObject json = JsonParser.parseString(HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body()).getAsJsonObject();
            if (!json.has("success") || !json.get("success").getAsBoolean() || !json.has("data")) throw new IllegalStateException("upload failed");
            JsonObject data = json.getAsJsonObject("data");
            if (!data.has("link")) throw new IllegalStateException("no link");
            String link = data.get("link").getAsString();
            MC.execute(() -> MC.keyboardHandler.setClipboard(link));
            say(Component.literal("Copied screenshot link"));
        } catch (Exception e) {
            say(Component.literal("Failed to upload screenshot to Imgur").withStyle(ChatFormatting.RED));
        }
    }

    private static void say(Component text) {
        MC.execute(() -> ChatUtil.sendSilentMessage(text));
    }

    private void ping() {
        if (!sound.get()) return;
        ClientSound s = path.getSound();
        if (s != null) SoundPlayer.play(s, volume.getFloat() / 100f, false);
    }

    private record ImageSelection(Image image) implements Transferable {
        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[]{DataFlavor.imageFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.imageFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) {
            return image;
        }
    }
}
