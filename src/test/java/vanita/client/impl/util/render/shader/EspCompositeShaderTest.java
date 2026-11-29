package vanita.client.impl.util.render.shader;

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
import static vanita.client.impl.util.render.shader.EspUniforms.FLAG_IMAGE;
import static vanita.client.impl.util.render.shader.EspUniforms.FLAG_INNER;
import static vanita.client.impl.util.render.shader.EspUniforms.FLAG_SMOOTH;

/** Opt-in GPU regression: VANITA_TEST_GPU=true ./gradlew test --tests '*EspCompositeShaderTest' --rerun-tasks. */
@EnabledIfEnvironmentVariable(named = "VANITA_TEST_GPU", matches = "true")
class EspCompositeShaderTest {

    private static final int SIZE = 128;
    /** The silhouette square covers [SQUARE_MIN, SQUARE_MAX) on both axes. */
    private static final int SQUARE_MIN = 40;
    private static final int SQUARE_MAX = 88;
    private static final int ROW = 64;

    private static final int FILL = 0x80FF0000;     // red, alpha 128
    private static final int OUTLINE = 0xFF00FF00;  // opaque green
    private static final int MODE_SOLID = 0;
    private static final int MODE_RAINBOW = 1;
    private static final int MODE_GRADIENT = 2;
    private static final int DECORATOR_NONE = 0;
    private static final int DECORATOR_DOTS = 1;
    private static final int DECORATOR_GRID = 2;

    /** Vanilla core/screenquad.vsh with GL's gl_VertexID for 26.3's gl_VertexIndex, inlined so the test needs no Minecraft resources. */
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
        window = SDL_CreateWindow("ESP shader test", SIZE, SIZE, SDL_WINDOW_OPENGL | SDL_WINDOW_HIDDEN);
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
    void configBlockMatchesJavaOffsets() throws Exception {
        assertConfigBlockOffsets("esp_composite");
    }

    /**
     * esp_blit declares the whole block to read one member, so a member reordered in either shader
     * still compiles and links and silently reads the wrong bytes. Both declarations are pinned here.
     */
    @Test
    void blitDeclaresTheSameConfigBlock() throws Exception {
        assertConfigBlockOffsets("esp_blit");
    }

    private static void assertConfigBlockOffsets(String fragment) throws Exception {
        int program = program(fragment);
        try {
            int block = glGetUniformBlockIndex(program, "EspConfig");
            assertNotEquals(GL_INVALID_INDEX, block);
            int size = glGetActiveUniformBlocki(program, block, GL_UNIFORM_BLOCK_DATA_SIZE);
            assertTrue(size >= 72 && size <= EspUniforms.SIZE, "block size " + size);

            String[] names = {"FillColor", "OutlineColor", "ScreenSize", "Time", "LineWidth", "Mode",
                    "Flags", "Decorator", "DecoratorRadius", "DecoratorAlpha", "GlowWeight"};
            int[] expected = {0, 16, 32, 40, 44, 48, 52, 56, 60, 64, 68};
            IntBuffer indices = BufferUtils.createIntBuffer(names.length);
            glGetUniformIndices(program, names, indices);
            for (int i = 0; i < names.length; i++) {
                assertNotEquals(GL_INVALID_INDEX, indices.get(i), fragment + " is missing " + names[i]);
            }
            IntBuffer offsets = BufferUtils.createIntBuffer(names.length);
            glGetActiveUniformsiv(program, indices, GL_UNIFORM_OFFSET, offsets);
            for (int i = 0; i < names.length; i++) {
                assertEquals(expected[i], offsets.get(i), fragment + " " + names[i]);
            }
        } finally {
            glDeleteProgram(program);
        }
    }

    @Test
    void outlineCoversPixelsWithinLineWidthOnly() throws Exception {
        ByteBuffer out = composite(values(2f, FLAG_INNER | FLAG_SMOOTH));

        assertEquals(255, alpha(out, SQUARE_MIN - 1, ROW));   // 1 px outside, left
        assertEquals(255, alpha(out, SQUARE_MIN - 2, ROW));   // 2 px outside
        assertEquals(0, alpha(out, SQUARE_MIN - 4, ROW));     // 4 px outside
        assertEquals(255, alpha(out, SQUARE_MAX, ROW));       // 1 px outside, right
        assertEquals(0, alpha(out, SQUARE_MAX + 3, ROW));     // 4 px outside
        assertEquals(255, green(out, SQUARE_MIN - 1, ROW));
        assertEquals(0, red(out, SQUARE_MIN - 1, ROW));
    }

