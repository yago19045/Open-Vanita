package vanita.client.impl.gui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;
import vanita.client.impl.util.render.shader.EspUniforms;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Frosted glass: the first glass shape of a frame asks for one blurred copy of the screen, a quarter of its size;
 * GameRenderer calls {@link #renderPending} after the world and before the GUI, and every shape then samples that
 * one texture at its own place. Rounded corners are rows of strips, so no extra shader is needed. Once anything
 * fails the glass is off for the session and {@link #rounded} answers false. Client thread.
 */
public final class GlassBlur {
    private static final int DOWNSCALE = 4;
    private static final Vector4fc TRANSPARENT = new Vector4f(0f, 0f, 0f, 0f);

    private static TextureTarget first;
    private static TextureTarget second;
    private static GpuBuffer horizontal;
    private static GpuBuffer vertical;
    private static int stepWidth = -1;
    private static int stepHeight = -1;
    /** The frame's GuiGraphicsExtractor (a new one every frame) the blur was last asked for, and whether it can be made. */
    private static GuiGraphicsExtractor madeFor;
    private static boolean made;
    private static boolean broken;
    private static boolean pending;

    private GlassBlur() {}

    /** Blits the blurred screen behind the rounded rectangle (GUI units); {@code alpha} 0..255. */
    public static boolean rounded(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float radius, int alpha) {
        if (alpha <= 0) return true;
        GpuTextureView view = blurred(g);
        if (view == null) return false;
        int s = MC.getWindow().getGuiScale();
        int px = Math.round(x * s);
        int py = Math.round(y * s);
        int px2 = Math.round(x2 * s);
        int py2 = Math.round(y2 * s);
        if (px2 <= px || py2 <= py) return true;
        int rp = Math.max(0, Math.min(Math.round(radius * s), Math.min(px2 - px, py2 - py) / 2));

        g.pose().pushMatrix();
        g.pose().scale(1f / s, 1f / s);
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        g.pose().popMatrix();
        TextureSetup texture = TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        RenderTarget main = MC.gameRenderer.mainRenderTarget();
        float toU = s / (float) main.width;
        float toV = s / (float) main.height;
        int[] inset = insets(rp);
        for (int k = 0; k < rp; k++) {
            strip(g, texture, pose, px + inset[k], py + k, px2 - inset[k], py + k + 1, toU, toV, alpha);
            strip(g, texture, pose, px + inset[k], py2 - k - 1, px2 - inset[k], py2 - k, toU, toV, alpha);
        }
        strip(g, texture, pose, px, py + rp, px2, py2 - rp, toU, toV, alpha);
        return true;
    }

    /** Pixels each row of a {@code radiusPx} corner is cut in by, from the outer row inward. */
    static int[] insets(int radiusPx) {
        int[] out = new int[Math.max(0, radiusPx)];
        for (int k = 0; k < out.length; k++) {
            double dy = radiusPx - k - 0.5;
            out[k] = (int) Math.round(radiusPx - Math.sqrt(radiusPx * (double) radiusPx - dy * dy));
        }
        return out;
    }

    private static void strip(GuiGraphicsExtractor g, TextureSetup texture, Matrix3x2f pose, int x, int y, int x2, int y2,
                              float toU, float toV, int alpha) {
        if (x2 <= x || y2 <= y) return;
        Vector2f a = pose.transformPosition(x, y, new Vector2f());
        Vector2f b = pose.transformPosition(x2, y2, new Vector2f());
        // Render targets are stored bottom row first: v runs upwards. White tints nothing; only the alpha is used.
        g.guiRenderState.addGuiElement(new BlitRenderState(RenderPipelines.GUI_TEXTURED, texture, pose,
                x, y, x2, y2, a.x * toU, b.x * toU, 1f - a.y * toV, 1f - b.y * toV,
                (alpha << 24) | 0xFFFFFF, g.scissorStack.peek()));
    }

    private static GpuTextureView blurred(GuiGraphicsExtractor g) {
        if (broken) return null;
        if (g != madeFor) {
            madeFor = g;
            made = prepare();
        }
        return made ? second.getColorTextureView() : null;
    }

    private static boolean prepare() {
        try {
            if (!Pipelines.compiles(Pipelines.ESP_BLUR)) {
                fail(null);
                return false;
            }
            RenderTarget main = MC.gameRenderer.mainRenderTarget();
            int w = Math.max(1, main.width / DOWNSCALE);
            int h = Math.max(1, main.height / DOWNSCALE);
            if (first == null) first = new TextureTarget("vanita glass a", w, h, GpuFormat.RGBA8_UNORM, null);
            else if (first.width != w || first.height != h) first.resize(w, h);
            if (second == null) second = new TextureTarget("vanita glass b", w, h, GpuFormat.RGBA8_UNORM, null);
            else if (second.width != w || second.height != h) second.resize(w, h);
            if (w != stepWidth || h != stepHeight) {
                if (horizontal != null) horizontal.close();
                if (vertical != null) vertical.close();
                horizontal = step("vanita glass h", 1f / w, 0f);
                vertical = step("vanita glass v", 0f, 1f / h);
                stepWidth = w;
                stepHeight = h;
            }
            pending = true;
            return true;
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    /** After the world and before the GUI: two separable passes, twice, from the screen into the small targets. */
    public static void renderPending() {
        if (!pending) return;
        pending = false;
        try {
            GpuTextureView screen = MC.gameRenderer.mainRenderTarget().getColorTextureView();
            blur(screen, first, horizontal);
            blur(first.getColorTextureView(), second, vertical);
            blur(second.getColorTextureView(), first, horizontal);
            blur(first.getColorTextureView(), second, vertical);
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void blur(GpuTextureView source, RenderTarget dest, GpuBuffer stepBuffer) {
        Optional<Vector4fc> clearColor = Optional.of(TRANSPARENT);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "vanita glass blur", dest.getColorTextureView(), clearColor)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.ESP_BLUR));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("EspBlur", stepBuffer);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static GpuBuffer step(String label, float x, float y) {
        ByteBuffer data = ByteBuffer.allocateDirect(EspUniforms.BLUR_SIZE).order(ByteOrder.nativeOrder());
        EspUniforms.writeBlur(data, x, y);
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_UNIFORM, data);
    }

    private static void fail(Throwable t) {
        if (broken) return;
        broken = true;
        pending = false;
        if (t == null) Log.error("Glass blur pipeline {} failed to compile; the glass is off for this session", Pipelines.ESP_BLUR.getLocation());
        else Log.error("Glass blur failed; the glass is off for this session", t);
    }
}
