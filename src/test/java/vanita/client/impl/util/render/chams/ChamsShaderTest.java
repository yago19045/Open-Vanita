package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.sdl.SDLInit.*;
import static org.lwjgl.sdl.SDLVideo.*;

/** Opt-in GPU regression: VANITA_TEST_GPU=true ./gradlew test --tests '*ChamsShaderTest' --rerun-tasks. */
@EnabledIfEnvironmentVariable(named = "VANITA_TEST_GPU", matches = "true")
class ChamsShaderTest {

    private static final int SIZE = 128;
    /** A pixel column in each half of the screen: the textures below change at x = 64. */
    private static final int LEFT = 32;
    private static final int RIGHT = 96;
    private static final int ROW = 64;

    /**
     * Stands in for the chams vertex shaders, whose #include lines need renderpearl's shaderc include resolver:
     * a full-screen triangle with the colour from a plain uniform and both UVs equal to the screen UV.
     */
    private static final String MODEL_VSH = """
            #version 330
            #extension GL_ARB_separate_shader_objects : require
            uniform vec4 TestColor;
            layout(location = 0) out vec4 vertexColor;
            layout(location = 1) out vec2 texCoord0;
            layout(location = 2) out vec2 shineCoord;
            void main() {
                vec2 uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
                vertexColor = TestColor;
                texCoord0 = uv;
                shineCoord = uv;
            }
            """;

    /** Vanilla's core/screenquad.vsh (gl_VertexID for 26.3's gl_VertexIndex), which the bloom blit runs with. */
    private static final String SCREENQUAD_VSH = """
            #version 330
            #extension GL_ARB_separate_shader_objects : require
            layout(location = 0) out vec2 texCoord;
            void main() {
                vec2 uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
                texCoord = uv;
            }
            """;

    private static long window;
    private static long context;

