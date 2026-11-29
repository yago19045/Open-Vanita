#version 330
#extension GL_ARB_separate_shader_objects : require

// The Glass menu theme: near black with a cool tint, a few huge soft colour blobs drifting slowly, a soft glow that
// follows the cursor, fine film grain and a quiet vignette.

layout(std140) uniform TitleConfig {
    vec4 Params;  // x: seconds, y: target width, z: target height
    vec4 Moon;    // xy: the moon's centre (0 to 1, y up), z: its radius as a fraction of the height
    vec4 Mouse;   // xy: the eased cursor (0 to 1, y up)
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

// A soft blob of colour centred on c, about r across.
vec3 blob(vec2 p, vec2 c, float r, vec3 color) {
    vec2 d = p - c;
    return color * exp(-dot(d, d) / (r * r));
}

void main() {
    vec2 res = max(Params.yz, vec2(1.0));
    vec2 uv = texCoord;
    float aspect = res.x / res.y;
    vec2 p = vec2(uv.x * aspect, uv.y);
    float t = Params.x;
    vec2 lean = Mouse.xy - 0.5;
    vec2 mouseP = vec2(Mouse.x * aspect, Mouse.y);

    vec3 col = mix(vec3(0.020, 0.024, 0.036), vec3(0.008, 0.010, 0.016), uv.y);

    // Blobs drifting on slow loops, each leaning a little with the cursor.
    vec2 bp = p - lean * 0.03;
    col += blob(bp, vec2(aspect * (0.28 + 0.10 * sin(t * 0.07)), 0.70 + 0.10 * cos(t * 0.05)), 0.42, vec3(0.10, 0.20, 0.55)) * 0.55;
    col += blob(bp, vec2(aspect * (0.74 + 0.08 * cos(t * 0.06)), 0.32 + 0.12 * sin(t * 0.04)), 0.48, vec3(0.30, 0.12, 0.45)) * 0.45;
    col += blob(bp, vec2(aspect * (0.52 + 0.14 * sin(t * 0.05 + 2.0)), 0.10 + 0.08 * cos(t * 0.08)), 0.36, vec3(0.04, 0.30, 0.38)) * 0.40;

    // The glow around the cursor.
    vec2 md = p - mouseP;
    col += vec3(0.42, 0.58, 1.0) * exp(-dot(md, md) / 0.035) * 0.16;
    col += vec3(0.60, 0.72, 1.0) * exp(-dot(md, md) / 0.004) * 0.05;

    // A faint diagonal sheen, as on a pane of glass.
    float sheen = exp(-pow((uv.x - uv.y * 0.6 - 0.25 + 0.04 * sin(t * 0.1)) * 6.0, 2.0));
    col += vec3(0.6, 0.7, 0.9) * sheen * 0.015;

    vec2 v = uv - 0.5;
    col *= 1.0 - dot(v, v) * 0.9;
    // Film grain, slightly stronger than plain dither.
    col += (hash21(gl_FragCoord.xy + fract(t * 7.0) * 113.0) - 0.5) * 0.018;
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
