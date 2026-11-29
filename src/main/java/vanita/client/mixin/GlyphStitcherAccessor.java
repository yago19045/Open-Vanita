package vanita.client.mixin;

import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.gui.font.GlyphStitcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(GlyphStitcher.class)
public interface GlyphStitcherAccessor {
    @Accessor("textures")
    List<FontTexture> getTextures();
}