    /** A hidden SDL3 window with a GL 3.3 core context (26.3's windowing is SDL3, GLFW is gone). */
    @BeforeAll
    static void createContext() {
        assertTrue(SDL_Init(SDL_INIT_VIDEO), "SDL video initialization failed");
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 3);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_CORE);
        window = SDL_CreateWindow("Chams shader test", SIZE, SIZE, SDL_WINDOW_OPENGL | SDL_WINDOW_HIDDEN);
        assertNotEquals(0L, window);
        context = SDL_GL_CreateContext(window);
        assertNotEquals(0L, context);
        assertTrue(SDL_GL_MakeCurrent(window, context));
        GL.createCapabilities();
    }

    @AfterAll
    static void destroyContext() {
        if (context != 0L) SDL_GL_DestroyContext(context);
        if (window != 0L) SDL_DestroyWindow(window);
        SDL_Quit();
        GL.setCapabilities(null);
    }

    @Test
    void fillCutsNoHoles() throws Exception {
        int program = program(MODEL_VSH, "core/chams_fill.fsh");
        int skin = texture(pixels(x -> 0));
        try {
            ByteBuffer out = draw(program, new float[]{1f, 0f, 0f, 0.5f}, null, null, new Sampler("Sampler0", skin));
            assertEquals(255, red(out, RIGHT, ROW));
            assertNear(128, alpha(out, RIGHT, ROW));
        } finally {
            glDeleteTextures(skin);
            glDeleteProgram(program);
        }
    }

    @Test
    void fillWritesTheVertexColourUntouched() throws Exception {
        int program = program(MODEL_VSH, "core/chams_fill.fsh");
        int skin = texture(pixels(x -> 255));
        try {
            ByteBuffer out = draw(program, new float[]{0f, 1f, 0f, 0.25f}, null, null, new Sampler("Sampler0", skin));
            assertEquals(255, green(out, LEFT, ROW));
            assertEquals(0, red(out, LEFT, ROW));
            assertNear(64, alpha(out, LEFT, ROW));
        } finally {
            glDeleteTextures(skin);
            glDeleteProgram(program);
        }
    }

    @Test
    void shineAddsTheGlintSquared() throws Exception {
        int program = program(MODEL_VSH, "core/chams_shine.fsh");
        int skin = texture(pixels(x -> 0));
        int shine = texture(pixels(x -> 255));
        try {
            // White texel x colour 1 x Strength 0.5 = 0.5, squared = 0.25 of white; no cut; alpha written is 0.
            ByteBuffer out = draw(program, new float[]{1f, 1f, 1f, 0.5f}, null, null,
                    new Sampler("Sampler0", skin), new Sampler("ShineSampler", shine));
            assertNear(64, red(out, LEFT, ROW));
            assertNear(64, blue(out, RIGHT, ROW));
            assertEquals(0, alpha(out, LEFT, ROW));
        } finally {
            glDeleteTextures(skin);
            glDeleteTextures(shine);
            glDeleteProgram(program);
        }
    }

    @Test
    void bloomBlockMatchesChamsBloomUniforms() throws Exception {
        int program = program(SCREENQUAD_VSH, "post/chams_bloom_blit.fsh");
        try {
            int block = glGetUniformBlockIndex(program, "ChamsBloom");
            assertNotEquals(GL_INVALID_INDEX, block, "missing uniform block ChamsBloom");
            int size = glGetActiveUniformBlocki(program, block, GL_UNIFORM_BLOCK_DATA_SIZE);
            assertTrue(size >= 8 && size <= ChamsBloomUniforms.SIZE, "block size " + size);
            String[] names = {"Factor", "Overlap"};
            IntBuffer indices = BufferUtils.createIntBuffer(names.length);
            glGetUniformIndices(program, names, indices);
            for (int i = 0; i < names.length; i++) {
                assertNotEquals(GL_INVALID_INDEX, indices.get(i), "missing " + names[i]);
            }
            IntBuffer offsets = BufferUtils.createIntBuffer(names.length);
            glGetActiveUniformsiv(program, indices, GL_UNIFORM_OFFSET, offsets);
            assertEquals(0, offsets.get(0));
            assertEquals(4, offsets.get(1));
        } finally {
            glDeleteProgram(program);
        }
    }

    @Test
    void bloomAddsTheWeightedGlowOverAnEmptyLayer() throws Exception {
        int program = program(SCREENQUAD_VSH, "post/chams_bloom_blit.fsh");
        int layer = texture(pixels(x -> 0));
        int glow = texture(pixels(x -> 128));
        try {
            // 128 x Factor 1.5 = 192, in every channel: the glow is premultiplied.
            ByteBuffer out = draw(program, null, "ChamsBloom", bloom(1.5f, 1f),
                    new Sampler("InSampler", layer), new Sampler("GlowSampler", glow));
            assertNear(192, red(out, LEFT, ROW));
            assertNear(192, alpha(out, LEFT, ROW));
        } finally {
            glDeleteTextures(layer);
            glDeleteTextures(glow);
            glDeleteProgram(program);
        }
    }

    @Test
    void overlapZeroHidesTheGlowUnderTheChams() throws Exception {
        int program = program(SCREENQUAD_VSH, "post/chams_bloom_blit.fsh");
        int layer = texture(pixels(x -> 255));
        int glow = texture(pixels(x -> 128));
        try {
            ByteBuffer out = draw(program, null, "ChamsBloom", bloom(1.5f, 0f),
                    new Sampler("InSampler", layer), new Sampler("GlowSampler", glow));
            assertEquals(0, red(out, LEFT, ROW));
            assertEquals(0, alpha(out, LEFT, ROW));
        } finally {
            glDeleteTextures(layer);
            glDeleteTextures(glow);
            glDeleteProgram(program);
        }
    }

    @Test
    void overlapHalfKeepsHalfTheGlowOverTheChams() throws Exception {
        int program = program(SCREENQUAD_VSH, "post/chams_bloom_blit.fsh");
        int layer = texture(pixels(x -> 255));
        int glow = texture(pixels(x -> 128));
        try {
            // 128 x Factor 1 x (1 - (1 - 0.5) x 1) = 64.
            ByteBuffer out = draw(program, null, "ChamsBloom", bloom(1f, 0.5f),
                    new Sampler("InSampler", layer), new Sampler("GlowSampler", glow));
            assertNear(64, red(out, LEFT, ROW));
        } finally {
            glDeleteTextures(layer);
            glDeleteTextures(glow);
            glDeleteProgram(program);
        }
    }

    // ---- helpers ----

    /** A ChamsBloom block, written the way ChamsBloom fills its uniform buffer. */
    private static ByteBuffer bloom(float factor, float overlap) {
        ByteBuffer block = BufferUtils.createByteBuffer(ChamsBloomUniforms.SIZE);
        ChamsBloomUniforms.write(block, factor, overlap);
        return block;
    }

    private record Sampler(String name, int texture) {
    }

    /**
     * Draws the full-screen triangle into a cleared SIZE x SIZE target with blending off and reads it
     * back as RGBA8. {@code testColor} null skips the TestColor uniform; {@code blockName} null binds no block.
     */
    private static ByteBuffer draw(int program, float[] testColor, String blockName, ByteBuffer block, Sampler... samplers) {
        int target = texture(null);
        int framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, target, 0);
        assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
        glViewport(0, 0, SIZE, SIZE);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DEPTH_TEST);
        glClearColor(0f, 0f, 0f, 0f);
        glClear(GL_COLOR_BUFFER_BIT);
        glUseProgram(program);
        if (testColor != null) {
            int location = glGetUniformLocation(program, "TestColor");
            assertTrue(location >= 0, "missing TestColor");
            glUniform4f(location, testColor[0], testColor[1], testColor[2], testColor[3]);
        }
        for (int unit = 0; unit < samplers.length; unit++) {
            int location = glGetUniformLocation(program, samplers[unit].name());
            assertTrue(location >= 0, "missing sampler " + samplers[unit].name());
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, samplers[unit].texture());
            glUniform1i(location, unit);
        }
        int ubo = 0;
        if (blockName != null) {
            int blockIndex = glGetUniformBlockIndex(program, blockName);
            assertNotEquals(GL_INVALID_INDEX, blockIndex, "missing uniform block " + blockName);
            glUniformBlockBinding(program, blockIndex, 0);
            ubo = glGenBuffers();
            glBindBuffer(GL_UNIFORM_BUFFER, ubo);
            glBufferData(GL_UNIFORM_BUFFER, block, GL_STATIC_DRAW);
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, ubo);
        }
        int vao = glGenVertexArrays();
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        glReadPixels(0, 0, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        glDeleteVertexArrays(vao);
        if (ubo != 0) glDeleteBuffers(ubo);
        glDeleteFramebuffers(framebuffer);
        glDeleteTextures(target);
        assertEquals(GL_NO_ERROR, glGetError());
        return pixels;
    }

    /** {@code fragmentPath} is relative to assets/vanita/shaders, e.g. "core/chams_fill.fsh". */
    private static int program(String vertexSource, String fragmentPath) throws Exception {
        int program = glCreateProgram();
        int vertex = compile(GL_VERTEX_SHADER, vertexSource);
        int frag = compile(GL_FRAGMENT_SHADER, resource("/assets/vanita/shaders/" + fragmentPath));
        glAttachShader(program, vertex);
        glAttachShader(program, frag);
        glLinkProgram(program);
        assertEquals(GL_TRUE, glGetProgrami(program, GL_LINK_STATUS), glGetProgramInfoLog(program));
        glDeleteShader(vertex);
        glDeleteShader(frag);
        return program;
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        assertEquals(GL_TRUE, glGetShaderi(shader, GL_COMPILE_STATUS), glGetShaderInfoLog(shader));
        return shader;
    }

    private static String resource(String path) throws Exception {
        try (var stream = ChamsShaderTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** NEAREST, clamped RGBA8 SIZE x SIZE texture; {@code pixels} null leaves it empty. */
    private static int texture(ByteBuffer pixels) {
        int texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        return texture;
    }

    /** Every channel equal to the alpha, which depends on x: premultiplied white. */
    private static ByteBuffer pixels(IntUnaryOperator alphaAtX) {
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                byte a = (byte) alphaAtX.applyAsInt(x);
                int i = (y * SIZE + x) * 4;
                pixels.put(i, a).put(i + 1, a).put(i + 2, a).put(i + 3, a);
            }
        }
        return pixels;
    }

    private static int channel(ByteBuffer pixels, int x, int y, int channel) {
        return pixels.get((y * SIZE + x) * 4 + channel) & 0xFF;
    }

    private static int red(ByteBuffer pixels, int x, int y) {
        return channel(pixels, x, y, 0);
    }

    private static int green(ByteBuffer pixels, int x, int y) {
        return channel(pixels, x, y, 1);
    }

    private static int blue(ByteBuffer pixels, int x, int y) {
        return channel(pixels, x, y, 2);
    }

    private static int alpha(ByteBuffer pixels, int x, int y) {
        return channel(pixels, x, y, 3);
    }

    /** Within one step of 8-bit rounding. */
    private static void assertNear(int expected, int actual) {
        assertTrue(Math.abs(expected - actual) <= 1, "expected " + expected + " +-1, got " + actual);
    }
}
