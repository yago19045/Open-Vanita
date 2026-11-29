package vanita.client.impl.gui;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.lwjgl.system.MemoryStack;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;

import java.nio.ByteBuffer;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The ClickGUI's liquid metal, drawn behind the enabled rows and the column titles. Client thread.
 *
 * <p>Same shape as the glass backdrop: the first rectangle of a frame only asks for the metal, GameRenderer calls
 * {@link #renderPending} after the world and before the GUI, and every rectangle then samples that one texture at
 * its own place on the screen, so the metal runs across the columns as a single surface. The target is half of
 * the screen: the folds are soft, and the sampler's linear filter smooths them. Once anything fails the metal is off
 * for the session and {@link #rect} answers false, so the caller draws its flat colour.</p>
 */
public final class LiquidMetal {
    private static final int UBO_SIZE = 32;

    private static TextureTarget target;
    private static GpuBuffer config;
    /** The frame's GuiGraphicsExtractor (a new one every frame) the metal was last asked for, and whether it can be made. */
    private static GuiGraphicsExtractor madeFor;
    private static boolean made;
    private static boolean broken;
    private static boolean pending;
    private static float tintR;
    private static float tintG;
    private static float tintB;
    private static float speed;
    /** The metal's own clock: it adds each frame's time times Speed, so changing Speed never makes it jump. */
    private static float seconds;
    private static long lastNanos;

    private LiquidMetal() {}

    /**
     * Fills the rectangle (GUI units) with the metal. {@code tint} is the colour it is made of (its alpha is
     * ignored), {@code alpha} how much of it shows, 0 to 255, {@code speed} how fast it flows. The first call of a
     * frame fixes the tint and the speed for the whole frame. False when the metal is not available.
     */
    public static boolean rect(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int tint, int alpha, float speed) {
        if (alpha <= 0) return true;
        GpuTextureView view = metal(g, tint, speed);
        if (view == null) return false;
        int s = MC.getWindow().getGuiScale();
        int px = Math.round(x * s);
        int py = Math.round(y * s);
        int px2 = Math.round(x2 * s);
        int py2 = Math.round(y2 * s);
        if (px2 <= px || py2 <= py) return true;

        g.pose().pushMatrix();
        g.pose().scale(1f / s, 1f / s);
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        g.pose().popMatrix();
        TextureSetup texture = TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        RenderTarget main = MC.gameRenderer.mainRenderTarget();
        float toU = s / (float) main.width;
        float toV = s / (float) main.height;
        Vector2f a = pose.transformPosition(px, py, new Vector2f());
        Vector2f b = pose.transformPosition(px2, py2, new Vector2f());
        // Render targets are stored bottom row first: v runs upwards. White tints nothing; only the alpha is used.
        g.guiRenderState.addGuiElement(new BlitRenderState(RenderPipelines.GUI_TEXTURED, texture, pose,
                px, py, px2, py2, a.x * toU, b.x * toU, 1f - a.y * toV, 1f - b.y * toV,
                (alpha << 24) | 0xFFFFFF, g.scissorStack.peek()));
        return true;
    }

    private static GpuTextureView metal(GuiGraphicsExtractor g, int tint, float flowSpeed) {
        if (broken) return null;
        if (g != madeFor) {
            madeFor = g;
            made = prepare(tint, flowSpeed);
        }
        return made ? target.getColorTextureView() : null;
    }

    private static boolean prepare(int tint, float flowSpeed) {
        try {
            if (!Pipelines.compiles(Pipelines.LIQUID_METAL)) {
                fail(null);
                return false;
            }
            RenderTarget main = MC.gameRenderer.mainRenderTarget();
            int w = Math.max(1, main.width / 2);
            int h = Math.max(1, main.height / 2);
            if (target == null) target = new TextureTarget("vanita liquid metal", w, h, GpuFormat.RGBA8_UNORM, null);
            else if (target.width != w || target.height != h) target.resize(w, h);
            if (config == null) {
                config = RenderSystem.getDevice().createBuffer(() -> "vanita liquid metal",
                        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UBO_SIZE);
            }
            tintR = ((tint >> 16) & 0xFF) / 255f;
            tintG = ((tint >> 8) & 0xFF) / 255f;
            tintB = (tint & 0xFF) / 255f;
            speed = flowSpeed;
            pending = true;
            return true;
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    /** After the world and before the GUI: draws the metal the frame's rectangles asked for. */
    public static void renderPending() {
        if (!pending) return;
        pending = false;
        try {
            long now = System.nanoTime();
            if (lastNanos != 0L) seconds += Math.min((now - lastNanos) / 1.0e9f, 0.25f) * speed;
            lastNanos = now;
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer data = Std140Builder.onStack(stack, UBO_SIZE)
                        .putVec4(tintR, tintG, tintB, 1f)
                        .putVec4(seconds, target.width, target.height, 0f)
                        .get();
                encoder.writeToBuffer(config.slice(), data);
            }
            try (RenderPass pass = encoder.createRenderPass(() -> "vanita liquid metal", target.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.LIQUID_METAL));
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("LiquidConfig", config);
                pass.draw(3, 1, 0, 0);
            }
        } catch (Throwable t) {
            // This frame's rectangles still sample the target, so it is released a frame later, on the next ask.
            broken = true;
            Log.error("Liquid metal failed; the GUI is drawn flat", t);
        }
    }

    private static void fail(Throwable t) {
        broken = true;
        pending = false;
        if (t == null) Log.error("Liquid metal pipeline {} failed to compile; the GUI is drawn flat", Pipelines.LIQUID_METAL.getLocation());
        else Log.error("Liquid metal failed; the GUI is drawn flat", t);
    }
}
