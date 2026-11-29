package vanita.client.impl.util.render.shader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageNamesTest {

    @Test
    void acceptsPlainPngNames() {
        assertTrue(ImageNames.isSafe("a.png"));
        assertTrue(ImageNames.isSafe("my image-1.png"));
        assertTrue(ImageNames.isSafe("image.png"));
    }

    /** ".PNG" is what Windows produces by default, and an unsafe name is rejected silently. */
    @Test
    void acceptsAnyCaseOfThePngExtension() {
        assertTrue(ImageNames.isSafe("Image.PNG"));
        assertTrue(ImageNames.isSafe("my image-1.PnG"));
    }

    @Test
    void rejectsPathsAndOtherFiles() {
        assertFalse(ImageNames.isSafe("../x.png"));
        assertFalse(ImageNames.isSafe("a/b.png"));
        assertFalse(ImageNames.isSafe("a\\b.png"));
        assertFalse(ImageNames.isSafe("x.jpg"));
        assertFalse(ImageNames.isSafe("x.JPG"));
        assertFalse(ImageNames.isSafe(".png"));
        assertFalse(ImageNames.isSafe("a..png"));
        assertFalse(ImageNames.isSafe(""));
        assertFalse(ImageNames.isSafe(null));
    }
}
