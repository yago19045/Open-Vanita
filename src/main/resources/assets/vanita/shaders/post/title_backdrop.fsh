#version 330
#extension GL_ARB_separate_shader_objects : require

// The title screen's night: a deep-blue sky with twinkling stars and a faint nebula, meteors now and then, a soft
// glow where the Vanita moon sits, and three layers of pine forest fading into a drifting mist. Drawn at the
// screen's full resolution into a target the title screen blits behind its widgets.

layout(std140) uniform TitleConfig {
    vec4 Params;  // x: seconds, y: target width, z: target height
    vec4 Moon;    // xy: the moon's centre (0 to 1, y up), z: its radius as a fraction of the height
    vec4 Mouse;   // xy: the eased cursor (0 to 1, y up)
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
               mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * vnoise(p);
        p = p * 2.03 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

// One layer of stars: a star in some cells of a grid, twinkling at its own pace.
float starLayer(vec2 p, float cells, float density, float t, float px) {
    vec2 g = p * cells;
    vec2 id = floor(g);
    vec2 f = fract(g) - 0.5;
    float present = step(1.0 - density, hash21(id + 13.1));
    vec2 offset = (hash22(id) - 0.5) * 0.7;
    float d = length(f - offset) / cells;
    float size = mix(0.6, 1.6, hash21(id + 7.7)) * px;
    float core = smoothstep(size, 0.0, d);
    float halo = smoothstep(size * 4.0, 0.0, d) * 0.25;
    float twinkle = 0.6 + 0.4 * sin(t * mix(0.8, 2.6, hash21(id + 3.3)) + hash21(id) * 6.2831);
    return present * (core + halo) * twinkle;
}

// The distance from p to the segment a-b, and how far along it (0 at a, 1 at b) the nearest point is.
vec2 segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return vec2(length(pa - ba * h), h);
}

// A few meteor slots, each firing once per its own period at a random place, crossing down and to the left.
vec3 meteors(vec2 p, float aspect, float t, float px) {
    vec3 col = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float period = 5.0 + fi * 2.3;
        float cycle = floor((t + fi * 3.7) / period);
        float local = mod(t + fi * 3.7, period);
        float life = 0.9 + hash11(cycle * 7.1 + fi) * 0.5;
        if (local > life) continue;
        float seed = cycle * 13.7 + fi * 31.1;
        vec2 start = vec2(mix(0.25, 1.05, hash11(seed)) * aspect, mix(0.62, 1.0, hash11(seed + 1.0)));
        float angle = mix(3.55, 3.85, hash11(seed + 2.0));
        vec2 dir = vec2(cos(angle), sin(angle));
        float speed = mix(0.55, 0.85, hash11(seed + 3.0));
        float k = local / life;
        vec2 head = start + dir * speed * local;
        float tailLength = 0.22 * smoothstep(0.0, 0.25, k);
        vec2 tail = head - dir * tailLength;
        vec2 s = segment(p, tail, head);
        // Brightest at the head, thinning and fading along the tail; in and out over its life.
        float along = s.y;
        float width = mix(0.2, 1.4, along) * px;
        float line = smoothstep(width + px, 0.0, s.x) * along * along;
        float glow = smoothstep(width * 7.0, 0.0, s.x) * along * 0.25;
        float fade = smoothstep(0.0, 0.12, k) * (1.0 - smoothstep(0.7, 1.0, k));
        float headSpark = smoothstep(px * 3.5, 0.0, length(p - head)) * 0.8;
        col += vec3(0.75, 0.85, 1.0) * (line + glow + headSpark * fade) * fade;
    }
    return col;
}

// A pine's silhouette: tiers of branches narrowing to the tip, on a short trunk. dx and y are from the tree's base.
float pine(float dx, float y, float h, float w, float aa) {
    if (y < -aa || y > h + aa) return 0.0;
    float t = clamp(y / h, 0.0, 1.0);
    float tiers = 6.0;
    float tier = fract(t * tiers);
    // Each tier flares out at its bottom and pulls in at its top: the classic stacked-cone outline.
    float width = w * (1.0 - t) * (0.62 + 0.38 * (1.0 - tier)) + w * 0.03;
    float body = smoothstep(aa, -aa, abs(dx) - width * 0.5);
    body *= smoothstep(-aa, aa, y - h * 0.06);
    float trunk = smoothstep(aa, -aa, abs(dx) - w * 0.045) * smoothstep(aa, -aa, y - h * 0.08) * step(-aa, y);
    float tip = smoothstep(h + aa, h - aa, y);
    return max(body * tip, trunk);
}

// A row of pines along a gently rolling ground line: their silhouette, 1 inside.
float forest(vec2 p, float base, float spacing, float hMin, float hMax, float seed, float aa) {
    float ground = base + (vnoise(vec2(p.x * 1.3 + seed, seed)) - 0.5) * spacing * 0.9;
    float shape = smoothstep(aa, -aa, p.y - ground);
    float cell = floor(p.x / spacing);
    for (int i = -2; i <= 2; i++) {
        float c = cell + float(i);
        float r = hash11(c * 1.37 + seed);
        if (r < 0.12) continue;
        float cx = (c + 0.5 + (hash11(c * 3.1 + seed) - 0.5) * 0.8) * spacing;
        float h = mix(hMin, hMax, hash11(c * 5.7 + seed));
        float w = h * mix(0.36, 0.48, hash11(c * 9.3 + seed));
        float treeGround = base + (vnoise(vec2(cx * 1.3 + seed, seed)) - 0.5) * spacing * 0.9;
        shape = max(shape, pine(p.x - cx, p.y - treeGround + spacing * 0.15, h, w, aa));
    }
    return shape;
}

