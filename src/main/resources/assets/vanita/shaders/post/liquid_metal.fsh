#version 330
#extension GL_ARB_separate_shader_objects : require

// The ClickGUI's liquid metal: a domain-warped noise heightfield lit like a mirror. It is drawn once a frame into a
// small target covering the whole screen, and the enabled rows sample it where they sit, so the metal flows across
// the columns as one surface instead of restarting in every row.

layout(std140) uniform LiquidConfig {
    vec4 Tint;    // rgb: the accent colour the metal is made of
    vec4 Params;  // x: seconds (already scaled by Speed), y: target width, z: target height
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 3; i++) {
        v += a * vnoise(p);
        p = rot * p * 2.03 + vec2(17.1, 9.7);
        a *= 0.5;
    }
    return v;
}

// Two warps of the plane, then the noise itself: slow rolling folds like a pool of mercury.
float height(vec2 p, float t) {
    vec2 q = vec2(fbm(p + vec2(0.0, t * 0.15)), fbm(p + vec2(5.2, 1.3) - t * 0.12));
    vec2 r = vec2(fbm(p + 3.0 * q + vec2(1.7, 9.2) + t * 0.10), fbm(p + 3.0 * q + vec2(8.3, 2.8) - t * 0.09));
    return fbm(p + 2.5 * r);
}

// What the metal reflects: a dark floor, the accent colour, a bright sky and a few thin light bars.
vec3 environment(vec3 r, vec3 tint, float t) {
    float y = r.y * 0.5 + 0.5;
    vec3 dark = tint * 0.42;
    vec3 mid = tint * 0.80;
    vec3 bright = mix(tint, vec3(1.0), 0.38);
    vec3 col = mix(dark, mid, smoothstep(0.05, 0.55, y));
    col = mix(col, bright, smoothstep(0.55, 0.95, y));
    float bar = pow(max(0.0, sin(r.x * 4.0 + r.y * 2.0 + t * 0.35)), 24.0);
    float bar2 = pow(max(0.0, sin(r.x * 2.3 - r.y * 3.1 - t * 0.21 + 2.0)), 40.0);
    return col + bright * (bar * 0.10 + bar2 * 0.06);
}

void main() {
    float t = Params.x;
    vec2 res = Params.yz;
    // 40 units across the shorter side would be too busy; the folds are about a third of a column wide.
    vec2 p = (texCoord - 0.5) * vec2(res.x / res.y, 1.0) * 1.5;

    float eps = 0.05;
    float h = height(p, t);
    float hx = height(p + vec2(eps, 0.0), t);
    float hy = height(p + vec2(0.0, eps), t);
    vec3 n = normalize(vec3((h - hx) / eps * 0.35, (h - hy) / eps * 0.16, 1.0));

    vec3 v = vec3(0.0, 0.0, 1.0);
    vec3 r = reflect(-v, n);
    float facing = max(dot(n, v), 0.0);

    vec3 tint = max(Tint.rgb, vec3(0.04));
    vec3 col = environment(r, tint, t);

    // Fresnel: the folds' steep sides turn to the bright sky.
    float fresnel = pow(1.0 - facing, 3.0);
    col = mix(col, mix(tint, vec3(1.0), 0.5), fresnel * 0.25);

    // Three lights drifting over the surface, tight highlights as on polished metal.
    vec3 spec = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        vec3 l = normalize(vec3(sin(t * 0.30 + fi * 2.1) * 0.7, cos(t * 0.23 + fi * 1.7) * 0.6, 1.0));
        float d = max(dot(normalize(l + v), n), 0.0);
        spec += pow(d, 60.0) * 0.22 + pow(d, 12.0) * 0.05;
    }
    col += mix(tint, vec3(1.0), 0.5) * spec;

    // A slow fade across the screen keeps the rows from all being equally bright.
    col *= 0.92 + 0.14 * vnoise(p * 0.45 + t * 0.05);

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
