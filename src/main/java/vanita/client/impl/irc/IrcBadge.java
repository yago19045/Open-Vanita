package vanita.client.impl.irc;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/** The Vanita moon before a name: a glyph of the vanita:irc font for Components, the texture for the Nametags. */
public final class IrcBadge {
    public static final Identifier MOON = Identifier.fromNamespaceAndPath("vanita", "textures/client/icon/moon.png");
    /** Side of {@link #MOON} in pixels. */
    public static final int MOON_SIZE = 64;
    /** The moon in assets/vanita/font/irc.json. */
    public static final String GLYPH = "";
    static final Identifier FONT = Identifier.fromNamespaceAndPath("vanita", "irc");

    private IrcBadge() {}

    /** The moon glyph, a space, then {@code name}; the moon is a sibling, so the name's colour never tints it. */
    public static MutableComponent prefixed(Component name) {
        MutableComponent moon = Component.literal(GLYPH)
                .withStyle(style -> style.withFont(new FontDescription.Resource(FONT)));
        return Component.empty().append(moon).append(" ").append(name);
    }
}