    @Test
    void smoothThinLineIsPartialAndHardLineIsFull() throws Exception {
        // The ramp runs from LineWidth 0.5 to the furthest reachable distance, 2 px: 1 px out is 2/3.
        int smooth = alpha(composite(values(0.5f, FLAG_INNER | FLAG_SMOOTH)), SQUARE_MIN - 1, ROW);
        assertTrue(smooth > 150 && smooth < 190, "alpha " + smooth);

        assertEquals(255, alpha(composite(values(0.5f, FLAG_INNER)), SQUARE_MIN - 1, ROW));
    }

    /** Smooth used to be byte-identical to hard at whole LineWidths: the ramp died on a lattice point. */
    @Test
    void smoothSoftensBeyondTheNominalWidthAtWholeLineWidths() throws Exception {
        // 2 px diagonally off the corner: the 8 rays reach it only at d = 2.83, past LineWidth 2.
        int diagonal = alpha(composite(values(2f, FLAG_INNER | FLAG_SMOOTH)), SQUARE_MIN - 2, SQUARE_MIN - 2);
        assertEquals(0, alpha(composite(values(2f, FLAG_INNER)), SQUARE_MIN - 2, SQUARE_MIN - 2));
        assertTrue(diagonal > 0 && diagonal < 255, "LineWidth 2 alpha " + diagonal);

        // 4 px straight out: past LineWidth 3, and the hard branch never even probes that far.
        int axial = alpha(composite(values(3f, FLAG_INNER | FLAG_SMOOTH)), SQUARE_MIN - 4, ROW);
        assertEquals(0, alpha(composite(values(3f, FLAG_INNER)), SQUARE_MIN - 4, ROW));
        assertTrue(axial > 0 && axial < 255, "LineWidth 3 alpha " + axial);
    }

    @Test
    void innerFlagControlsTheFill() throws Exception {
        ByteBuffer on = composite(values(1f, FLAG_INNER | FLAG_SMOOTH));
        assertNear(128, alpha(on, 64, 64));
        assertNear(128, red(on, 64, 64));   // premultiplied: 255 * 128/255

        ByteBuffer off = composite(values(1f, FLAG_SMOOTH));
        assertEquals(0, alpha(off, 64, 64));
        assertEquals(255, alpha(off, SQUARE_MIN - 1, ROW));
    }

    @Test
    void gradientReplacesTheOutlineColourButKeepsItsAlpha() throws Exception {
        ByteBuffer solid = composite(values(2f, FLAG_INNER | FLAG_SMOOTH, MODE_SOLID, DECORATOR_NONE));
        ByteBuffer gradient = composite(values(2f, FLAG_INNER | FLAG_SMOOTH, MODE_GRADIENT, DECORATOR_NONE));

        assertEquals(0, blue(solid, SQUARE_MIN - 1, ROW));
        assertTrue(blue(gradient, SQUARE_MIN - 1, ROW) > 0, "every gradient stop has some blue");
        assertEquals(255, alpha(gradient, SQUARE_MIN - 1, ROW));
    }

    @Test
    void rainbowReplacesTheFillColourButKeepsItsAlpha() throws Exception {
        ByteBuffer rainbow = composite(values(1f, FLAG_INNER | FLAG_SMOOTH, MODE_RAINBOW, DECORATOR_NONE));
        assertNear(128, alpha(rainbow, 64, 64));
        // Fill is red; at the screen centre the cycle sits near hue 0.5, which is cyan. Solid would
        // premultiply Fill straight through as red 128, blue 0.
        assertEquals(0, red(rainbow, 64, 64));
        assertTrue(blue(rainbow, 64, 64) > 100, "blue " + blue(rainbow, 64, 64));
    }

