package vanita.client.impl.util.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShaderDefines;
import vanita.client.impl.util.identifier.Identifiers;
import vanita.client.impl.util.render.shader.SkyPreset;

import static net.minecraft.client.renderer.RenderPipelines.DEBUG_FILLED_SNIPPET;

public class Pipelines {
    static final RenderPipeline GLOBAL_QUADS_PIPELINE = RenderPipeline.builder(DEBUG_FILLED_SNIPPET)
            .withLocation(Identifiers.of("pipeline/global_fill_pipeline"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(Optional.empty())
            .build();

    public static final VertexFormat LINE_AA_VERTEX_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .build();

    /** Chams Blend: the source adds onto the destination colour; the destination alpha is left as it is. */
    public static final BlendFunction ADDITIVE = new BlendFunction(
            BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE);

    /** Chams Shine and bloom: a premultiplied source adds as it is; the destination alpha is left as it is. */
    public static final BlendFunction ADDITIVE_PREMULTIPLIED = new BlendFunction(
            BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE);

    /** HitParticles' orbs over everything: camera-facing quads the hit_orb shader rounds into a core or a glow. */
    /** {@code GUI_TEXT_GRAYSCALE} with a fragment shader that gives every pixel the glyph's exact coverage. */
    public static final RenderPipeline GUI_TEXT_COVERAGE = RenderPipeline.builder(RenderPipelines.GUI_TEXT_SNIPPET)
            .withLocation(Identifiers.of("pipeline/gui_text_coverage"))
            .withFragmentShader(Identifiers.of("core/gui_text_coverage"))
            .build();

    public static final RenderPipeline HIT_ORB = hitOrb("pipeline/hit_orb", false);

    /** HitParticles' orbs hidden behind the world (26.3 depth is reversed: nearer is greater, so GEQUAL). */
    public static final RenderPipeline HIT_ORB_DEPTH = hitOrb("pipeline/hit_orb_depth", true);

    /**
     * Tests against the model's depth without writing it, biased towards the camera so the edges stay on top of
     * their faces. 26.3 depth is reversed (nearer is greater), so the test is GEQUAL and the bias positive: the
     * (1, 1) of vanilla's lines_depth_bias, which is the previous Vanita bias with the sign flipped back.
     */
    private static final DepthStencilState LINE_DEPTH = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false, 1f, 1f);

    public static final RenderPipeline LINE_AA_PIPELINE = lineAa("pipeline/line_aa_pipeline", BlendFunction.TRANSLUCENT, null);
    public static final RenderPipeline LINE_AA_DEPTH_PIPELINE = lineAa("pipeline/line_aa_depth", BlendFunction.TRANSLUCENT, LINE_DEPTH);
    public static final RenderPipeline LINE_AA_ADDITIVE_PIPELINE = lineAa("pipeline/line_aa_additive", ADDITIVE, null);
    public static final RenderPipeline LINE_AA_DEPTH_ADDITIVE_PIPELINE = lineAa("pipeline/line_aa_depth_additive", ADDITIVE, LINE_DEPTH);

    /** Premultiplied source over the destination colour; the destination alpha is left as it is. */
    public static final BlendFunction PREMULTIPLIED_KEEP_ALPHA = new BlendFunction(
            BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ZERO, BlendFactor.ONE);

    private static final BindGroupLayout ESP_CONFIG_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ImageSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EspConfig", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout ESP_BLUR_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EspBlur", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout ESP_BLIT_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("GlowSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EspConfig", UniformType.UNIFORM_BUFFER)
            .build();

    /** Shader ESP: silhouette to fill and outline, straight onto the main target. */
    public static final RenderPipeline ESP_COMPOSITE = screenPass("pipeline/esp_composite", "post/esp_composite", ESP_CONFIG_LAYOUT)
            .withColorTargetState(new ColorTargetState(PREMULTIPLIED_KEEP_ALPHA))
            .build();

    /** Bloom's first pass, onto a cleared layer: the layer keeps the ESP alpha for the blur and the blit. */
    public static final RenderPipeline ESP_COMPOSITE_LAYER = screenPass("pipeline/esp_composite_layer", "post/esp_composite", ESP_CONFIG_LAYOUT)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .build();

    /** One gaussian direction; overwrites its target, no blend. */
    public static final RenderPipeline ESP_BLUR = screenPass("pipeline/esp_blur", "post/esp_blur", ESP_BLUR_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    /** Layer plus weighted glow onto the main target. */
    public static final RenderPipeline ESP_BLIT = screenPass("pipeline/esp_blit", "post/esp_blit", ESP_BLIT_LAYOUT)
            .withColorTargetState(new ColorTargetState(PREMULTIPLIED_KEEP_ALPHA))
            .build();

    private static final BindGroupLayout LIQUID_METAL_LAYOUT = BindGroupLayout.builder()
            .withUniform("LiquidConfig", UniformType.UNIFORM_BUFFER)
            .build();

    /** The ClickGUI's liquid metal, drawn over a whole small target; opaque, the rows blit it where they sit. */
    public static final RenderPipeline LIQUID_METAL = screenPass("pipeline/liquid_metal", "post/liquid_metal", LIQUID_METAL_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    private static final BindGroupLayout TITLE_BACKDROP_LAYOUT = BindGroupLayout.builder()
            .withUniform("TitleConfig", UniformType.UNIFORM_BUFFER)
            .build();

    /** The title screen's night forest, drawn over a whole screen-size target; opaque. */
    public static final RenderPipeline TITLE_BACKDROP = screenPass("pipeline/title_backdrop", "post/title_backdrop", TITLE_BACKDROP_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    public static final RenderPipeline HORIZON_BACKDROP = screenPass("pipeline/horizon_backdrop", "post/horizon_backdrop", TITLE_BACKDROP_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    public static final RenderPipeline ARCANE_BACKDROP = screenPass("pipeline/arcane_backdrop", "post/arcane_backdrop", TITLE_BACKDROP_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    public static final RenderPipeline GLASS_BACKDROP = screenPass("pipeline/glass_backdrop", "post/glass_backdrop", TITLE_BACKDROP_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    private static final BindGroupLayout SKY_LAYOUT = BindGroupLayout.builder()
            .withUniform("SkyConfig", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout SKY_BLIT_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    /** Skybox's shader drawn at a lower resolution, stretched over the main target. */
    public static final RenderPipeline SKY_BLIT = screenPass("pipeline/sky_blit", "post/sky_blit", SKY_BLIT_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    /** One full-screen pipeline per Skybox shader; nothing compiles until a preset is first drawn. */
    private static final Map<SkyPreset, RenderPipeline> SKY_PRESETS = skyPresets();

    public static RenderPipeline sky(SkyPreset preset) {
        return SKY_PRESETS.get(preset);
    }

    /** Declared after every ESP pipeline above, which must already be initialised. */
    public static final List<RenderPipeline> ESP_PIPELINES = List.of(ESP_COMPOSITE, ESP_COMPOSITE_LAYER, ESP_BLUR, ESP_BLIT);

    /** Chams Fill, indexed by ChamsStyle.pipelineIndex: bit 1 cull, bit 2 XQZ, bit 4 Blend. */
    public static final List<RenderPipeline> CHAMS_FILL = chamsFill();

    /** The Shine texture, bound after the entity texture that cuts the holes. */
    private static final BindGroupLayout SHINE_SAMPLER_LAYOUT = BindGroupLayout.builder()
            .withUniform("ShineSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    /** Chams Shine, indexed by ChamsStyle.pipelineIndex & 3: bit 1 cull, bit 2 XQZ. Always additive. */
    public static final List<RenderPipeline> CHAMS_SHINE = chamsShine();

    /**
     * Chams XQZ: vanilla's ENTITY_TRANSLUCENT (same shaders, defines and layouts), with no depth test and no depth
     * write, so the entity's own model shows through walls.
     */
    public static final RenderPipeline CHAMS_XQZ = throughWalls(RenderPipelines.ENTITY_TRANSLUCENT, "pipeline/chams_xqz");

    private static final BindGroupLayout CHAMS_BLOOM_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("GlowSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ChamsBloom", UniformType.UNIFORM_BUFFER)
            .build();

    /** Chams Bloom: the blurred layer, weighted by Factor and Overlap, added onto the main target. */
    public static final RenderPipeline CHAMS_BLOOM_BLIT = screenPass("pipeline/chams_bloom_blit", "post/chams_bloom_blit", CHAMS_BLOOM_LAYOUT)
            .withColorTargetState(new ColorTargetState(ADDITIVE_PREMULTIPLIED))
            .build();

    private static final BindGroupLayout MOTION_BLUR_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("MotionBlurConfig", UniformType.UNIFORM_BUFFER)
            .build();

    /** MotionBlur: a copy of the frame smeared along each pixel's motion, overwriting the main target. */
    public static final RenderPipeline MOTION_BLUR = screenPass("pipeline/motion_blur", "post/motion_blur", MOTION_BLUR_LAYOUT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    /**
     * Every pipeline the Chams draws with, checked together before anything is drawn. Declared after every
     * pipeline it lists, which must already be initialised.
     */
    public static final List<RenderPipeline> CHAMS_PIPELINES = chamsPipelines();

    /**
     * Ambience Gamma's lightmap: vanilla's LIGHTMAP pipeline with Vanita's lightmap_fullbright fragment shader,
     * which gates Darkness and boss darkening on the dimension's ambient light instead of the raised one.
     */
    public static final RenderPipeline LIGHTMAP_FULLBRIGHT = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifiers.of("pipeline/lightmap_fullbright"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifiers.of("core/lightmap_fullbright"))
            .withBindGroupLayout(BindGroupLayouts.LIGHTMAP_INFO)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    /**
     * Whether {@code pipeline} compiles, compiling it on first use. 26.3 has no precompilePipeline: the pipeline
     * cache compiles lazily and answers null for a pipeline that failed.
     */
    public static boolean compiles(RenderPipeline pipeline) {
        try {
            return RenderSystem.getCompiledPipelineNullable(pipeline) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The LINE_AA variant: {@code depth} tests against the target's depth, {@code additive} adds instead of mixing. */
    public static RenderPipeline linePipeline(boolean depth, boolean additive) {
        if (depth) return additive ? LINE_AA_DEPTH_ADDITIVE_PIPELINE : LINE_AA_DEPTH_PIPELINE;
        return additive ? LINE_AA_ADDITIVE_PIPELINE : LINE_AA_PIPELINE;
    }

    /**
     * Vanita's anti-aliased lines. With {@code depth} null they draw over everything; otherwise they test against
     * the model's depth with it, without writing it.
     */
    private static RenderPipeline lineAa(String location, BlendFunction blend, DepthStencilState depth) {
        return RenderPipeline.builder(DEBUG_FILLED_SNIPPET)
                .withLocation(Identifiers.of(location))
                .withVertexShader(Identifiers.of("core/rendertype_lines_aa"))
                .withFragmentShader(Identifiers.of("core/rendertype_lines_aa"))
                .withVertexBinding(0, LINE_AA_VERTEX_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(blend))
                .withCull(false)
                .withDepthStencilState(Optional.ofNullable(depth))
                .build();
    }

    /** Premultiplied colour added onto the target, never writing depth; {@code depth} tests against the world's. */
    private static RenderPipeline hitOrb(String location, boolean depth) {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifiers.of(location))
                .withVertexShader(Identifiers.of("core/hit_orb"))
                .withFragmentShader(Identifiers.of("core/hit_orb"))
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(ADDITIVE_PREMULTIPLIED))
                .withCull(false)
                .withDepthStencilState(depth
                        ? Optional.of(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                        : Optional.empty())
                .build();
    }

    /** Full-screen triangle with vanilla's screenquad vertex shader, no vertex buffer and no depth. */
    private static RenderPipeline.Builder screenPass(String location, String fragment, BindGroupLayout layout) {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifiers.of(location))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Identifiers.of(fragment))
                .withBindGroupLayout(layout)
                .withDepthStencilState(Optional.empty())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
    }

    /**
     * Entity-format quads over the model, never writing depth (26.3 depth is reversed: nearer is greater, so the
     * model test is GEQUAL). Bit 1 of {@code index} turns culling on, bit 2 ignores depth (XQZ).
     * {@code extra} adds samplers and uniforms after Sampler0.
     */
    private static RenderPipeline chamsPipeline(String shader, int index, BlendFunction blend, BindGroupLayout... extra) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifiers.of("pipeline/" + shader + "_" + index))
                .withVertexShader(Identifiers.of("core/" + shader))
                .withFragmentShader(Identifiers.of("core/" + shader))
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withCull((index & 1) != 0)
                .withDepthStencilState(new DepthStencilState(
                        (index & 2) != 0 ? CompareOp.ALWAYS_PASS : CompareOp.GREATER_THAN_OR_EQUAL, false))
                .withColorTargetState(new ColorTargetState(blend));
        for (BindGroupLayout layout : extra) builder = builder.withBindGroupLayout(layout);
        return builder.build();
    }

    /** A copy of {@code source} that ignores depth: same shaders, defines, layouts, vertex format and colour targets. */
    private static RenderPipeline throughWalls(RenderPipeline source, String location) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(Identifiers.of(location))
                .withVertexShader(source.getShaders().get(ShaderType.VERTEX))
                .withFragmentShader(source.getShaders().get(ShaderType.FRAGMENT));
        ShaderDefines defines = source.getShaderDefines();
        for (Map.Entry<String, String> define : defines.values().entrySet()) {
            String value = define.getValue();
            builder = value.contains(".") || value.contains("e")
                    ? builder.withShaderDefine(define.getKey(), Float.parseFloat(value))
                    : builder.withShaderDefine(define.getKey(), Integer.parseInt(value));
        }
        for (String flag : defines.flags()) builder = builder.withShaderDefine(flag);
        for (BindGroupLayout layout : source.getBindGroupLayouts()) builder = builder.withBindGroupLayout(layout);
        List<VertexFormat> bindings = source.getVertexFormatBindings();
        for (int i = 0; i < bindings.size(); i++) builder = builder.withVertexBinding(i, bindings.get(i));
        List<ColorTargetState> targets = source.getColorTargetStates();
        for (int i = 0; i < targets.size(); i++) builder = builder.withColorTargetState(i, targets.get(i));
        return builder
                .withPrimitiveTopology(source.getPrimitiveTopology())
                .withPolygonMode(source.getPolygonMode())
                .withPushConstantSize(source.pushConstantSize())
                .withCull(false)
                .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
                .build();
    }

    private static Map<SkyPreset, RenderPipeline> skyPresets() {
        Map<SkyPreset, RenderPipeline> pipelines = new EnumMap<>(SkyPreset.class);
        for (SkyPreset preset : SkyPreset.values()) {
            pipelines.put(preset, screenPass("pipeline/sky_" + preset.file(), "post/sky/" + preset.file(), SKY_LAYOUT)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .build());
        }
        return pipelines;
    }

    private static List<RenderPipeline> chamsFill() {
        List<RenderPipeline> pipelines = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            pipelines.add(chamsPipeline("chams_fill", i, (i & 4) != 0 ? ADDITIVE : BlendFunction.TRANSLUCENT));
        }
        return List.copyOf(pipelines);
    }

    private static List<RenderPipeline> chamsShine() {
        List<RenderPipeline> pipelines = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            pipelines.add(chamsPipeline("chams_shine", i, ADDITIVE_PREMULTIPLIED, SHINE_SAMPLER_LAYOUT));
        }
        return List.copyOf(pipelines);
    }

    private static List<RenderPipeline> chamsPipelines() {
        List<RenderPipeline> pipelines = new ArrayList<>(CHAMS_FILL);
        pipelines.addAll(List.of(LINE_AA_PIPELINE, LINE_AA_DEPTH_PIPELINE, LINE_AA_ADDITIVE_PIPELINE, LINE_AA_DEPTH_ADDITIVE_PIPELINE));
        pipelines.addAll(CHAMS_SHINE);
        pipelines.add(CHAMS_XQZ);
        pipelines.addAll(List.of(ESP_BLUR, CHAMS_BLOOM_BLIT));
        return List.copyOf(pipelines);
    }
}
