package vanita.client.impl.util.font;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Resolves configured font names against the font families available to the JVM. */
public final class SystemFontResolver {
    private final Map<String, String> familiesByLowerCaseName;

    public SystemFontResolver() {
        this(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
    }

    /**
     * Creates a resolver from a family snapshot. This keeps resolution deterministic in tests.
     */
    public SystemFontResolver(Collection<String> familyNames) {
        Objects.requireNonNull(familyNames, "familyNames");
        Map<String, String> families = new LinkedHashMap<>();
        for (String familyName : familyNames) {
            if (familyName != null && !familyName.isBlank()) {
                families.putIfAbsent(familyName.toLowerCase(Locale.ROOT), familyName);
            }
        }
        this.familiesByLowerCaseName = Map.copyOf(families);
    }

    public ResolvedFonts resolve(FontConfig config) {
        Objects.requireNonNull(config, "config");
        return resolve(config, Math.max(1, config.guiScale()));
    }

    /** The configured fonts at {@code scale} raster pixels per GUI unit. */
    public ResolvedFonts resolve(FontConfig config, float scale) {
        Objects.requireNonNull(config, "config");
        Font primary = createFont(resolveFamily(config.family()), config, scale);
        List<Font> fallbackFonts = new ArrayList<>();
        for (String family : familiesByLowerCaseName.values()) {
            if (!family.equalsIgnoreCase(primary.getName())) {
                fallbackFonts.add(createFont(family, config, scale));
            }
        }
        if (!Font.SANS_SERIF.equalsIgnoreCase(primary.getName())) {
            fallbackFonts.add(createFont(Font.SANS_SERIF, config, scale));
        }
        return new ResolvedFonts(primary, fallbackFonts);
    }

    public String resolveFamily(String requestedFamily) {
        String requested = familyNamed(requestedFamily);
        if (requested != null) {
            return requested;
        }
        String verdana = familyNamed("Verdana");
        return verdana != null ? verdana : Font.SANS_SERIF;
    }

    private String familyNamed(String family) {
        if (family == null) {
            return null;
        }
        return familiesByLowerCaseName.get(family.toLowerCase(Locale.ROOT));
    }

    private static Font createFont(String family, FontConfig config, float scale) {
        float pixelSize = (config.size() / 2.0f) * scale;
        return new Font(family, config.style().awtStyle(), 1).deriveFont(pixelSize);
    }

    public record ResolvedFonts(Font primary, List<Font> fallbacks) {
        public ResolvedFonts {
            Objects.requireNonNull(primary, "primary");
            fallbacks = List.copyOf(fallbacks);
        }

        public Font forCodePoint(int codePoint) {
            if (!Character.isValidCodePoint(codePoint) || primary.canDisplay(codePoint)) {
                return primary;
            }
            for (Font fallback : fallbacks) {
                if (fallback.canDisplay(codePoint)) {
                    return fallback;
                }
            }
            return primary;
        }
    }
}
