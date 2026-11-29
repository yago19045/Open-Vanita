package vanita.client.impl.irc;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IrcBadgeTest {

    @Test
    void moonGlyphComesFirstInTheIrcFont() {
        MutableComponent badged = IrcBadge.prefixed(Component.literal("Steve"));
        Component moon = badged.getSiblings().get(0);
        assertEquals(IrcBadge.GLYPH, moon.getString());
        assertEquals(new FontDescription.Resource(IrcBadge.FONT), moon.getStyle().getFont());
    }

    @Test
    void keepsTheNameTextAfterASpace() {
        MutableComponent badged = IrcBadge.prefixed(Component.literal("Steve"));
        assertEquals(IrcBadge.GLYPH + " Steve", badged.getString());
        assertEquals(3, badged.getSiblings().size());
    }
}
