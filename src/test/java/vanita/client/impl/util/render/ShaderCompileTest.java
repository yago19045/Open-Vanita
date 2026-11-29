package vanita.client.impl.util.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.ShadercIncludeResolve;
import org.lwjgl.util.shaderc.ShadercIncludeResult;
import org.lwjgl.util.shaderc.ShadercIncludeResultRelease;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

/**
 * Compiles every Vanita shader the way 26.3 does (renderpearl's GlslCompiler: shaderc to SPIR-V for Vulkan 1.2,
 * auto-bound uniforms, no optimisation, {@code <namespace:path>} includes from shaders/include, and the
 * RENDERPEARL_DEPTH_IS_ZERO_TO_ONE macro on devices with a 0..1 depth range), then repeats the interface checks
 * renderpearl's PipelineBuilder makes when it links a pipeline from the SPIR-V reflection: every vertex input names
 * an element of the pipeline's vertex format, every fragment input has a vertex output at its location with the
 * same type, and every uniform is one the pipeline's bind group layouts declare. Headless: no GPU or window.
 */
class ShaderCompileTest {
    private static final List<String> SCREEN_QUAD = List.of();
    private static final Set<String> GLOBALS = Set.of("Globals");
    private static final Set<String> MATRICES = Set.of("Globals", "Projection", "DynamicTransforms");

    /** Each Vanita program as Pipelines builds it: shaders, vertex format and the uniforms its layouts declare. */
    private record Program(String vertex, String fragment, List<String> attributes, Set<String> uniforms, String define) {
        Program(String vertex, String fragment, List<String> attributes, Set<String> uniforms) {
            this(vertex, fragment, attributes, uniforms, null);
        }
    }

    private static List<Program> programs() {
        List<String> lineAa = List.of("Position", "Color", "UV0");
        List<String> entity = names(DefaultVertexFormat.ENTITY);
        List<String> positionTexColor = names(DefaultVertexFormat.POSITION_TEX_COLOR);
        return List.of(
                new Program("vanita:core/rendertype_lines_aa", "vanita:core/rendertype_lines_aa", lineAa, MATRICES),
                new Program("vanita:core/hit_orb", "vanita:core/hit_orb", positionTexColor, MATRICES),
                new Program("minecraft:core/text", "vanita:core/gui_text_coverage", positionTexColor,
                        plus(MATRICES, "Sampler0"), "IS_GUI"),
                new Program("vanita:core/chams_fill", "vanita:core/chams_fill", entity, plus(MATRICES, "Sampler0")),
                new Program("vanita:core/chams_shine", "vanita:core/chams_shine", entity, plus(MATRICES, "Sampler0", "ShineSampler")),
                screen("vanita:core/lightmap_fullbright", "LightmapInfo"),
                screen("vanita:post/esp_composite", "InSampler", "ImageSampler", "EspConfig"),
                screen("vanita:post/esp_blur", "InSampler", "EspBlur"),
                screen("vanita:post/esp_blit", "InSampler", "GlowSampler", "EspConfig"),
                screen("vanita:post/chams_bloom_blit", "InSampler", "GlowSampler", "ChamsBloom"),
                screen("vanita:post/motion_blur", "InSampler", "DepthSampler", "MotionBlurConfig"),
                screen("vanita:post/liquid_metal", "LiquidConfig"),
                screen("vanita:post/sky_blit", "InSampler"),
                screen("vanita:post/title_backdrop", "TitleConfig"),
                screen("vanita:post/horizon_backdrop", "TitleConfig"),
                screen("vanita:post/arcane_backdrop", "TitleConfig"),
                screen("vanita:post/glass_backdrop", "TitleConfig"),
                screen("vanita:post/sky/aurora", "SkyConfig"),
                screen("vanita:post/sky/blurple_aurora", "SkyConfig"),
                screen("vanita:post/sky/rainbow_aurora", "SkyConfig"),
                screen("vanita:post/sky/crimson_aurora", "SkyConfig"),
                screen("vanita:post/sky/poison_fog", "SkyConfig"),
                screen("vanita:post/sky/galactic_nebula", "SkyConfig"),
                screen("vanita:post/sky/volcanic_nebula", "SkyConfig"),
                screen("vanita:post/sky/atmosphere", "SkyConfig"),
                screen("vanita:post/sky/red_purple", "SkyConfig"),
                screen("vanita:post/sky/clouds", "SkyConfig"),
                screen("vanita:post/sky/fractal", "SkyConfig"));
    }

