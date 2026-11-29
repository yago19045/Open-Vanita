package vanita.client.impl.util.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.sdl.SDLInit.*;
import static org.lwjgl.sdl.SDLVideo.*;

/** Opt-in GPU regression: VANITA_TEST_GPU=true ./gradlew test --rerun-tasks. */
@EnabledIfEnvironmentVariable(named = "VANITA_TEST_GPU", matches = "true")
class LineShaderTest {
    @Test
    void thinDiagonalHasPartialCoverageWithoutGapsAndPreservesOpacity() throws Exception {
        // A hidden SDL3 window with a GL 3.3 core context (26.3's windowing is SDL3, GLFW is gone).
        assertTrue(SDL_Init(SDL_INIT_VIDEO), "SDL video initialization failed");
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 3);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_CORE);
        long window = SDL_CreateWindow("Line shader test", 256, 128, SDL_WINDOW_OPENGL | SDL_WINDOW_HIDDEN);
        assertNotEquals(0L, window);
        long context = 0L;
        try {
            context = SDL_GL_CreateContext(window);
            assertNotEquals(0L, context);
            assertTrue(SDL_GL_MakeCurrent(window, context));
            GL.createCapabilities();
            int program = glCreateProgram();
            int vertex = shader(GL_VERTEX_SHADER, "vsh");
            int fragment = shader(GL_FRAGMENT_SHADER, "fsh");
            glAttachShader(program, vertex);
            glAttachShader(program, fragment);
            glLinkProgram(program);
            assertEquals(GL_TRUE, glGetProgrami(program, GL_LINK_STATUS), glGetProgramInfoLog(program));
            glDeleteShader(vertex);
            glDeleteShader(fragment);

            int texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 256, 128, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            int framebuffer = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
            glViewport(0, 0, 256, 128);
            glDisable(GL_BLEND);
            glDisable(GL_CULL_FACE);
            glDisable(GL_DEPTH_TEST);
            glUseProgram(program);
            int vao = glGenVertexArrays();
            glBindVertexArray(vao);
            int vbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            int ebo = glGenBuffers();
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, new int[]{0, 1, 2, 0, 2, 3}, GL_STATIC_DRAW);

            var format = Pipelines.LINE_AA_VERTEX_FORMAT;
            attribute(program, "Position", 3, GL_FLOAT, false, format.getVertexSize(), format.getElement("Position").offset());
            attribute(program, "Color", 4, GL_UNSIGNED_BYTE, true, format.getVertexSize(), format.getElement("Color").offset());
            attribute(program, "UV0", 2, GL_FLOAT, false, format.getVertexSize(), format.getElement("UV0").offset());
            for (int alpha : new int[]{255, 128}) {
                Vector3f[] quad = LineExtrusion.extrudeScreen(
                        new Vector3f(20.25f, 30.25f, 0), new Vector3f(220.25f, 56.25f, 0),
                        new Matrix4f().ortho(0, 256, 0, 128, -1, 1), 256, 128, 1, false);
                try (ByteBufferBuilder allocator = new ByteBufferBuilder(256)) {
                    BufferBuilder buffer = new BufferBuilder(allocator,
                            Pipelines.LINE_AA_PIPELINE.getPrimitiveTopology(), format);
                    for (int i = 0; i < 4; i++) {
                        buffer.addVertex(quad[i]).setColor((alpha << 24) | 0xFFFFFF)
                                .setUv(i < 2 ? -1 : 1, i == 0 || i == 3 ? 1 : -1);
                    }
                    try (var mesh = buffer.buildOrThrow()) {
                        glBufferData(GL_ARRAY_BUFFER, mesh.vertexBuffer(), GL_STATIC_DRAW);
                    }
                }
                glClearColor(0, 0, 0, 0);
                glClear(GL_COLOR_BUFFER_BIT);
                glDrawElements(GL_TRIANGLES, 6, GL_UNSIGNED_INT, 0);
                ByteBuffer pixels = BufferUtils.createByteBuffer(256 * 128 * 4);
                glReadPixels(0, 0, 256, 128, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                int partialPixels = 0;
                for (int x = 24; x < 217; x++) {
                    float coverage = 0;
                    for (int y = 0; y < 128; y++) {
                        int value = Byte.toUnsignedInt(pixels.get((y * 256 + x) * 4 + 3));
                        coverage += value / (float) alpha;
                        if (value > 0 && value < alpha) partialPixels++;
                    }
                    assertTrue(coverage > 0.95f && coverage < 1.06f,
                            "Thin stroke must retain coverage at column " + x + ": " + coverage);
                }
                assertTrue(partialPixels > 250, "Diagonal edges must blend between pixels");
                assertEquals(GL_NO_ERROR, glGetError());
            }
            glDeleteBuffers(ebo);
            glDeleteBuffers(vbo);
            glDeleteVertexArrays(vao);
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
            glDeleteProgram(program);
        } finally {
            if (context != 0L) SDL_GL_DestroyContext(context);
            SDL_DestroyWindow(window);
            SDL_Quit();
            GL.setCapabilities(null);
        }
    }

    private static void attribute(int program, String name, int size, int type,
                                  boolean normalized, int stride, long offset) {
        int location = glGetAttribLocation(program, name);
        assertTrue(location >= 0, "Missing attribute: " + name);
        glEnableVertexAttribArray(location);
        glVertexAttribPointer(location, size, type, normalized, stride, offset);
    }

    private static int shader(int type, String extension) throws Exception {
        String path = "/assets/vanita/shaders/core/rendertype_lines_aa." + extension;
        try (var stream = LineShaderTest.class.getResourceAsStream(path)) {
            assertNotNull(stream);
            int shader = glCreateShader(type);
            glShaderSource(shader, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            glCompileShader(shader);
            assertEquals(GL_TRUE, glGetShaderi(shader, GL_COMPILE_STATUS), glGetShaderInfoLog(shader));
            return shader;
        }
    }
}
