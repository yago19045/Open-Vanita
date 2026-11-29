package vanita.client.impl.util.render.chams;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.resources.Identifier;
import vanita.client.impl.modules.categories.render.Chams;
import vanita.client.impl.util.identifier.Identifiers;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The Chams render types, one per entity texture, pipeline variant and output (the main target or the
 * Bloom layer), built on first use. Client thread.
 *
 * <p>A RenderSetup no longer chooses its output target (OutputTarget is gone; the feature render phases pick the
 * target). The layer types are forced into the solid phase of ChamsBloom's order, which MixinPreparedFrame draws into
 * the layer. Under Improved Transparency every type is forced there too: a blending model otherwise lands in the OIT
 * phase, which throws for a render type without OIT pipelines.</p>
 */
public final class ChamsRenderTypes {
    /** Every distinct skin makes a key; past this many a cache starts over at the next frame. */
    private static final int CACHE_LIMIT = 1024;

    /** The seamless 128x128 grid, repeated over the model UV. */
    public static final Identifier SHINE_TEXTURE = Identifiers.of("textures/chams/shine.png");
    /** One matrix for every target, rebuilt from Speed and Spread each time a Shine render type is prepared. */
    private static final TextureTransform SHINE_TRANSFORM = new TextureTransform("vanita_shine", Chams::shineMatrix);

    /** @param extra the second skin layer is drawn (see {@link #hidesExtra}) */
    private record Key(Identifier texture, int pipeline, boolean layer, boolean solidPhase, boolean extra) {
    }

    private static final Map<Key, RenderType> FILL = new HashMap<>();
    private static final Map<Key, RenderType> SHINE = new HashMap<>();
    private static final Map<Key, RenderType> XQZ = new HashMap<>();
    /** The render types made without the second skin layer; MixinModelFeatureRenderer hides it for them. */
    private static final Set<RenderType> NO_EXTRA = Collections.newSetFromMap(new IdentityHashMap<>());
    private static boolean ready;
    private static boolean loggedBroken;
    private static Boolean shineAvailable;

    private ChamsRenderTypes() {}

    /** Start of the level extraction (LevelExtractor, before extractVisibleEntities): no entity gets a style this frame unless the module is on and every pipeline compiled. */
    public static void beginFrame(boolean active) {
        ready = active && compiled();
        // Only between frames: within one, a key keeps the render type the collector already holds.
        if (FILL.size() >= CACHE_LIMIT || SHINE.size() >= CACHE_LIMIT) {
            FILL.clear();
            SHINE.clear();
            NO_EXTRA.clear();
        }
        if (XQZ.size() >= CACHE_LIMIT) XQZ.clear();
    }

    public static boolean ready() {
        return ready;
    }

    /** Looked up once: without the texture the Shine is never drawn. */
    public static boolean shineAvailable() {
        if (shineAvailable == null) {
            shineAvailable = MC.getResourceManager().getResource(SHINE_TEXTURE).isPresent();
            if (!shineAvailable) Log.error("Chams shine texture {} is missing; Shine is not drawn", SHINE_TEXTURE);
        }
        return shineAvailable;
    }

    /** {@code layer} is for the Bloom layer instead of the main target. */
    public static RenderType fill(Identifier texture, int flags, boolean layer) {
        return cached(FILL, key(texture, ChamsStyle.pipelineIndex(flags), layer, flags), key -> RenderType.create(
                key.layer() ? "vanita_chams_fill_layer" : "vanita_chams_fill",
                phase(RenderSetup.builder(Pipelines.CHAMS_FILL.get(key.pipeline()))
                        .withTexture("Sampler0", key.texture())
                        .sortOnUpload(), key)
                        .createRenderSetup()));
    }

    /** The Shine has no Blend variant: it always adds. {@code layer} as in {@link #fill}. */
    public static RenderType shine(Identifier texture, int flags, boolean layer) {
        return cached(SHINE, key(texture, ChamsStyle.pipelineIndex(flags) & 3, layer, flags), key -> RenderType.create(
                key.layer() ? "vanita_chams_shine_layer" : "vanita_chams_shine",
                phase(RenderSetup.builder(Pipelines.CHAMS_SHINE.get(key.pipeline()))
                        .withTexture("Sampler0", key.texture())
                        .withTexture("ShineSampler", SHINE_TEXTURE, () -> RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR))
                        .setTextureTransform(SHINE_TRANSFORM)
                        .sortOnUpload(), key)
                        .createRenderSetup()));
    }

    /** XQZ: the entity's own model, lit like vanilla's translucent entity, through walls. The tint carries the Opacity. */
    public static RenderType xqz(Identifier texture) {
        return cached(XQZ, new Key(texture, 0, false, MC.gameRenderer.useImprovedTransparency(), true), key -> RenderType.create(
                "vanita_chams_xqz",
                phase(RenderSetup.builder(Pipelines.CHAMS_XQZ)
                        .withTexture("Sampler0", key.texture())
                        .useLightmap()
                        .useOverlay()
                        .sortOnUpload(), key)
                        .createRenderSetup()));
    }

    /** A Chams fill or shine made without the second skin layer (hat, jacket, sleeves, pants). */
    public static boolean hidesExtra(RenderType type) {
        return !NO_EXTRA.isEmpty() && NO_EXTRA.contains(type);
    }

    private static Key key(Identifier texture, int pipeline, boolean layer, int flags) {
        return new Key(texture, pipeline, layer, layer || MC.gameRenderer.useImprovedTransparency(), (flags & ChamsStyle.EXTRA) != 0);
    }

    private static RenderSetup.RenderSetupBuilder phase(RenderSetup.RenderSetupBuilder builder, Key key) {
        return key.solidPhase() ? builder.withForcedSolidModelPhase() : builder;
    }

    private static RenderType cached(Map<Key, RenderType> map, Key key, Function<Key, RenderType> factory) {
        RenderType type = map.get(key);
        if (type != null) return type;
        type = factory.apply(key);
        map.put(key, type);
        if (!key.extra()) NO_EXTRA.add(type);
        return type;
    }

    private static boolean compiled() {
        for (RenderPipeline pipeline : Pipelines.CHAMS_PIPELINES) {
            if (!Pipelines.compiles(pipeline)) {
                if (!loggedBroken) {
                    loggedBroken = true;
                    Log.error("Chams pipeline {} failed to compile; Chams stays off", pipeline.getLocation());
                }
                return false;
            }
        }
        return true;
    }
}
