#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;

// The quad spans UV -1..1. Its colour comes premultiplied by the fade and is added onto the target; the alpha only
// picks the shape: below 0.5 a glow halo, from 0.5 a solid core whose centre goes white by (alpha - 0.5) * 2.
void main() {
    float r = length(texCoord0);
    if (r >= 1.0) discard;
    if (vertexColor.a < 0.5) {
        // Gaussian falloff, shifted to reach exactly zero at the quad's edge.
        float edge = exp(-4.0);
        float glow = (exp(-4.0 * r * r) - edge) / (1.0 - edge);
        fragColor = vec4(vertexColor.rgb * glow, 0.0);
        return;
    }
    float white = (vertexColor.a - 0.5) * 2.0;
    float aa = max(fwidth(r), 0.0001);
    float coverage = 1.0 - smoothstep(1.0 - 2.0 * aa, 1.0, r);
    float centre = 1.0 - r;
    vec3 colour = mix(vertexColor.rgb, vec3(1.0), white * centre * centre) * (0.8 + 0.2 * centre);
    fragColor = vec4(colour * coverage, 0.0);
}