    @Test
    void everyProgramCompilesAndLinksForBothDepthRanges() {
        List<String> failures = new ArrayList<>();
        for (boolean zeroToOne : new boolean[]{false, true}) {
            for (Program program : programs()) {
                try {
                    link(program, zeroToOne);
                } catch (Exception | AssertionError e) {
                    failures.add((zeroToOne ? "[0..1] " : "[-1..1] ") + program.fragment() + ": " + e.getMessage());
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    @Test
    void everyVanitaShaderFileBelongsToAProgram() throws IOException, URISyntaxException {
        Path root = Path.of(ShaderCompileTest.class.getResource("/assets/vanita/shaders").toURI());
        Set<String> files = new TreeSet<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile).forEach(p -> files.add(root.relativize(p).toString().replace('\\', '/')));
        }
        Set<String> covered = new TreeSet<>();
        for (Program program : programs()) {
            if (program.vertex().startsWith("vanita:")) covered.add(program.vertex().substring(7) + ".vsh");
            covered.add(program.fragment().substring(7) + ".fsh");
        }
        assertEquals(covered, files);
    }

    @Test
    void reportsACompileError() {
        // The gate is only worth something if a broken shader fails it: a 1.21.11-style location-less output.
        String broken = "#version 330\nout vec4 fragColor;\nvoid main() { fragColor = vec4(1.0); }\n";
        Exception e = assertThrows(Exception.class, () -> compile("test:broken", broken, ShaderType.FRAGMENT, false).close());
        assertTrue(e.getMessage().contains("location"), e.getMessage());
    }

    private static void link(Program program, boolean zeroToOne) throws Exception {
        String vertexSource = source(program.vertex(), ShaderType.VERTEX);
        if (program.define() != null) {
            vertexSource = vertexSource.replaceFirst("(#extension[^\\n]*\\n)", "$1#define " + program.define() + "\n");
        }
        try (SpvModule vertex = compile(program.vertex(), vertexSource, ShaderType.VERTEX, zeroToOne);
             SpvModule fragment = compile(program.fragment(), source(program.fragment(), ShaderType.FRAGMENT), ShaderType.FRAGMENT, zeroToOne)) {
            SpvModule.Reflection vs = vertex.reflect();
            SpvModule.Reflection fs = fragment.reflect();
            for (SpvModule.Reflection.InterfaceVariable input : vs.inputs()) {
                assertTrue(program.attributes().contains(input.name()),
                        "vertex input " + input.name() + " is not in the vertex format " + program.attributes());
            }
            Map<Integer, SpvModule.Reflection.InterfaceVariable> outputs = new HashMap<>();
            for (SpvModule.Reflection.InterfaceVariable output : vs.outputs()) outputs.put(output.location(), output);
            for (SpvModule.Reflection.InterfaceVariable input : fs.inputs()) {
                SpvModule.Reflection.InterfaceVariable output = outputs.get(input.location());
                assertNotNull(output, "no vertex output at location " + input.location() + " for " + input.name());
                assertEquals(output.type().baseType(), input.type().baseType(), "base type at location " + input.location());
                assertEquals(output.type().vectorSize(), input.type().vectorSize(), "vector size at location " + input.location());
            }
            for (SpvModule.Reflection reflection : List.of(vs, fs)) {
                for (SpvModule.Reflection.Descriptor descriptor : reflection.descriptors()) {
                    assertTrue(program.uniforms().contains(descriptor.name()),
                            "uniform " + descriptor.name() + " is not in the pipeline's layouts " + program.uniforms());
                }
            }
        }
    }

    /** renderpearl GlslCompiler.compileToSpv with createBaseShaderOptions, minus the GPU-dependent macros. */
    private static SpvModule compile(String id, String source, ShaderType type, boolean zeroToOne) throws Exception {
        List<ByteBuffer> buffers = new ArrayList<>();
        List<ShadercIncludeResult> results = new ArrayList<>();
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try (ShadercIncludeResolve resolve = ShadercIncludeResolve.create((userData, requested, includeType, requesting, depth) -> {
                 String name = MemoryUtil.memUTF8(requested);
                 String content = include(name);
                 ByteBuffer nameBuffer = MemoryUtil.memUTF8(content == null ? "" : name, false);
                 ByteBuffer contentBuffer = MemoryUtil.memUTF8(content == null ? "not found" : content, false);
                 ShadercIncludeResult result = ShadercIncludeResult.calloc().source_name(nameBuffer).content(contentBuffer);
                 buffers.add(nameBuffer);
                 buffers.add(contentBuffer);
                 results.add(result);
                 return result.address();
             });
             ShadercIncludeResultRelease release = ShadercIncludeResultRelease.create((userData, result) -> {})) {
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_preserve_bindings(options, false);
            shaderc_compile_options_set_generate_debug_info(options);
            shaderc_compile_options_set_optimization_level(options, shaderc_optimization_level_zero);
            if (zeroToOne) shaderc_compile_options_add_macro_definition(options, "RENDERPEARL_DEPTH_IS_ZERO_TO_ONE", "");
            shaderc_compile_options_set_include_callbacks(options, resolve, release, 0L);
            int kind = type == ShaderType.FRAGMENT ? shaderc_glsl_fragment_shader : shaderc_glsl_vertex_shader;
            long result = shaderc_compile_into_spv(compiler, source, kind, id, "main", options);
            try {
                if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                    throw new Exception(shaderc_result_get_error_message(result));
                }
                ByteBuffer spv = shaderc_result_get_bytes(result);
                ByteBuffer copy = MemoryUtil.memCalloc(spv.remaining());
                MemoryUtil.memCopy(spv, copy);
                return new SPIRVModule(copy, type);
            } finally {
                shaderc_result_release(result);
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
            results.forEach(ShadercIncludeResult::free);
            buffers.forEach(MemoryUtil::memFree);
        }
    }

    /** An include id as vanilla resolves it: {@code minecraft:globals.glsl} is assets/minecraft/shaders/include/globals.glsl. */
    private static String include(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) return null;
        return resource("/assets/" + id.substring(0, colon) + "/shaders/include/" + id.substring(colon + 1));
    }

    private static String source(String id, ShaderType type) {
        int colon = id.indexOf(':');
        String path = "/assets/" + id.substring(0, colon) + "/shaders/" + id.substring(colon + 1)
                + (type == ShaderType.FRAGMENT ? ".fsh" : ".vsh");
        String source = resource(path);
        assertNotNull(source, "missing shader " + path);
        return source;
    }

    private static String resource(String path) {
        try (InputStream stream = ShaderCompileTest.class.getResourceAsStream(path)) {
            return stream == null ? null : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static Program screen(String fragment, String... uniforms) {
        return new Program("minecraft:core/screenquad", fragment, SCREEN_QUAD, plus(GLOBALS, uniforms));
    }

    private static Set<String> plus(Set<String> base, String... extra) {
        Set<String> set = new TreeSet<>(base);
        set.addAll(List.of(extra));
        return set;
    }

    private static List<String> names(VertexFormat format) {
        return format.getElements().stream().map(VertexFormatElement::name).toList();
    }
}