void main() {
    float t = Params.x;
    vec2 res = Params.yz;
    float aspect = res.x / res.y;
    vec2 uv = texCoord;
    vec2 p = vec2(uv.x * aspect, uv.y);
    float px = 1.0 / res.y;
    // The cursor: each layer leans away from it by its depth, and a soft light follows it.
    vec2 lean = Mouse.xy - 0.5;
    vec2 mouseP = vec2(Mouse.x * aspect, Mouse.y);
    float mouseD = length(p - mouseP);

    // The sky: near black at the top, deep blue towards the horizon.
    vec3 top = vec3(0.008, 0.012, 0.035);
    vec3 mid = vec3(0.020, 0.035, 0.095);
    vec3 horizon = vec3(0.050, 0.085, 0.190);
    vec3 col = mix(horizon, mid, smoothstep(0.10, 0.55, uv.y));
    col = mix(col, top, smoothstep(0.50, 1.00, uv.y));

    // A faint nebula band drifting across the upper sky.
    vec2 np = (p - lean * 0.012) * 1.6 + vec2(t * 0.004, 0.0);
    float neb = fbm(np + fbm(np * 1.7) * 0.8);
    float band = exp(-pow((uv.y - 0.72 + (uv.x - 0.5) * 0.25) * 3.2, 2.0));
    col += vec3(0.06, 0.08, 0.22) * smoothstep(0.45, 0.85, neb) * band * 0.55;
    col += vec3(0.10, 0.05, 0.20) * smoothstep(0.62, 0.95, neb) * band * 0.18;

    // The moon's glow over the sky: wide and quiet.
    vec2 moonP = vec2(Moon.x * aspect, Moon.y);
    float md = length(p - moonP);
    float r = max(Moon.z, 0.02);
    col += vec3(0.20, 0.32, 0.75) * exp(-md / (r * 2.4)) * 0.16;
    col += vec3(0.30, 0.45, 0.95) * exp(-md / (r * 0.9)) * 0.10;

    // Stars, fewer and fainter down towards the trees.
    float starFade = smoothstep(0.18, 0.55, uv.y);
    float stars = starLayer(p - lean * 0.006, 60.0, 0.06, t, px) * 0.9
            + starLayer(p + 3.1 - lean * 0.004, 130.0, 0.06, t * 1.3, px) * 0.55
            + starLayer(p + 7.7 - lean * 0.002, 260.0, 0.07, t * 0.7, px) * 0.30;
    // Stars near the cursor shine a little brighter.
    stars *= 1.0 + 0.8 * exp(-mouseD / 0.12);
    col += vec3(0.80, 0.86, 1.0) * stars * starFade;

    // A faint light around the cursor.
    col += vec3(0.22, 0.36, 0.90) * exp(-mouseD / 0.16) * 0.05;

    col += meteors(p, aspect, t, px) * smoothstep(0.25, 0.5, uv.y);

    // Three rows of pines, the far ones paled by the mist, the near ones black against it.
    float aa = px * 1.2;
    vec3 mistCol = vec3(0.060, 0.095, 0.200);
    float far = forest(p + vec2(t * 0.002, 0.0) - lean * vec2(0.020, 0.006), 0.27, 0.045, 0.06, 0.11, 11.0, aa);
    col = mix(col, mix(mistCol, vec3(0.030, 0.050, 0.120), 0.35), far);
    // Mist rising off the far trees.
    float mistBand = exp(-pow((uv.y - 0.25) * 9.0, 2.0));
    float mistNoise = fbm(vec2(p.x * 2.5 + t * 0.03, p.y * 6.0 - t * 0.01));
    col = mix(col, mistCol * 1.25, mistBand * (0.25 + 0.35 * mistNoise));

    float midRow = forest(p + vec2(t * 0.004, 0.0) - lean * vec2(0.040, 0.012), 0.17, 0.065, 0.10, 0.18, 23.0, aa);
    col = mix(col, vec3(0.018, 0.030, 0.075), midRow);
    float lowMist = exp(-pow((uv.y - 0.14) * 8.0, 2.0)) * (0.20 + 0.35 * fbm(vec2(p.x * 3.0 - t * 0.04, uv.y * 5.0)));
    col = mix(col, mistCol, lowMist * 0.6);

    float near = forest(p + vec2(t * 0.007, 0.0) - lean * vec2(0.080, 0.022), 0.04, 0.11, 0.20, 0.34, 37.0, aa);
    col = mix(col, vec3(0.004, 0.007, 0.020), near);

    // Fireflies drifting low among the trees.
    for (int i = 0; i < 10; i++) {
        float fi = float(i);
        vec2 fp = vec2(fract(hash11(fi * 4.1) + t * 0.006 * (hash11(fi) - 0.5)) * aspect,
                0.05 + 0.18 * hash11(fi * 7.3) + 0.02 * sin(t * 0.7 + fi));
        // Fireflies near the cursor drift towards it, each to its own spot around it.
        vec2 around = mouseP + vec2(sin(t * 0.9 + fi * 2.4), cos(t * 0.7 + fi * 1.7)) * 0.035;
        fp = mix(fp, around, 0.6 * exp(-length(around - fp) / 0.18));
        float blink = smoothstep(0.3, 1.0, sin(t * (0.6 + hash11(fi * 2.2)) + fi * 2.0));
        float d = length(p - fp);
        col += vec3(0.45, 0.65, 1.0) * (smoothstep(px * 2.5, 0.0, d) + smoothstep(px * 12.0, 0.0, d) * 0.2) * blink * 0.5;
    }

    // A gentle vignette, and dither so the dark gradients never band.
    vec2 v = uv - 0.5;
    col *= 1.0 - dot(v, v) * 0.55;
    col += (hash21(gl_FragCoord.xy + fract(t) * 61.0) - 0.5) / 255.0;

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
