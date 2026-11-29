package vanita.client.impl.management.managers;

import com.mojang.blaze3d.font.GlyphProvider;
import net.minecraft.ChatFormatting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphStitcher;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.font.FontTexture;
import vanita.client.impl.modules.categories.client.FontModule;
import vanita.client.impl.util.font.AwtGlyphProvider;
import vanita.client.impl.util.font.FontConfig;
import vanita.client.impl.util.font.ShadowMode;
import vanita.client.impl.util.font.SystemFontResolver;
import vanita.client.impl.util.font.TextGlow;
import vanita.client.impl.util.font.TextPlacement;
import vanita.client.mixin.AbstractTextureAccessor;
import vanita.client.mixin.GlyphStitcherAccessor;

import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Owns Vanita's native font atlas. Drawing and measurement are client-thread operations. */
public final class ClientFontManager implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(ClientFontManager.class.getName());

    private final Minecraft minecraft = Minecraft.getInstance();
    private SystemFontResolver resolver;
    private FontConfig lastConfig;
    /** The raster for text at the GUI's own scale, which also measures all text. */
    private FontRaster base;
    /** Denser rasters for enlarged text, built the first time they're needed; a failed one maps to {@link #base}. */
    private final Map<Float, FontRaster> denserRasters = new HashMap<>();
    private boolean customActive;
    private boolean closed;
    private long generation;
    private final List<Runnable> retiredResources = new ArrayList<>();

    /** Snapshot settings and GUI scale on the client thread, including calls from config loading. */
    public void sync(FontModule module) {
        if (!minecraft.isSameThread()) {
            minecraft.execute(() -> sync(module));
            return;
        }
        if (closed || module == null) {
            customActive = false;
            return;
        }
        // Manager.init restores module state before Minecraft creates its window.  In that phase,
        // an enabled FontModule must remain vanilla until the first tick or draw can build its atlas.
        if (minecraft.getWindow() == null) {
            customActive = false;
            return;
        }

        FontConfig next = module.snapshot(minecraft.getWindow().getGuiScale());
        switch (FontManagerState.decide(module.isEnabled(), lastConfig, next, base != null)) {
            case KEEP -> {
                lastConfig = next;
                customActive = true;
            }
            case VANILLA -> customActive = false;
            case RELOAD -> reload(next);
        }
    }

    private void reload(FontConfig config) {
        requireClientThread();
        customActive = false;
        lastConfig = config;
        try {
            retireResources();
            if (resolver == null) resolver = new SystemFontResolver();
            base = buildRaster(config, config.antiAlias()
                    ? TextPlacement.baseOversample(config.guiScale(), config.size())
                    : Math.max(1, config.guiScale()));
            applySamplerFilter(config.antiAlias());
            customActive = true;
        } catch (RuntimeException | Error failure) {
            try {
                releaseResources();
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            // lastConfig + null customFont prevents retrying/logging this failure every tick.
            LOGGER.log(Level.WARNING, "Could not load Vanita font " + config + "; using Minecraft font", failure);
        }
    }

    private FontRaster buildRaster(FontConfig config, float oversample) {
        // Glyphs are rasterized oversample pixels per GUI unit; the glyph oversample maps them back.
        AwtGlyphProvider provider = new AwtGlyphProvider(resolver.resolve(config, oversample), oversample,
                config.antiAlias(), config.antiAlias() ? TextPlacement.effectOffset(config.guiScale()) : 1.0f);
        GlyphStitcher stitcher = null;
        FontSet fontSet = null;
        try {
            stitcher = new GlyphStitcher(minecraft.getTextureManager(),
                    Identifier.fromNamespaceAndPath("vanita", "font/custom_" + generation++));
            fontSet = new FontSet(stitcher);
            fontSet.reload(List.of(new GlyphProvider.Conditional(provider,
                    FontOption.Filter.ALWAYS_PASS)), Set.of());

            // Capture this generation so queued text cannot accidentally use a later FontSet.
            FontSet loadedSet = fontSet;
            Font font = new Font(new Font.Provider() {
                @Override
                public GlyphSource glyphs(FontDescription description) {
                    requireClientThread();
                    return loadedSet.source(false);
                }

                @Override
                public EffectGlyph effect() {
                    requireClientThread();
                    return loadedSet.whiteGlyph();
                }
            });
            return new FontRaster(oversample, provider, stitcher, fontSet, font);
        } catch (RuntimeException | Error failure) {
            try {
                closeResources(new FontRaster(oversample, provider, stitcher, fontSet, null));
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    /** The raster for text reaching the screen at {@code effective} pixels per font unit. */
    private FontRaster rasterFor(float effective) {
        if (!lastConfig.antiAlias()) return base;
        float oversample = TextPlacement.oversample(effective, lastConfig.guiScale(), lastConfig.size());
        return oversample <= base.oversample() ? base : denserRasters.computeIfAbsent(oversample, this::tryBuildRaster);
    }

    private FontRaster tryBuildRaster(float oversample) {
        try {
            FontRaster raster = buildRaster(lastConfig, oversample);
            applySamplerFilter(raster, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            return raster;
        } catch (RuntimeException | Error failure) {
            LOGGER.log(Level.WARNING, "Could not build Vanita font raster at " + oversample + "x", failure);
            return base;
        }
    }

    public Font activeFont() {
        requireClientThread();
        // A scale change can occur between ticks; rebuild before the next measurement or draw.
        sync(FontModule.INSTANCE);
        if (customActive && lastConfig != null) {
            applySamplerFilter(lastConfig.antiAlias());
        }
        return customActive ? base.font() : minecraft.font;
    }

    public boolean customActive() {
        activeFont();
        return customActive;
    }

    public int width(String text) {
        return activeFont().width(text) + widthOffset();
    }

    public int width(Component text) {
        return activeFont().width(text) + widthOffset();
    }

    public int width(FormattedCharSequence text) {
        return activeFont().width(text) + widthOffset();
    }

    public int height() {
        Font font = activeFont();
        return customActive ? base.provider().lineMetrics().height() + lastConfig.heightOffset() : font.lineHeight;
    }

    private int widthOffset() {
        return customActive ? lastConfig.widthOffset() : 0;
    }

    public void draw(GuiGraphicsExtractor graphics, String text, float x, float y, int color) {
        draw(graphics, text, x, y, color, true);
    }

    public void draw(GuiGraphicsExtractor graphics, String text, float x, float y, int color, boolean shadow) {
        draw(graphics, Component.literal(text), x, y, color, shadow);
    }

    public void draw(GuiGraphicsExtractor graphics, Component text, float x, float y, int color) {
        draw(graphics, text, x, y, color, true);
    }

    public void draw(GuiGraphicsExtractor graphics, Component text, float x, float y, int color, boolean shadow) {
        draw(graphics, text.getVisualOrderText(), x, y, color, shadow);
    }

    public void draw(GuiGraphicsExtractor graphics, FormattedCharSequence text, float x, float y, int color) {
        draw(graphics, text, x, y, color, true);
    }

    public void draw(GuiGraphicsExtractor graphics, FormattedCharSequence text, float x, float y, int color,
                     boolean shadow) {
        Font font = activeFont();
        if (customActive) {
            x += lastConfig.xOffset();
            y += lastConfig.yOffset() + base.provider().lineMetrics().drawOffset();
        }
        ShadowMode mode = shadowMode(shadow);
        if (mode == ShadowMode.Custom) {
            float offset = lastConfig.shadowOffset();
            drawPass(graphics, font, shadowText(text), x + offset, y + offset, darken(color), false);
        }
        drawPass(graphics, font, mode == ShadowMode.Default ? text : withoutShadow(text),
                x, y, color, mode == ShadowMode.Default);
    }

    private void drawPass(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text,
                          float x, float y, int color, boolean shadow) {
        // text takes integers; the pose preserves fractional positions and shadow offsets.
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(x, y);
            if (customActive) {
                font = rasterFor(TextPlacement.effectiveScale(graphics.pose(), lastConfig.guiScale())).font();
            }
            graphics.text(font, text, 0, 0, color, shadow);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    /** A blurred glow behind {@code text} as {@link #draw} would place it; only with the custom font. */
    public void drawGlow(GuiGraphicsExtractor graphics, String text, float x, float y, int argb, float radius) {
        activeFont();
        if (!customActive) return;
        String plain = ChatFormatting.stripFormatting(text);
        if (plain == null || plain.isBlank()) return;
        TextGlow.draw(graphics, base.provider().rasterizer(), plain, x + lastConfig.xOffset(),
                y + lastConfig.yOffset() + base.provider().lineMetrics().drawOffset(), radius, argb);
    }

    public void centered(GuiGraphicsExtractor graphics, String text, float x, float y, int color) {
        centered(graphics, text, x, y, color, true);
    }

    public void centered(GuiGraphicsExtractor graphics, String text, float x, float y, int color, boolean shadow) {
        draw(graphics, text, x - width(text) / 2.0f, y, color, shadow);
    }

    public void centered(GuiGraphicsExtractor graphics, Component text, float x, float y, int color) {
        centered(graphics, text, x, y, color, true);
    }

    public void centered(GuiGraphicsExtractor graphics, Component text, float x, float y, int color, boolean shadow) {
        draw(graphics, text, x - width(text) / 2.0f, y, color, shadow);
    }

    public void centered(GuiGraphicsExtractor graphics, FormattedCharSequence text, float x, float y, int color) {
        centered(graphics, text, x, y, color, true);
    }

    public void centered(GuiGraphicsExtractor graphics, FormattedCharSequence text, float x, float y, int color,
                         boolean shadow) {
        draw(graphics, text, x - width(text) / 2.0f, y, color, shadow);
    }

    /** Submit through this font's prepared glyphs; the vanilla collector's submitText uses Minecraft.font. */
    public void submitWorldText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
                                Font.DisplayMode displayMode, int color, int backgroundColor, int packedLight,
                                OrderedSubmitNodeCollector collector) {
        Font font = activeFont();
        if (customActive) {
            x += lastConfig.xOffset();
            y += lastConfig.yOffset() + base.provider().lineMetrics().drawOffset();
        }
        ShadowMode mode = shadowMode(shadow);
        if (mode == ShadowMode.Custom) {
            float offset = lastConfig.shadowOffset();
            submitPrepared(pose, font.prepareText(shadowText(text), x + offset, y + offset,
                    darken(color), false, false, 0), displayMode, packedLight, collector);
        }
        submitPrepared(pose, font.prepareText(mode == ShadowMode.Default ? text : withoutShadow(text),
                x, y, color, mode == ShadowMode.Default, false, backgroundColor), displayMode, packedLight, collector);
    }

    private static void submitPrepared(PoseStack pose, Font.PreparedText text, Font.DisplayMode displayMode,
                                       int packedLight, OrderedSubmitNodeCollector collector) {
        text.visit(new Font.GlyphVisitor() {
            @Override
            public void acceptGlyph(TextRenderable.Styled glyph) {
                submit(glyph);
            }

            @Override
            public void acceptEffect(TextRenderable effect) {
                submit(effect);
            }

            private void submit(TextRenderable renderable) {
                collector.submitCustomGeometry(pose, renderable.renderType(displayMode),
                        (snapshot, consumer) -> renderable.render(snapshot.pose(), consumer, packedLight, false));
            }
        });
    }

    private ShadowMode shadowMode(boolean shadow) {
        if (!shadow) return ShadowMode.None;
        return customActive ? lastConfig.shadowMode() : ShadowMode.Default;
    }

    static int darken(int argb) {
        return (argb & 0xFF000000) | ((argb & 0x00FCFCFC) >>> 2);
    }

    static FormattedCharSequence shadowText(FormattedCharSequence text) {
        return sink -> text.accept((index, style, codePoint) -> {
            TextColor color = style.getColor();
            if (color != null) style = style.withColor(darken(color.getValue()));
            return sink.accept(index, style.withoutShadow(), codePoint);
        });
    }

    static FormattedCharSequence withoutShadow(FormattedCharSequence text) {
        return sink -> text.accept((index, style, codePoint) ->
                sink.accept(index, style.withoutShadow(), codePoint));
    }

    @Override
    public void close() {
        if (!minecraft.isSameThread()) {
            minecraft.execute(this::close);
            return;
        }
        if (closed) return;
        closed = true;
        customActive = false;
        try {
            releaseResources();
        } catch (RuntimeException | Error failure) {
            LOGGER.log(Level.WARNING, "Could not close Vanita font resources", failure);
        } finally {
            releaseRetiredResources();
        }
    }

    /** Called at START_CLIENT_TICK, before the next frame renders, after prior rendering. */
    public void releaseRetiredResources() {
        requireClientThread();
        List<Runnable> pending = List.copyOf(retiredResources);
        retiredResources.clear();
        for (Runnable release : pending) {
            try {
                release.run();
            } catch (RuntimeException | Error failure) {
                LOGGER.log(Level.WARNING, "Could not close retired Vanita font resources", failure);
            }
        }
    }

    private void retireResources() {
        for (FontRaster raster : takeRasters()) {
            retiredResources.add(() -> closeResources(raster));
        }
    }

    private void releaseResources() {
        requireClientThread();
        for (FontRaster raster : takeRasters()) {
            closeResources(raster);
        }
    }

    private List<FontRaster> takeRasters() {
        List<FontRaster> rasters = new ArrayList<>();
        for (FontRaster raster : denserRasters.values()) {
            if (raster != base) rasters.add(raster);
        }
        denserRasters.clear();
        if (base != null) rasters.add(base);
        base = null;
        return rasters;
    }

    private void applySamplerFilter(boolean antiAlias) {
        GpuSampler sampler = antiAlias
                ? RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
                : RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
        applySamplerFilter(base, sampler);
        denserRasters.values().forEach(raster -> applySamplerFilter(raster, sampler));
    }

    private static void applySamplerFilter(FontRaster raster, GpuSampler sampler) {
        if (raster.stitcher() instanceof GlyphStitcherAccessor accessor) {
            for (FontTexture texture : accessor.getTextures()) {
                if (texture instanceof AbstractTextureAccessor texAcc) {
                    texAcc.setSampler(sampler);
                }
            }
        }
    }

    public boolean isCustomTexture(GpuTextureView view) {
        if (view == null || !customActive || base == null) return false;
        if (ownsTexture(base, view)) return true;
        for (FontRaster raster : denserRasters.values()) {
            if (ownsTexture(raster, view)) return true;
        }
        return false;
    }

    private static boolean ownsTexture(FontRaster raster, GpuTextureView view) {
        if (raster.stitcher() instanceof GlyphStitcherAccessor accessor) {
            for (FontTexture texture : accessor.getTextures()) {
                if (texture.getTextureView() == view) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void closeResources(FontRaster raster) {
        try {
            // FontSet owns its stitcher, but a constructor failure may leave only a stitcher.
            if (raster.fontSet() != null) raster.fontSet().close();
            else if (raster.stitcher() != null) raster.stitcher().close();
        } finally {
            // In 1.21.11 FontSet.close() only closes its stitcher, not the providers.
            raster.provider().close();
        }
    }

    /** One size of the font, {@code oversample} atlas pixels per GUI unit. */
    private record FontRaster(float oversample, AwtGlyphProvider provider, GlyphStitcher stitcher, FontSet fontSet,
                              Font font) {
    }

    private void requireClientThread() {
        if (!minecraft.isSameThread()) {
            throw new IllegalStateException("Vanita font rendering must run on the Minecraft client thread");
        }
    }
}
