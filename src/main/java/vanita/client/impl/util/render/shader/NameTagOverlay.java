package vanita.client.impl.util.render.shader;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vanita.client.impl.util.render.WorldToScreen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Nametags of Shader targets: taken out of the world pass during extraction and drawn in 2D
 * on top of the shader, the way vanilla draws them. Render thread only.
 */
public final class NameTagOverlay {

    /** Same world size as the vanilla nametag text. */
    private static final float BLOCKS_PER_TEXT_PIXEL = 0.025f;
    /**
     * Same clamp as the sibling Nametags module: a 2D overlay has no near-plane clipping to stop a tag
     * right next to the camera from growing past the screen, so the depth is floored here.
     */
    private static final float MIN_DEPTH = 1.0f;

    private record Tag(Component text, Vec3 position) {
    }

    private record Placed(Component text, Vector3f screen) {
    }

    private static final Comparator<Placed> FAR_FIRST = Comparator.comparingDouble((Placed p) -> p.screen().z).reversed();
    private static final List<Tag> TAGS = new ArrayList<>();

    private NameTagOverlay() {}

    /** Start of the level extraction (renderLevel, before extractVisibleEntities): last frame's tags are dropped. */
    public static void beginFrame() {
        TAGS.clear();
    }

    public static void add(Component text, Vec3 position) {
        TAGS.add(new Tag(text, position));
    }

    public static void draw(GuiGraphicsExtractor ctx) {
        if (TAGS.isEmpty()) return;
        List<Placed> placed = new ArrayList<>(TAGS.size());
        for (Tag tag : TAGS) {
            Optional<Vector3f> screen = WorldToScreen.projectToGui(tag.position());
            screen.ifPresent(at -> placed.add(new Placed(tag.text(), at)));
        }
        placed.sort(FAR_FIRST);
        Font font = MC.font;
        int background = (int) (MC.options.getBackgroundOpacity(0.25f) * 255f) << 24;
        // Frame-constant, so it is read once instead of per tag; guiUnitsPerBlock is k / depth.
        float unitsPerBlock = WorldToScreen.guiUnitsPerBlock(1f);
        for (Placed tag : placed) {
            float size = sizeFor(tag.screen().z, unitsPerBlock);
            int width = font.width(tag.text());
            int left = -width / 2;
            // left truncates; vanilla centres on -width / 2.0f, so the half unit odd widths lose
            // goes into the translate, where it is scaled with the rest of the tag.
            float centering = (-width / 2.0f - left) * size;
            ctx.pose().pushMatrix();
            ctx.pose().translate(tag.screen().x + centering, tag.screen().y);
            ctx.pose().scale(size, size);
            ctx.fill(left - 1, -1, left + width + 1, font.lineHeight, background);
            ctx.text(font, tag.text(), left, 0, 0xFFFFFFFF, false);
            ctx.pose().popMatrix();
        }
    }

    /**
     * GUI scale of a tag {@code depth} blocks from the camera. {@code unitsPerBlock} is
     * {@link WorldToScreen#guiUnitsPerBlock(float)} at one block: that method is
     * {@code m11 * guiScaledHeight * 0.5f / depth}, so its argument only ever divides, and the
     * frame-constant part can be read once per draw. {@link #MIN_DEPTH} floors the depth because a
     * 2D overlay has no near plane to stop a tag at the camera from growing past the screen.
     */
    static float sizeFor(float depth, float unitsPerBlock) {
        return BLOCKS_PER_TEXT_PIXEL * (unitsPerBlock / Math.max(MIN_DEPTH, depth));
    }
}
