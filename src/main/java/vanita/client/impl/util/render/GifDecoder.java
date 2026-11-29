package vanita.client.impl.util.render;

import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Reads every frame of an animated GIF as a full ARGB picture. A GIF frame only holds what changed, at an offset,
 * so each one is painted over the canvas left by the one before, after that one's disposal is applied.
 */
public final class GifDecoder {

    /** Browsers play a 0 or 10 ms delay at 100 ms; so does this. */
    private static final int MIN_DELAY_MS = 20;
    private static final int DEFAULT_DELAY_MS = 100;

    /** One full frame per entry of {@code frames}, {@code width * height} ARGB pixels, row by row. */
    public record Gif(int width, int height, List<int[]> frames, int[] delaysMs) {
        public int totalMs() {
            int total = 0;
            for (int delay : delaysMs) total += delay;
            return total;
        }
    }

    private GifDecoder() {}

    public static Gif read(Path file) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            if (in == null) throw new IOException("cannot open " + file);
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) throw new IOException("no GIF reader");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false);
                return decode(reader);
            } finally {
                reader.dispose();
            }
        }
    }

    /** {@link #read(Path)} from a stream, such as a GIF inside the mod's jar. */
    public static Gif read(java.io.InputStream stream) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(stream)) {
            if (in == null) throw new IOException("cannot open the GIF stream");
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) throw new IOException("no GIF reader");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false);
                return decode(reader);
            } finally {
                reader.dispose();
            }
        }
    }

    private static Gif decode(ImageReader reader) throws IOException {
        int count = reader.getNumImages(true);
        if (count <= 0) throw new IOException("no frames");

        // The canvas size is in the stream header; a broken one falls back to the largest frame.
        int width = 0, height = 0;
        Node screen = child(reader.getStreamMetadata(), "LogicalScreenDescriptor");
        if (screen != null) {
            width = attr(screen, "logicalScreenWidth", 0);
            height = attr(screen, "logicalScreenHeight", 0);
        }
        List<BufferedImage> images = new ArrayList<>();
        List<Node> descriptors = new ArrayList<>();
        List<Node> controls = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BufferedImage image = reader.read(i);
            IIOMetadata meta = reader.getImageMetadata(i);
            Node descriptor = child(meta, "ImageDescriptor");
            images.add(image);
            descriptors.add(descriptor);
            controls.add(child(meta, "GraphicControlExtension"));
            int left = descriptor == null ? 0 : attr(descriptor, "imageLeftPosition", 0);
            int top = descriptor == null ? 0 : attr(descriptor, "imageTopPosition", 0);
            if (screen == null || width <= 0 || height <= 0) {
                width = Math.max(width, left + image.getWidth());
                height = Math.max(height, top + image.getHeight());
            }
        }

        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        List<int[]> frames = new ArrayList<>(count);
        int[] delays = new int[count];
        for (int i = 0; i < count; i++) {
            Node descriptor = descriptors.get(i);
            Node control = controls.get(i);
            int left = descriptor == null ? 0 : attr(descriptor, "imageLeftPosition", 0);
            int top = descriptor == null ? 0 : attr(descriptor, "imageTopPosition", 0);
            String disposal = control == null ? "none" : control.getAttributes().getNamedItem("disposalMethod").getNodeValue();
            int delay = control == null ? 0 : attr(control, "delayTime", 0) * 10;
            delays[i] = delay < MIN_DELAY_MS ? DEFAULT_DELAY_MS : delay;

            BufferedImage before = "restoreToPrevious".equals(disposal) ? copy(canvas) : null;
            BufferedImage image = images.get(i);
            Graphics2D g = canvas.createGraphics();
            g.drawImage(image, left, top, null);
            g.dispose();
            frames.add(canvas.getRGB(0, 0, width, height, null, 0, width));

            if ("restoreToBackgroundColor".equals(disposal)) {
                // Background means see-through here: the HUD has nothing behind the GIF.
                Graphics2D clear = canvas.createGraphics();
                clear.setComposite(AlphaComposite.Clear);
                clear.fillRect(left, top, image.getWidth(), image.getHeight());
                clear.dispose();
            } else if (before != null) {
                canvas = before;
            }
        }
        return new Gif(width, height, frames, delays);
    }

    private static BufferedImage copy(BufferedImage image) {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static Node child(IIOMetadata meta, String name) {
        if (meta == null) return null;
        for (String format : new String[]{"javax_imageio_gif_image_1.0", "javax_imageio_gif_stream_1.0"}) {
            Node root;
            try {
                root = meta.getAsTree(format);
            } catch (IllegalArgumentException wrongFormat) {
                continue;
            }
            for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (node.getNodeName().equals(name)) return node;
            }
        }
        return null;
    }

    private static int attr(Node node, String name, int fallback) {
        NamedNodeMap attributes = node.getAttributes();
        Node value = attributes == null ? null : attributes.getNamedItem(name);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.getNodeValue());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
