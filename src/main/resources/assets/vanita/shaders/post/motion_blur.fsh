#version 330
#extension GL_ARB_separate_shader_objects : require

// Ported from Natural Motion Blur by ItsPasi (https://github.com/ItsPasi/natural-motionblur-fabric), LGPL-3.0.
// The reprojection matrices are folded into one on the CPU (MotionBlurPass), and the camera's movement goes in
// as a delta in doubles, so far from spawn the blur keeps its precision.
// 26.3 renders with reversed depth: the depth buffer clears to 0 (far) and near geometry is close to 1.

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform MotionBlurConfig {
    // Screen position of this frame (NDC, depth) to where it was on the last frame (clip space).
    mat4 Reproject;
    vec2 ViewRes;
    float BlendFactor;
    int Samples;
    int Centered;
    int UseDepth;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// Screen position (texCoord, device depth) to NDC, the way vanilla's oit_common.glsl reads device depth.
vec2 reproject(vec2 screen, float depth) {
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float ndcZ = depth;
#else
    float ndcZ = depth * 2.0 - 1.0;
#endif
    vec4 previous = Reproject * vec4(screen * 2.0 - 1.0, ndcZ, 1.0);
    return (previous.xy / previous.w) * 0.5 + 0.5;
}

vec2 clampLength(vec2 velocity) {
    float lenSq = dot(velocity, velocity);
    return lenSq > 0.16 ? velocity * (0.4 * inversesqrt(lenSq)) : velocity;
}

float noise(vec2 pos) {
    return fract(52.9829189 * fract(0.06711056 * pos.x + 0.00583715 * pos.y));
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, texel, 0).x;
    // Anything right against the camera stays sharp. Reversed depth is 1 minus the old depth for the same near and
    // far planes (in both clip-space conventions), so the old "depth < 0.56" cut is "depth > 0.44".
    if (depth > 0.44) {
        fragColor = texture(InSampler, texCoord);
        return;
    }
    // The nearest depth around the pixel (the largest, under reversed depth), so edges blend the same on both sides.
    float dilatedDepth = depth;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            dilatedDepth = max(dilatedDepth, texelFetch(DepthSampler, texel + ivec2(x, y), 0).x);
        }
    }
    vec2 velocity = clampLength(texCoord - reproject(texCoord, UseDepth == 1 ? dilatedDepth : 0.0));

    float speed = length(velocity);
    int samples = clamp(int(ceil(speed * float(Samples))), 4, max(Samples, 4));
    vec2 baseStep = BlendFactor * velocity / float(samples);
    vec2 seed = texCoord * ViewRes;
    float centerOffset = Centered == 1 ? -float(samples) * 0.5 : 0.0;

    vec3 sum = vec3(0.0);
    for (int i = 0; i < samples; i++) {
        float fi = float(i);
        float jitter = noise(seed + vec2(fi, fi * 1.4));
        vec3 color = texture(InSampler, texCoord + (fi + centerOffset + jitter) * baseStep).rgb;
        sum += color * color;
    }
    fragColor = vec4(sqrt(sum / float(samples)), 1.0);
}
