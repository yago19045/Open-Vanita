package vanita.client.impl.util.font;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.settings.Button;
import vanita.client.impl.gui.settings.ModuleButton;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class VanitaFontUsageTest {
    private static final Pattern DIRECT_MINECRAFT_FONT = Pattern.compile("\\b(?:mc|MC)\\.font\\b");

    @Test
    void clickGuiUsesClientFontManagerForDrawingAndMetrics() throws IOException {
        List<Path> offenders = findDirectMinecraftFontUses(Path.of("src/main/java/vanita/client/impl/gui"));

        assertEquals(List.of(), offenders);
    }

    @Test
    void hudUsesClientFontManagerForDrawingAndMetrics() throws IOException {
        List<Path> offenders = findDirectMinecraftFontUses(
                Path.of("src/main/java/vanita/client/impl/modules/categories/hud"));

        assertEquals(List.of(), offenders);
    }

    @Test
    void guiRowsExpandToFitActiveFontHeight() {
        var rowHeight = assertDoesNotThrow(() -> Button.class.getDeclaredMethod(
                "rowHeight", int.class, int.class, int.class));

        assertEquals(10, invokeRowHeight(rowHeight, 10, 9, 1));
        assertEquals(49, invokeRowHeight(rowHeight, 10, 48, 1));
        assertEquals(14, invokeRowHeight(rowHeight, 14, 9, 3));
    }

    @Test
    void moduleRowsPreserveVanillaHeightAtNegativeGuiOffsets() {
        assertEquals(10, ModuleButton.moduleRowHeight(-2, 9, 1));
        assertEquals(11, ModuleButton.moduleRowHeight(-1, 9, 2));
        assertEquals(49, ModuleButton.moduleRowHeight(-2, 48, 1));
    }

    private static int invokeRowHeight(java.lang.reflect.Method rowHeight,
                                       int configuredHeight, int fontHeight, int textOffset) {
        return assertDoesNotThrow(() -> (int) rowHeight.invoke(null, configuredHeight, fontHeight, textOffset));
    }

    private static List<Path> findDirectMinecraftFontUses(Path relativeDirectory) throws IOException {
        Path root = repositoryRoot();
        try (Stream<Path> sources = Files.walk(root.resolve(relativeDirectory))) {
            return sources.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> containsDirectMinecraftFontUse(path))
                    .map(root::relativize)
                    .sorted()
                    .toList();
        }
    }

    private static boolean containsDirectMinecraftFontUse(Path path) {
        try {
            return DIRECT_MINECRAFT_FONT.matcher(Files.readString(path)).find();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not inspect " + path, failure);
        }
    }

    private static Path repositoryRoot() {
        Path directory = Path.of("").toAbsolutePath();
        while (directory != null && !Files.isDirectory(directory.resolve("src/main/java"))) {
            directory = directory.getParent();
        }
        if (directory == null) {
            throw new IllegalStateException("Could not locate repository root from Gradle test directory");
        }
        return directory;
    }
}
