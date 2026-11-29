package vanita.client.impl.gui.splash;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.util.ARGB;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryStack;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;

import java.nio.ByteBuffer;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The menu themes' animated backdrops (shaders/post/*_backdrop.fsh). Render thread.
 *
 * <p>{@link #draw} asks for a picture of a theme at some size and blits last frame's one into the GUI, and
 * GameRenderer calls {@link #renderPending} just before the GUI is drawn, so each shader runs once a frame. Several
 * pictures can be asked for in one frame (the title screen and the theme wheel's previews): each size and theme gets
 * its own target, freed once it has not been asked for in a while. A theme whose shader fails is off for the session
 * and {@link #draw} answers false for it, so the caller draws its plain gradient.</p>
 */
public final class MenuBackdrops {
    private static final int UBO_SIZE = 48;
    /** A picture not asked for in this many frames gives its target back. */
    private static final int IDLE_FRAMES = 120;
    /** How quickly the scene follows the cursor: the share of the way it closes per second, roughly. */
    private static final float MOUSE_EASE = 4f;
    private static final long START = System.nanoTime();

    private static final Map<String, Slot> SLOTS = new HashMap<>();
    private static final Set<MenuTheme> BROKEN = EnumSet.noneOf(MenuTheme.class);
    private static long frame;
    private static float mouseX = 0.5f, mouseY = 0.5f;
    private static long lastFrame;

    private MenuBackdrops() {}

    /** One picture: a theme at one size, with its target and settings. */
    private static final class Slot {
        final MenuTheme theme;
        final TextureTarget target;
        final GpuBuffer config;
        final boolean followMouse;
        float moonX, moonY, moonRadius;
        boolean pending, rendered;
        long used;

        Slot(MenuTheme theme, int w, int h, boolean followMouse) {
            this.theme = theme;
            this.followMouse = followMouse;
            this.target = new TextureTarget("vanita " + theme.name().toLowerCase(java.util.Locale.ROOT) + " backdrop", w, h, GpuFormat.RGBA8_UNORM, null);
            this.config = RenderSystem.getDevice().createBuffer(() -> "vanita menu backdrop",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UBO_SIZE);
        }

        void free() {
            target.destroyBuffers();
            config.close();
        }
    }

    /** The pipeline that draws {@code theme}'s backdrop. */
    static RenderPipeline pipeline(MenuTheme theme) {
        return switch (theme) {
            case FOREST -> Pipelines.TITLE_BACKDROP;
            case HORIZON -> Pipelines.HORIZON_BACKDROP;
            case ARCANE -> Pipelines.ARCANE_BACKDROP;
            case GLASS -> Pipelines.GLASS_BACKDROP;
        };
    }

    /**
     * Fills the GUI rectangle ({@code x}, {@code y}, {@code w}, {@code h}) with {@code theme}'s backdrop, rendered at
     * {@code res} times the screen's pixels (1 for the full screen, less for small previews). The moon's centre and
     * radius are in GUI units, so the sky glows around it. With {@code followMouse} off the scene holds still. False
     * when the backdrop is not available.
     */
    public static boolean draw(GuiGraphicsExtractor g, MenuTheme theme, int x, int y, int w, int h, float res,
                               float moonCx, float moonCy, float moonR, boolean followMouse) {
        return draw(g, theme, x, y, w, h, res, moonCx, moonCy, moonR, followMouse, 1f);
    }

    /** As {@link #draw(GuiGraphicsExtractor, MenuTheme, int, int, int, int, float, float, float, float, boolean)}, faded to {@code alpha}. */
    public static boolean draw(GuiGraphicsExtractor g, MenuTheme theme, int x, int y, int w, int h, float res,
                               float moonCx, float moonCy, float moonR, boolean followMouse, float alpha) {
        if (w <= 0 || h <= 0 || BROKEN.contains(theme)) return false;
        Slot slot;
        try {
            if (!Pipelines.compiles(pipeline(theme))) {
                fail(theme, null);
                return false;
            }
            RenderTarget main = MC.gameRenderer.mainRenderTarget();
            float pixelsPerUnit = main.width / (float) Math.max(1, g.guiWidth());
            int pw = Math.max(1, Math.round(w * pixelsPerUnit * res)), ph = Math.max(1, Math.round(h * pixelsPerUnit * res));
            String key = theme.name() + '|' + pw + 'x' + ph + '|' + followMouse;
            slot = SLOTS.get(key);
            if (slot == null) {
                slot = new Slot(theme, pw, ph, followMouse);
                SLOTS.put(key, slot);
            }
        } catch (Throwable t) {
            fail(theme, t);
            return false;
        }
        slot.moonX = (moonCx - x) / w;
        slot.moonY = 1f - (moonCy - y) / h;
        slot.moonRadius = moonR / h;
        slot.pending = true;
        slot.used = frame;
        // Nothing drawn into the target yet: the caller's plain gradient this one frame.
        if (!slot.rendered) return false;

        GpuTextureView view = slot.target.getColorTextureView();
        TextureSetup texture = TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        // Render targets are stored bottom row first: v runs upwards.
        g.guiRenderState.addGuiElement(new BlitRenderState(RenderPipelines.GUI_TEXTURED, texture, new Matrix3x2f(g.pose()),
                x, y, x + w, y + h, 0f, 1f, 1f, 0f, ARGB.white(alpha), g.scissorStack.peek()));
        return true;
    }

    /** Just before the GUI: draws every picture asked for this frame and frees the ones left unused. */
    public static void renderPending() {
        frame++;
        if (SLOTS.isEmpty()) return;
        followMouse();
        float seconds = (System.nanoTime() - START) / 1.0e9f;
        Iterator<Slot> it = SLOTS.values().iterator();
        while (it.hasNext()) {
            Slot slot = it.next();
            if (BROKEN.contains(slot.theme) || frame - slot.used > IDLE_FRAMES) {
                it.remove();
                free(slot);
                continue;
            }
            if (!slot.pending) continue;
            slot.pending = false;
            try {
                render(slot, seconds);
            } catch (Throwable t) {
                fail(slot.theme, t);
            }
        }
    }

    private static void render(Slot slot, float seconds) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        float mx = slot.followMouse ? mouseX : 0.5f, my = slot.followMouse ? mouseY : 0.5f;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, UBO_SIZE)
                    .putVec4(seconds, slot.target.width, slot.target.height, 0f)
                    .putVec4(slot.moonX, slot.moonY, slot.moonRadius, 0f)
                    .putVec4(mx, my, 0f, 0f)
                    .get();
            encoder.writeToBuffer(slot.config.slice(), data);
        }
        try (RenderPass pass = encoder.createRenderPass(() -> "vanita menu backdrop", slot.target.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline(slot.theme)));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("TitleConfig", slot.config);
            pass.draw(3, 1, 0, 0);
        }
        slot.rendered = true;
    }

    /** Eases the scene's cursor towards the real one, so the layers glide instead of jumping. */
    private static void followMouse() {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 1f : Math.min(0.1f, (now - lastFrame) / 1.0e9f);
        lastFrame = now;
        int w = Math.max(1, MC.getWindow().getWidth()), h = Math.max(1, MC.getWindow().getHeight());
        float tx = Math.clamp((float) (MC.mouseHandler.xpos() / w), 0f, 1f);
        float ty = 1f - Math.clamp((float) (MC.mouseHandler.ypos() / h), 0f, 1f);
        float k = 1f - (float) Math.exp(-MOUSE_EASE * dt);
        mouseX += (tx - mouseX) * k;
        mouseY += (ty - mouseY) * k;
    }

    private static void free(Slot slot) {
        try {
            slot.free();
        } catch (Throwable t) {
            Log.error("Menu backdrop target could not be freed: {}", t.toString());
        }
    }

    private static void fail(MenuTheme theme, Throwable t) {
        BROKEN.add(theme);
        if (t == null) Log.error("Menu backdrop pipeline {} failed to compile; {} is drawn plain", pipeline(theme).getLocation(), theme.getDisplayName());
        else Log.error("Menu backdrop " + theme.getDisplayName() + " failed; it is drawn plain", t);
    }
}