    @Test
    void dotsLeavePatternAndGapsInside() throws Exception {
        ByteBuffer out = composite(values(1f, FLAG_INNER | FLAG_SMOOTH, MODE_SOLID, DECORATOR_DOTS));
        int opaque = 0;
        int clear = 0;
        for (int y = SQUARE_MIN; y < SQUARE_MAX; y++) {
            for (int x = SQUARE_MIN; x < SQUARE_MAX; x++) {
                int a = alpha(out, x, y);
                if (a == 255) opaque++;
                if (a == 0) clear++;
            }
        }
        assertTrue(opaque > 0, "no dot pixels");
        assertTrue(clear > 0, "no gap pixels");
        assertEquals(255, alpha(out, 52, 52));   // Radius 5: a dot centre every 15 px, one at 52.5
        assertEquals(0, alpha(out, 45, 45));
    }

    @Test
    void gridDrawsOnePixelLines() throws Exception {
        ByteBuffer out = composite(values(1f, FLAG_INNER | FLAG_SMOOTH, MODE_SOLID, DECORATOR_GRID));
        // Radius 5: a line every 10 px; x = 50 is on one, (55, 55) sits between lines.
        assertEquals(255, alpha(out, 50, 55));
        assertEquals(0, alpha(out, 55, 55));
    }

    @Test
    void imageColoursTheFill() throws Exception {
        ByteBuffer blue = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        for (int i = 0; i < SIZE * SIZE; i++) {
            blue.put(i * 4, (byte) 0).put(i * 4 + 1, (byte) 0).put(i * 4 + 2, (byte) 255).put(i * 4 + 3, (byte) 255);
        }
        int image = texture(blue);
        try {
            ByteBuffer out = composite(values(1f, FLAG_INNER | FLAG_SMOOTH | FLAG_IMAGE), image);
            assertNear(128, blue(out, 64, 64));    // image colour at Fill's alpha, premultiplied
            assertEquals(0, red(out, 64, 64));
            assertNear(128, alpha(out, 64, 64));
            assertEquals(255, green(out, SQUARE_MIN - 1, ROW));  // outline untouched
        } finally {
            glDeleteTextures(image);
        }
    }

    /** The pattern used to ignore the image's alpha, so dots landed as opaque black over a clear PNG. */
    @Test
    void decoratorOverATransparentImageStaysTransparent() throws Exception {
        int image = texture(BufferUtils.createByteBuffer(SIZE * SIZE * 4)); // all zero: fully transparent
        try {
            ByteBuffer out = composite(
                    values(1f, FLAG_INNER | FLAG_SMOOTH | FLAG_IMAGE, MODE_SOLID, DECORATOR_DOTS), image);
            assertEquals(0, alpha(out, 52, 52));   // a dot centre, as in dotsLeavePatternAndGapsInside
            assertEquals(0, alpha(out, 45, 45));   // and a gap between dots
        } finally {
            glDeleteTextures(image);
        }
    }

    @Test
    void blurKeepsFlatInputAndSpreadsEdges() throws Exception {
        int program = program("esp_blur");
        int flat = texture(pixels(x -> 255));
        int edge = texture(pixels(x -> x < 64 ? 255 : 0));
        try {
            ByteBuffer step = BufferUtils.createByteBuffer(EspUniforms.BLUR_SIZE);
            EspUniforms.writeBlur(step, 1f / SIZE, 0f);

            assertNear(255, alpha(draw(program, "EspBlur", step, new Sampler("InSampler", flat)), 64, ROW));

            ByteBuffer spread = draw(program, "EspBlur", step, new Sampler("InSampler", edge));
            int nearEdge = alpha(spread, 64, ROW);   // taps 60..63 inside: ~0.386 of the weight
            assertTrue(nearEdge > 80 && nearEdge < 120, "alpha " + nearEdge);
            assertEquals(0, alpha(spread, 69, ROW)); // every tap outside
        } finally {
            glDeleteTextures(flat);
            glDeleteTextures(edge);
            glDeleteProgram(program);
        }
    }

