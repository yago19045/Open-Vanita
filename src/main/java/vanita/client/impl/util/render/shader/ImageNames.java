package vanita.client.impl.util.render.shader;

import java.util.regex.Pattern;

/** Keeps the Shader's image setting to a plain PNG file name inside vanita/images. */
public final class ImageNames {

    /** The extension matches in any case — Windows writes ".PNG" — and nothing else is loosened. */
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9._ -]+\\.(?i:png)");

    private ImageNames() {}

    /** No separators, no "..", only a .png name. */
    public static boolean isSafe(String name) {
        return name != null && !name.contains("..") && SAFE.matcher(name).matches();
    }
}