    @Test
    void blitAddsWeightedGlowUnderTheLayer() throws Exception {
        int program = program("esp_blit");
        int empty = texture(pixels(x -> 0));
        int glow = texture(pixels(x -> 128));
        try {
            ByteBuffer config = BufferUtils.createByteBuffer(EspUniforms.SIZE);
            EspUniforms.write(config, new EspUniforms.Values(0, 0, SIZE, SIZE, 0f, 1f, 3, 0, 0, 5f, 1f, 1.5f));
            ByteBuffer out = draw(program, "EspConfig", config,
                    new Sampler("InSampler", empty), new Sampler("GlowSampler", glow));
            assertNear(192, alpha(out, 64, ROW));   // 128 * Weight 1.5 over an empty layer
        } finally {
            glDeleteTextures(empty);
            glDeleteTextures(glow);
            glDeleteProgram(program);
        }
    }

    // ---- helpers ----

    private static EspUniforms.Values values(float lineWidth, int flags) {
        return values(lineWidth, flags, MODE_SOLID, DECORATOR_NONE);
    }

    private static EspUniforms.Values values(float lineWidth, int flags, int mode, int decorator) {
        return new EspUniforms.Values(FILL, OUTLINE, SIZE, SIZE, 0f, lineWidth, mode, flags, decorator, 5f, 1f, 1f);
    }

    private static ByteBuffer composite(EspUniforms.Values values) throws Exception {
        return composite(values, 0);
    }

    /** {@code imageTexture} 0 binds the silhouette as ImageSampler, like the renderer does without an image. */
    private static ByteBuffer composite(EspUniforms.Values values, int imageTexture) throws Exception {
        int program = program("esp_composite");
        int mask = texture(square());
        try {
            ByteBuffer config = BufferUtils.createByteBuffer(EspUniforms.SIZE);
            EspUniforms.write(config, values);
            return draw(program, "EspConfig", config,
                    new Sampler("InSampler", mask),
                    new Sampler("ImageSampler", imageTexture != 0 ? imageTexture : mask));
        } finally {
            glDeleteTextures(mask);
            glDeleteProgram(program);
        }
    }

    private record Sampler(String name, int texture) {
    }

    /** Draws the full-screen triangle into a cleared SIZE x SIZE target and reads it back as RGBA8. */
    private static ByteBuffer draw(int program, String blockName, ByteBuffer block, Sampler... samplers) {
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
        for (int unit = 0; unit < samplers.length; unit++) {
            int location = glGetUniformLocation(program, samplers[unit].name());
            if (location < 0) continue; // not declared by this shader (yet)
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, samplers[unit].texture());
            glUniform1i(location, unit);
        }
        int blockIndex = glGetUniformBlockIndex(program, blockName);
        assertNotEquals(GL_INVALID_INDEX, blockIndex, "missing uniform block " + blockName);
        glUniformBlockBinding(program, blockIndex, 0);
        int ubo = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, ubo);
        glBufferData(GL_UNIFORM_BUFFER, block, GL_STATIC_DRAW);
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, ubo);
        int vao = glGenVertexArrays();
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        glReadPixels(0, 0, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        glDeleteVertexArrays(vao);
        glDeleteBuffers(ubo);
        glDeleteFramebuffers(framebuffer);
        glDeleteTextures(target);
        assertEquals(GL_NO_ERROR, glGetError());
        return pixels;
    }

    private static int program(String fragment) throws Exception {
        int program = glCreateProgram();
        int vertex = compile(GL_VERTEX_SHADER, SCREENQUAD_VSH);
        int frag = compile(GL_FRAGMENT_SHADER, resource("/assets/vanita/shaders/post/" + fragment + ".fsh"));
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
        try (var stream = EspCompositeShaderTest.class.getResourceAsStream(path)) {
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

    /** Premultiplied white whose alpha depends on x. */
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

    private static ByteBuffer square() {
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                boolean inside = x >= SQUARE_MIN && x < SQUARE_MAX && y >= SQUARE_MIN && y < SQUARE_MAX;
                int i = (y * SIZE + x) * 4;
                pixels.put(i, (byte) 255).put(i + 1, (byte) 255).put(i + 2, (byte) 255)
                        .put(i + 3, (byte) (inside ? 255 : 0));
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

    private static void assertNear(int expected, int actual) {
        assertTrue(Math.abs(expected - actual) <= 1, "expected ~" + expected + " but was " + actual);
    }
}
