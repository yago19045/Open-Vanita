#version 330
#extension GL_ARB_separate_shader_objects : require

// The Horizon menu theme: the sun setting into the sea, seen from a beach. A headland with a lighthouse stands on the
// left (its beam sweeping round, smoke from the keeper's chimney), palms lean over the sand on the right, a sailboat
// and far islands sit on the horizon and gulls cross the sky. The sky has cirrus up high, a bank of clouds lit from
// below, towers of cloud on the horizon and thin stratus across the sun. The sea mirrors the sky and breaks the sun
// into a path of glints; surf runs up the sand and foams round the rocks.

layout(std140) uniform TitleConfig {
    vec4 Params;  // x: seconds, y: target width, z: target height
    vec4 Moon;    // xy: the moon's centre (0 to 1, y up), z: its radius as a fraction of the height
    vec4 Mouse;   // xy: the eased cursor (0 to 1, y up)
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const float HOR = 0.30;       // the sea's horizon, as a fraction of the height
const float PI = 3.14159265;
const float LX = 0.16;        // the lighthouse's x
const float PLATEAU = 0.49;   // the headland's top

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

float fbm3(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * vnoise(p);
        p = p * 2.03 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v / 0.875;
}

float noise1(float x) {
    float i = floor(x);
    float f = fract(x);
    return mix(hash11(i), hash11(i + 1.0), f * f * (3.0 - 2.0 * f));
}

mat2 rot(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

// 1 between a and b, with soft edges aa wide.
float band(float x, float a, float b, float aa) {
    return smoothstep(a - aa, a + aa, x) * (1.0 - smoothstep(b - aa, b + aa, x));
}

// The sky's colour at height y: gold on the horizon, through orange, rose and violet to a deep indigo at the top.
vec3 skyCol(float y) {
    float h = clamp((y - HOR) / (1.0 - HOR), 0.0, 1.0);
    vec3 c = vec3(1.00, 0.76, 0.42);
    c = mix(c, vec3(0.99, 0.52, 0.27), smoothstep(0.00, 0.10, h));
    c = mix(c, vec3(0.84, 0.33, 0.38), smoothstep(0.06, 0.28, h));
    c = mix(c, vec3(0.46, 0.22, 0.45), smoothstep(0.22, 0.52, h));
    c = mix(c, vec3(0.15, 0.12, 0.31), smoothstep(0.46, 0.80, h));
    return mix(c, vec3(0.05, 0.06, 0.17), smoothstep(0.76, 1.00, h));
}

// The sun's glow: a wide, flat warm haze and a tight bright core.
vec3 sunGlow(vec2 q, vec2 sun) {
    vec2 d = q - sun;
    float wide = length(d * vec2(0.55, 1.0));
    return vec3(1.00, 0.55, 0.28) * exp(-wide / 0.30) * 0.45 + vec3(1.00, 0.80, 0.50) * exp(-length(d) / 0.07) * 0.55;
}

// One layer of stars in a grid, twinkling.
float stars(vec2 p, float cells, float t, float px) {
    vec2 g = p * cells;
    vec2 id = floor(g);
    vec2 f = fract(g) - 0.5;
    float h = hash21(id);
    if (h > 0.08) return 0.0;
    vec2 off = vec2(hash21(id + 7.1), hash21(id + 3.3)) - 0.5;
    float d = length((f - off * 0.6) / cells);
    float tw = 0.6 + 0.4 * sin(t * (1.0 + 2.0 * hash21(id + 1.9)) + h * 50.0);
    return smoothstep(px * 1.6, 0.0, d) * tw;
}

// A shooting star now and then: a short bright streak crossing the upper sky.
float shootingStars(vec2 p, float aspect, float t, float px) {
    float sum = 0.0;
    for (int k = 0; k < 2; k++) {
        float period = 6.0 + float(k) * 2.9;
        float n = floor(t / period + float(k) * 0.37);
        float life = fract(t / period + float(k) * 0.37) * period;
        if (life > 0.9) continue;
        float f = life / 0.9;
        vec2 start = vec2((0.25 + 0.7 * hash11(n * 3.7 + float(k))) * aspect, 0.80 + 0.17 * hash11(n * 5.1 + float(k)));
        vec2 dir = normalize(vec2(-0.85, -0.40));
        vec2 head = start + dir * f * 0.40;
        vec2 rel = p - head;
        float along = dot(rel, -dir);
        float across = abs(rel.x * dir.y - rel.y * dir.x);
        float tail = smoothstep(0.14, 0.0, along) * step(0.0, along);
        sum += tail * smoothstep(px * 1.8, 0.0, across) * sin(f * PI);
    }
    return sum;
}

// High cirrus: long thin strands, slanted.
float cirrus(vec2 q) {
    vec2 r = rot(0.20) * q;
    float n = fbm(vec2(r.x * 1.1 + fbm3(r * 2.0) * 1.2, r.y * 16.0));
    float m = smoothstep(0.64, 0.80, q.y) * smoothstep(0.35, 0.62, fbm3(q * 1.3 + 5.0));
    return smoothstep(0.55, 0.80, n) * m;
}

// The bank of broken cloud across the middle of the sky.
float bank(vec2 q) {
    vec2 w = q * vec2(1.4, 3.0);
    w += (vec2(fbm3(w * 0.9 + 3.1), fbm3(w * 0.9 + 7.7)) - 0.5) * 1.4;
    float n = fbm(w);
    float wob = (fbm3(q * vec2(2.0, 1.0) + 11.0) - 0.5) * 0.14;
    float m = smoothstep(0.52, 0.60, q.y + wob) * (1.0 - smoothstep(0.76, 0.92, q.y + wob));
    return smoothstep(0.46, 0.70, n) * m;
}

// Towers of cloud sitting on the horizon away from the sun. rim is 1 on their top edge.
float towers(vec2 q, float sunX, out float rim) {
    float away = smoothstep(0.12, 0.50, abs(q.x - sunX));
    float top = HOR + (0.02 + 0.16 * fbm3(vec2(q.x * 1.6, 4.0))) * away;
    float puff = (fbm(q * vec2(9.0, 12.0)) - 0.5) * 0.05;
    float e = top + puff - q.y;
    rim = exp(-max(e, 0.0) / 0.010);
    return smoothstep(0.0, 0.020, e) * away;
}

// Thin stratus a little above the horizon, drawn across the sun.
float stratus(vec2 q, float t) {
    float n = fbm(vec2(q.x * 1.3 + t * 0.006, q.y * 55.0));
    float breakup = smoothstep(0.35, 0.65, fbm3(vec2(q.x * 2.2 - t * 0.004, q.y * 6.0 + 2.0)));
    float m = band(q.y, HOR + 0.016, HOR + 0.12, 0.012);
    return smoothstep(0.52, 0.72, n) * breakup * m;
}

// A far island's height above the horizon at x.
float isle(float x, float c, float w, float h) {
    float u = (x - c) / w;
    return h * pow(max(0.0, 1.0 - u * u), 0.6) * (0.75 + 0.25 * noise1(x * 60.0 + c * 10.0));
}

// The headland's top edge at x: a plateau, a steep face down to the sea and its rocky foot running out towards us.
float cliffTop(float x) {
    float plateau = PLATEAU + 0.010 * sin(x * 11.0 + 1.0) + (fbm3(vec2(x * 8.0, 2.0)) - 0.5) * 0.035;
    plateau = mix(plateau, PLATEAU, exp(-pow((x - LX - 0.02) / 0.07, 2.0)));
    float s1 = smoothstep(0.29, 0.45, x);
    float top = mix(plateau, HOR - 0.002, s1);
    top += ((fbm3(vec2(x * 30.0, 7.0)) - 0.5) * 0.05 + (vnoise(vec2(x * 140.0, 1.0)) - 0.5) * 0.008) * sin(PI * s1);
    float s2 = smoothstep(0.45, 0.72, x);
    top = mix(top, -0.08, s2);
    top += ((fbm3(vec2(x * 22.0, 3.0)) - 0.5) * 0.12 + (vnoise(vec2(x * 120.0, 5.0)) - 0.5) * 0.02) * s2 * (1.0 - s2);
    return top;
}

// The lighthouse on the headland, with the keeper's house beside it and smoke from its chimney.
void lighthouse(inout vec3 col, vec2 q, float t, float aa) {
    float by = PLATEAU - 0.004;
    float H = 0.15;
    vec2 v = q - vec2(LX, by);
    // The tower, tapering, painted in bands and lit from the right where the sun is.
    if (v.y > -0.012 && v.y < H) {
        float s = clamp(v.y / H, 0.0, 1.0);
        float hw = mix(0.019, 0.012, s);
        float m = smoothstep(hw + aa, hw - aa, abs(v.x));
        if (m > 0.0) {
            float side = clamp(v.x / hw * 0.5 + 0.5, 0.0, 1.0);
            float red = step(0.5, fract(s * 3.5 + 0.25));
            vec3 paint = mix(vec3(0.92, 0.88, 0.84), vec3(0.72, 0.13, 0.12), red);
            vec3 shade = paint * mix(0.16, 0.78, pow(side, 1.6)) * vec3(1.0, 0.80, 0.70);
            float win = band(v.x, -0.0025, 0.0025, aa) * (band(v.y, 0.045, 0.055, aa) + band(v.y, 0.093, 0.103, aa));
            shade = mix(shade, vec3(1.0, 0.78, 0.45), win * 0.9);
            col = mix(col, shade, m);
        }
    }
    // The gallery, its railing, the lantern room and the dome.
    float top = by + H;
    float gallery = band(q.y, top, top + 0.006, aa) * smoothstep(0.022 + aa, 0.022 - aa, abs(v.x));
    float railZone = band(q.y, top + 0.006, top + 0.012, aa) * smoothstep(0.021 + aa, 0.021 - aa, abs(v.x));
    float rail = railZone * clamp(step(0.55, fract(v.x * 160.0)) + band(q.y, top + 0.0105, top + 0.012, aa), 0.0, 1.0);
    float glass = band(q.y, top + 0.006, top + 0.028, aa) * smoothstep(0.011 + aa, 0.011 - aa, abs(v.x));
    float mull = smoothstep(0.0008 + aa, 0.0008 - aa, abs(abs(v.x) - 0.0055)) + smoothstep(0.0008 + aa, 0.0008 - aa, abs(v.x));
    col = mix(col, vec3(1.0, 0.92, 0.66) * 1.15, glass);
    col = mix(col, vec3(0.06, 0.04, 0.06), clamp(mull * glass + gallery + rail, 0.0, 1.0));
    vec2 dv = vec2(v.x, q.y - (top + 0.028));
    float dome = smoothstep(0.012 + aa, 0.012 - aa, length(dv * vec2(1.0, 1.25))) * step(0.0, dv.y);
    float spike = band(v.x, -0.0008, 0.0008, aa) * band(q.y, top + 0.028, top + 0.046, aa);
    col = mix(col, vec3(0.09, 0.05, 0.07), clamp(dome + spike, 0.0, 1.0));
    col += vec3(1.0, 0.55, 0.32) * dome * smoothstep(0.0, 0.012, v.x) * 0.25;

    // The keeper's house: a lit wall on the sun side, a pitched roof, two warm windows and a chimney.
    float hx0 = LX + 0.022;
    float hx1 = LX + 0.078;
    float hy1 = by + 0.032;
    float wall = band(q.x, hx0, hx1, aa) * band(q.y, by - 0.012, hy1, aa);
    float roofY = hy1 + 0.022 * (1.0 - abs((q.x - (hx0 + hx1) * 0.5) / ((hx1 - hx0) * 0.5 + 0.006)));
    float roof = band(q.x, hx0 - 0.006, hx1 + 0.006, aa) * smoothstep(roofY + aa, roofY - aa, q.y) * step(hy1 - 0.002, q.y);
    float chimney = band(q.x, hx1 - 0.016, hx1 - 0.009, aa) * band(q.y, hy1, hy1 + 0.030, aa);
    vec3 houseCol = mix(vec3(0.10, 0.07, 0.10), vec3(0.46, 0.28, 0.25), smoothstep(hx0, hx1, q.x) * 0.6);
    col = mix(col, houseCol, wall);
    col = mix(col, vec3(0.07, 0.04, 0.06), clamp(roof + chimney, 0.0, 1.0));
    col += vec3(1.0, 0.55, 0.32) * roof * smoothstep(roofY - 0.003, roofY, q.y) * step((hx0 + hx1) * 0.5, q.x) * 0.5;
    float windows = (band(q.x, hx0 + 0.012, hx0 + 0.021, aa) + band(q.x, hx0 + 0.033, hx0 + 0.042, aa)) * band(q.y, by + 0.008, by + 0.020, aa);
    float flicker = 0.85 + 0.15 * noise1(t * 3.0);
    col = mix(col, vec3(1.0, 0.70, 0.35) * flicker, windows);
    vec2 sv = q - vec2(hx1 - 0.0125, hy1 + 0.030);
    if (sv.y > 0.0 && sv.y < 0.14) {
        float k = sv.y / 0.14;
        float drift = sv.y * 0.35 + sin(sv.y * 40.0 - t * 1.6) * 0.004;
        float w = 0.003 + sv.y * 0.12;
        float puff = fbm3(vec2(sv.x * 50.0, sv.y * 35.0 - t * 1.2));
        float smoke = smoothstep(w, 0.0, abs(sv.x - drift)) * smoothstep(0.3, 0.7, puff) * (1.0 - k);
        col = mix(col, vec3(0.52, 0.38, 0.44), smoke * 0.45);
    }
}

// The lamp's light: a beam sweeping round (brightest side-on), and a flare when it turns towards us.
void beam(inout vec3 col, vec2 q, vec2 lamp, float t) {
    float ang = t * 0.65;
    vec2 d = normalize(vec2(cos(ang), sin(ang) * 0.10 - 0.03));
    vec2 v = q - lamp;
    float along = dot(v, d);
    if (along > 0.0) {
        float perp = abs(v.x * d.y - v.y * d.x);
        float w = 0.004 + along * 0.06;
        float cone = smoothstep(w, 0.0, perp) * exp(-along / 0.9) * smoothstep(0.0, 0.03, along);
        float dust = 0.75 + 0.25 * fbm3(vec2(along * 6.0 - t * 0.3, perp * 40.0));
        col += vec3(1.0, 0.92, 0.70) * cone * dust * 0.30 * abs(cos(ang));
    }
    float facing = pow(max(sin(ang), 0.0), 10.0);
    float r = length(v);
    col += vec3(1.0, 0.90, 0.65) * (exp(-r / 0.006) * 0.8 + exp(-r / 0.05) * (0.12 + 0.5 * facing) + exp(-r / 0.2) * 0.12 * facing);
    col += vec3(1.0, 0.85, 0.60) * exp(-abs(v.y) / 0.0015) * exp(-abs(v.x) / 0.12) * 0.35 * facing;
}

// The sailboat's parts at b (relative to the middle of its waterline).
void boatParts(vec2 b, float aa, out float hull, out float mast, out float mainSail, out float jib) {
    float hw = mix(0.016, 0.026, clamp((b.y + 0.003) / 0.009, 0.0, 1.0));
    hull = smoothstep(hw + aa, hw - aa, abs(b.x)) * band(b.y, -0.003, 0.006, aa);
    mast = band(b.x, -0.0007, 0.0007, aa) * band(b.y, 0.006, 0.068, aa);
    float my = clamp((b.y - 0.010) / 0.055, 0.0, 1.0);
    mainSail = band(b.y, 0.010, 0.065, aa) * band(b.x, 0.0015, 0.0015 + 0.022 * (1.0 - my), aa);
    float jy = clamp((b.y - 0.009) / 0.050, 0.0, 1.0);
    jib = band(b.y, 0.009, 0.059, aa) * band(b.x, -0.0015 - 0.018 * (1.0 - jy), -0.0015, aa);
}

// A sailboat bobbing at b, its sails glowing with the sunset, a lantern at the masthead and its broken reflection.
void boat(inout vec3 col, vec2 b, float t, float aa) {
    b.y -= sin(t * 1.4) * 0.0012;
    b = rot(sin(t * 1.1) * 0.03) * b;
    if (abs(b.x) > 0.05 || b.y > 0.08 || b.y < -0.06) return;
    vec3 sail = vec3(1.0, 0.66, 0.45) * 0.80;
    vec3 dark = vec3(0.06, 0.04, 0.07);
    float hull, mast, mainSail, jib;
    if (b.y < -0.003) {
        float fade = 1.0 - smoothstep(0.0, 0.05, -b.y);
        float gaps = smoothstep(0.25, 0.6, sin(b.y * 900.0 + t * 5.0) * 0.5 + 0.5);
        vec2 mb = vec2(b.x + sin(b.y * 600.0 + t * 4.0) * 0.0025, -b.y - 0.006);
        boatParts(mb, aa * 2.0, hull, mast, mainSail, jib);
        col = mix(col, sail * 0.6, (mainSail + jib) * 0.45 * fade * gaps);
        col = mix(col, dark, clamp(hull + mast, 0.0, 1.0) * 0.55 * fade);
        return;
    }
    boatParts(b, aa, hull, mast, mainSail, jib);
    col = mix(col, sail * 0.85, jib);
    col = mix(col, sail, mainSail);
    col = mix(col, dark, clamp(hull + mast, 0.0, 1.0));
    col += vec3(1.0, 0.75, 0.40) * exp(-length(b - vec2(0.0, 0.069)) / 0.0025) * 0.7;
}

// A gull at q (its body at 0), wings beating with flap from -1 (down) to 1 (up).
float gull(vec2 q, float size, float flap, float aa) {
    vec2 g = q / size;
    if (abs(g.x) > 1.05 || abs(g.y) > 1.2) return 0.0;
    float f = flap * 0.5 + 0.5;
    float ax = abs(g.x);
    float yc = (ax * 1.2 - ax * ax) * mix(-0.35, 0.9, f) - ax * ax * 0.15;
    float th = 0.10 * (1.0 - ax * 0.75) + 0.02;
    float a = aa / size;
    float wings = smoothstep(th + a, th - a, abs(g.y - yc)) * smoothstep(1.0, 0.85, ax);
    float body = smoothstep(0.16 + a, 0.16 - a, length(g * vec2(1.0, 1.7)));
    return max(wings, body);
}

// One palm frond from the crown (v relative to it): an arching rib with thin leaflets hanging off it, swept towards
// the tip and longer on the lower side.
float frond(vec2 v, float ang, float len, float droop, float aa) {
    vec2 d = vec2(cos(ang), sin(ang));
    float u = dot(v, d);
    if (u < -0.004 || u > len * 1.05) return 0.0;
    float s = clamp(u / len, 0.0, 1.0);
    vec2 n = vec2(-d.y, d.x);
    if (n.y < 0.0) n = -n;
    float off = dot(v - d * u - vec2(0.0, -droop * s * s * s * 1.6 - droop * s * s * 0.4), n);
    float rib = smoothstep(len * 0.010 + aa, len * 0.010 - aa, abs(off)) * step(u, len);
    float env = len * mix(0.09, 0.17, step(off, 0.0)) * sin(PI * pow(s, 0.65));
    float spacing = len * 0.075;
    float along = u - abs(off) * 1.5;
    float stripe = abs(fract(along / spacing) - 0.5) * 2.0;
    float taper = abs(off) / max(env, 1e-4);
    float leaflet = smoothstep(0.92 - taper * 0.55 + 0.08, 0.92 - taper * 0.55 - 0.08, stripe) * smoothstep(env + aa, env - aa, abs(off)) * step(0.04, s);
    return max(rib, leaflet);
}

// A palm: a curved, ringed trunk from base, h tall, its crown bend to the side, swaying in the breeze.
float palm(vec2 q, vec2 base, float h, float bend, float sc, float t, float seed, float aa) {
    if (q.y < base.y - 0.01 || q.y > base.y + h + 0.16 * sc) return 0.0;
    float m = 0.0;
    float sway = sin(t * 0.9 + seed) * 0.006;
    float s = (q.y - base.y) / h;
    if (s >= 0.0 && s <= 1.0) {
        float cx = base.x + bend * s * s + sway * s * s;
        float hw = mix(0.0105, 0.0055, s) * sc;
        hw *= 0.90 + 0.10 * abs(sin(s * h * 260.0));
        m = smoothstep(hw + aa, hw - aa, abs(q.x - cx));
    }
    vec2 v = q - (base + vec2(bend + sway, h));
    if (abs(v.x) < 0.22 * sc && v.y > -0.20 * sc) {
        float wind = sin(t * 0.7 + seed) * 0.05;
        for (int i = 0; i < 9; i++) {
            float fi = float(i);
            float ang = -0.15 + fi * 0.41 + (hash11(fi + seed) - 0.5) * 0.22 + sin(t * 1.3 + fi * 1.7 + seed) * 0.035 + wind;
            float len = (0.14 + 0.05 * hash11(fi * 3.1 + seed)) * sc * (1.0 - 0.30 * pow(max(sin(ang), 0.0), 4.0));
            float droop = (0.09 + 0.07 * abs(cos(ang))) * sc;
            m = max(m, frond(v, ang, len, droop, aa));
        }
        for (int i = 0; i < 3; i++) {
            vec2 o = vec2((float(i) - 1.0) * 0.006, -0.008 - abs(float(i) - 1.0) * 0.003) * sc;
            m = max(m, smoothstep(0.0055 * sc + aa, 0.0055 * sc - aa, length(v - o)));
        }
    }
    return m;
}

// All three palms at q.
float palms(vec2 q, float aspect, float t, float aa) {
    float m = palm(q, vec2(aspect - 0.34, 0.06), 0.42, -0.09, 0.90, t, 1.3, aa);
    m = max(m, palm(q, vec2(aspect - 0.21, 0.08), 0.58, -0.14, 1.15, t, 4.1, aa));
    return max(m, palm(q, vec2(aspect - 0.05, 0.10), 0.34, -0.05, 0.80, t, 7.7, aa));
}

// A tuft of beach grass rooted at base.
float tuft(vec2 q, vec2 base, float h, float t, float seed, float aa) {
    vec2 v = q - base;
    if (v.y < 0.0 || v.y > h || abs(v.x) > h) return 0.0;
    float m = 0.0;
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float lean = (fi - 3.0) * 0.16 + (hash11(fi + seed) - 0.5) * 0.2 + sin(t * 1.5 + fi + seed) * 0.04;
        float len = h * (0.55 + 0.45 * hash11(fi * 2.3 + seed));
        float k = v.y / len;
        if (k > 1.0) continue;
        float cx = lean * len * k * k;
        float w = 0.0018 * (1.0 - k) + 0.0003;
        m = max(m, smoothstep(w + aa, w - aa, abs(v.x - cx)));
    }
    return m;
}

// The beach's waterline at x: under the screen on the left, rising to the right.
float shoreY(float x, float aspect) {
    return -0.03 + 0.19 * smoothstep(aspect * 0.52, aspect * 0.98, x) + (fbm3(vec2(x * 3.0, 1.0)) - 0.5) * 0.025;
}

void main() {
    vec2 res = max(Params.yz, vec2(1.0));
    vec2 uv = texCoord;
    float aspect = res.x / res.y;
    vec2 p = vec2(uv.x * aspect, uv.y);
    float t = Params.x;
    float px = 1.0 / res.y;
    float aa = px * 1.2;
    float cx = 0.5 * aspect;
    vec2 lean = Mouse.xy - 0.5;
    float mouseD = length(p - vec2(Mouse.x * aspect, Mouse.y));

    vec2 sun = vec2(cx - lean.x * 0.01, HOR + 0.028);
    float sunR = 0.058;
    vec2 ps = p - lean * 0.005;   // the sky, which barely moves with the cursor

    // Sky -----------------------------------------------------------------------------------------------------------
    vec3 col = skyCol(uv.y) + sunGlow(ps, sun);
    if (uv.y >= HOR) {
        float dark = smoothstep(0.60, 0.92, uv.y);
        float s = stars(ps, 70.0, t, px) + stars(ps + 4.3, 140.0, t * 1.3, px) * 0.6;
        col += vec3(0.90, 0.95, 1.0) * s * dark;
        col += vec3(1.0, 0.95, 0.85) * shootingStars(ps, aspect, t, px) * dark;

        // A thin crescent moon, its lit edge towards the sun.
        vec2 mp = vec2(aspect * 0.86, 0.86);
        float md = length(ps - mp);
        float crescent = smoothstep(0.021 + aa, 0.021 - aa, md) * smoothstep(0.019 - aa, 0.019 + aa, length(ps - mp - vec2(0.007, 0.006)));
        col += vec3(1.0, 0.92, 0.80) * exp(-md / 0.05) * 0.06;
        col = mix(col, vec3(1.0, 0.95, 0.86), crescent * 0.9);

        // Cirrus, lit pink.
        if (uv.y > 0.6) {
            float c = cirrus(ps + vec2(t * 0.004, 0.0));
            col = mix(col, vec3(0.98, 0.58, 0.62), c * 0.35);
        }

        // The cloud bank, lit from below by the sun: bright where little cloud lies between it and the sun.
        if (uv.y > 0.46 && uv.y < 0.96) {
            vec2 cq = p - lean * 0.012 + vec2(t * 0.007, 0.0);
            vec2 sunQ = sun + vec2(t * 0.007, 0.0);
            float d = bank(cq);
            if (d > 0.0) {
                vec2 toSun = normalize(sunQ - cq);
                float d2 = bank(cq + toSun * 0.035);
                float light = clamp(clamp(1.0 - d2 * 1.3, 0.0, 1.0) * 0.75 + (1.0 - d) * 0.35, 0.0, 1.0);
                float warm = exp(-length((p - sun) * vec2(0.7, 1.0)) / 0.6);
                vec3 litCol = mix(vec3(0.92, 0.42, 0.48), vec3(1.0, 0.70, 0.45), warm);
                vec3 shadowCol = mix(vec3(0.22, 0.12, 0.26), vec3(0.38, 0.20, 0.36), warm);
                vec3 cloud = mix(shadowCol, litCol, light) * (1.0 + 0.15 * exp(-mouseD / 0.15));
                col = mix(col, cloud, d * 0.95);
            }
        }

        // Shafts of light fanning up from the sun.
        vec2 rv = ps - sun;
        float rl = length(rv);
        float ray = smoothstep(0.35, 0.95, vnoise(rv / max(rl, 1e-4) * 9.0 + vec2(t * 0.03, 0.0)));
        col += vec3(1.0, 0.65, 0.40) * ray * exp(-rl / 0.55) * smoothstep(0.0, 0.05, uv.y - HOR) * 0.06;

        // The sun, half set: yellow-white above, deepening to red at the waterline, darker at the limb.
        float sd = length(ps - sun);
        float disc = smoothstep(sunR + aa, sunR - aa, sd);
        vec3 sunCol = mix(vec3(1.0, 0.50, 0.22), vec3(1.0, 0.93, 0.72), smoothstep(-sunR, sunR * 0.8, ps.y - sun.y));
        sunCol *= 0.85 + 0.15 * sqrt(max(0.0, 1.0 - (sd / sunR) * (sd / sunR)));
        col = mix(col, sunCol, disc);

        // Cloud towers on the horizon, backlit: dark bodies with bright tops.
        if (uv.y < 0.56) {
            float rim;
            vec2 tq = p - lean * 0.008 + vec2(t * 0.003, 0.0);
            float tw = towers(tq, sun.x + t * 0.003, rim);
            if (tw > 0.0) {
                vec3 body = mix(skyCol(uv.y), vec3(0.45, 0.20, 0.32), 0.55) * (0.85 + 0.3 * fbm3(tq * vec2(14.0, 20.0)));
                body = mix(body, skyCol(HOR + 0.01) * 0.9, smoothstep(0.03, 0.0, uv.y - HOR) * 0.5);
                float warm = exp(-abs(p.x - sun.x) / 0.5);
                body += vec3(1.0, 0.66, 0.45) * rim * (0.25 + 0.45 * warm);
                col = mix(col, body, tw);
            }
        }

        // Stratus across the sun.
        float st = stratus(ps, t);
        if (st > 0.0) {
            vec3 sc = mix(vec3(0.58, 0.22, 0.30), vec3(1.0, 0.76, 0.50), exp(-abs(ps.x - sun.x) / 0.15));
            sc = mix(sc, vec3(0.92, 0.45, 0.28), disc * 0.7);
            col = mix(col, sc, st * 0.75);
        }
    } else {
        // Sea ---------------------------------------------------------------------------------------------------------
        float dy = HOR - uv.y;
        float detail = smoothstep(0.0, 0.05, dy);
        float wz = 1.0 / (dy + 0.003);
        float wx = (p.x - cx - lean.x * 0.03 * dy) * wz;
        float e = 0.05;
        vec2 wa = vec2(wx * 1.2 + t * 0.15, wz * 3.0 - t * 0.6);
        vec2 wb = vec2(wx * 4.0 - t * 0.3, wz * 9.0 + t * 0.8);
        float h = fbm3(wa) * 0.6 + vnoise(wb) * 0.4;
        float hx = fbm3(wa + vec2(1.2 * e, 0.0)) * 0.6 + vnoise(wb + vec2(4.0 * e, 0.0)) * 0.4;
        float hz = fbm3(wa + vec2(0.0, 3.0 * e)) * 0.6 + vnoise(wb + vec2(0.0, 9.0 * e)) * 0.4;
        vec2 nrm = vec2(hx - h, hz - h) / e * detail;

        // The sky mirrored in it, bent by the waves, and the dark water showing through near us.
        vec2 rq = vec2(p.x + nrm.x * 0.006, HOR + dy * 0.9 + nrm.y * 0.006);
        vec3 refl = skyCol(rq.y) + sunGlow(rq, sun);
        float fresnel = mix(0.9, 0.45, smoothstep(0.0, 0.25, dy));
        vec3 deep = vec3(0.05, 0.05, 0.12) + skyCol(HOR + 0.4) * 0.15;
        col = mix(deep, refl, fresnel) * (1.0 + (h - 0.5) * 0.3 * detail);

        // Swells: bright crests and dark troughs, closer together towards the horizon.
        float sw = sin(wz * 2.2 + fbm3(vec2(wx * 0.3, wz * 0.2)) * 5.0 - t * 1.2);
        col += vec3(1.0, 0.62, 0.42) * smoothstep(0.7, 1.0, sw) * detail * 0.08;
        col *= 1.0 - smoothstep(0.6, 1.0, -sw) * 0.08 * detail;

        // The sun's path: a column of glints widening towards us.
        float pathW = 0.02 + dy * 0.9;
        float path = exp(-abs(p.x - sun.x + nrm.x * 0.01) / pathW);
        float g = vnoise(vec2(wx * 6.0, wz * 14.0) + vec2(t * 0.7, -t * 2.0));
        float spark = smoothstep(0.62, 0.9, g + nrm.x * 0.05);
        col += vec3(1.0, 0.78, 0.50) * path * (0.18 + spark * 1.4 * detail + (1.0 - detail) * 0.5) * (1.0 - dy * 1.3);
        col += vec3(0.60, 0.45, 0.40) * exp(-mouseD / 0.18) * 0.06;
    }

    // A bright haze where sea meets sky.
    col += vec3(1.0, 0.72, 0.48) * (exp(-abs(uv.y - HOR) / 0.004) * 0.22 + exp(-abs(uv.y - HOR) / 0.03) * 0.07);

    // Far islands on the horizon, hazy, and their reflections.
    vec2 iq = p - lean * 0.006;
    float ih = max(isle(iq.x, cx + 0.36, 0.16, 0.036), max(isle(iq.x, cx + 0.58, 0.07, 0.020), isle(iq.x, cx + 0.14, 0.03, 0.008)));
    if (ih > 0.0) {
        vec3 haze = mix(skyCol(HOR + 0.03), vec3(0.32, 0.14, 0.26), 0.45);
        float above = uv.y - HOR;
        if (above >= 0.0) {
            col = mix(col, haze, smoothstep(ih + aa, ih - aa, above));
        } else {
            float wob = sin(uv.y * 700.0 + t * 3.0) * 0.004;
            float mih = max(isle(iq.x + wob, cx + 0.36, 0.16, 0.036), isle(iq.x + wob, cx + 0.58, 0.07, 0.020));
            col = mix(col, haze * 0.85, smoothstep(mih * 0.8, mih * 0.8 - 0.004, -above) * 0.5);
        }
    }

    // Two sea stacks with foam round their feet.
    vec2 rq2 = p - lean * 0.015;
    for (int i = 0; i < 2; i++) {
        vec2 c = i == 0 ? vec2(cx - 0.20, HOR - 0.012) : vec2(cx - 0.155, HOR - 0.008);
        float r = i == 0 ? 0.013 : 0.008;
        vec2 v = rq2 - c;
        if (abs(v.x) > 0.04 || abs(v.y) > 0.05) continue;
        float rock = smoothstep(r + aa, r - aa, length(v * vec2(1.0, 0.55) + vec2(0.0, (fbm3(v * 300.0) - 0.5) * 0.003))) * step(0.0, v.y);
        vec3 rc = vec3(0.10, 0.06, 0.10) + vec3(1.0, 0.55, 0.32) * smoothstep(-r * 0.2, r, v.x) * 0.20;
        col = mix(col, rc, rock);
        float foam = exp(-abs(length(v * vec2(1.0, 3.0)) - r) / 0.003) * step(v.y, 0.0) * smoothstep(0.35, 0.7, fbm3(v * 400.0 + t));
        col = mix(col, vec3(1.0, 0.85, 0.75), foam * 0.6);
    }

    // The sailboat.
    boat(col, p - lean * 0.012 - vec2(cx - 0.30 + sin(t * 0.02) * 0.04, HOR - 0.008), t, aa);

    // Gulls in a loose V, crossing the sky now and then.
    vec2 bq = p - lean * 0.012;
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float x = mod(-t * 0.025 + abs(fi - 3.0) * 0.04 + 0.9, aspect + 0.5) - 0.25;
        float y = 0.70 + abs(fi - 3.0) * 0.018 + sin(t * 0.4 + fi * 1.3) * 0.008;
        float size = 0.011 + hash11(fi * 4.3) * 0.004;
        float flap = sin(t * 5.0 + fi * 1.9);
        col = mix(col, vec3(0.10, 0.06, 0.10), gull(bq - vec2(x, y), size, flap, aa) * 0.85);
    }

    // The headland: dark rock with strata, a warm rim along its top and grass on the plateau.
    vec2 cq = p - lean * 0.025;
    if (cq.x < 0.80) {
        float top = cliffTop(cq.x);
        float s1 = smoothstep(0.29, 0.45, cq.x);
        float teeth = abs(fract(cq.x * 260.0 + noise1(cq.x * 90.0) * 2.0) - 0.5) * 2.0;
        float grass = 0.007 * (1.0 - teeth) * vnoise(vec2(cq.x * 40.0, 0.0)) * (1.0 - s1);
        float inside = smoothstep(aa, -aa, cq.y - top - grass);
        float below = top - cq.y;
        if (inside > 0.0) {
            // Slanted layers of rock, blocky cracks between them, and lit ledges on the sun side.
            vec2 sq = rot(-0.12) * cq;
            float strata = fbm(vec2(sq.x * 5.0, sq.y * 38.0));
            float rocky = fbm3(cq * 25.0);
            float crack = smoothstep(0.10, 0.0, abs(fract(sq.y * 30.0 + strata * 1.5) - 0.5)) * 0.35;
            vec3 rc = vec3(0.17, 0.09, 0.15) * (0.65 + 0.6 * strata) * (0.8 + 0.4 * rocky) * (1.0 - crack * 0.45);
            float sunSide = smoothstep(0.20, 0.44, cq.x) * step(HOR - 0.01, cq.y);
            rc += vec3(1.0, 0.50, 0.30) * sunSide * smoothstep(0.50, 0.80, strata) * 0.16;
            rc += skyCol(HOR + 0.15) * 0.10 * smoothstep(0.0, 0.25, cq.y);
            rc += vec3(1.0, 0.55, 0.32) * exp(-max(below, 0.0) / 0.004) * 0.55;
            rc = mix(rc, vec3(0.05, 0.07, 0.05), smoothstep(0.0, -0.002, below) * (1.0 - s1));
            rc *= mix(1.0, 0.65, smoothstep(HOR, 0.0, cq.y));
            col = mix(col, rc, inside);
        } else if (uv.y < HOR) {
            // Surf breaking along its foot.
            float d = cq.y - top - 0.004 * (sin(t * 1.1 + cq.x * 30.0) * 0.5 + 0.5);
            float foam = smoothstep(0.014, 0.0, d) * smoothstep(0.40, 0.65, fbm(cq * vec2(60.0, 90.0) + vec2(t * 0.6, -t * 0.3)));
            col = mix(col, vec3(1.0, 0.86, 0.78), foam * 0.75);
        }
        // Its reflection in the water to the right of the face.
        if (uv.y < HOR && inside <= 0.0) {
            float my = HOR + (HOR - cq.y);
            float wob = sin(cq.y * 650.0 + t * 3.0) * 0.003;
            float mt = cliffTop(cq.x + wob);
            float refl = smoothstep(0.004, -0.004, my - mt) * smoothstep(0.06, 0.0, HOR - cq.y);
            col = mix(col, col * 0.45, refl * 0.7);
        }
        lighthouse(col, cq, t, aa);
        beam(col, p, vec2(LX, PLATEAU - 0.004 + 0.15 + 0.017) + lean * 0.025, t);
    }

    // The beach in the foreground on the right: warm sand, wet sand mirroring the sky, and the surf running up it.
    vec2 fq = p - lean * 0.035;
    if (fq.x > aspect * 0.48) {
        float sy = shoreY(fq.x, aspect);
        float below = sy - fq.y;
        float swash = 0.012 + 0.010 * sin(t * 0.55 + fq.x * 1.5);
        if (below > 0.0) {
            vec3 sand = mix(vec3(0.68, 0.43, 0.33), vec3(0.24, 0.13, 0.15), smoothstep(0.0, 0.22, below));
            sand *= 0.92 + 0.16 * vnoise(fq * 900.0);
            sand *= 1.0 + 0.06 * sin(fq.x * 120.0 + fbm3(fq * 8.0) * 8.0 + fq.y * 40.0);
            vec3 skyRefl = skyCol(HOR + 0.12) + sunGlow(vec2(fq.x, HOR + 0.1), sun) * 0.6;
            float wet = band(below, swash, swash + 0.028, 0.006);
            sand = mix(sand, sand * 0.55 + skyRefl * 0.28, wet * 0.85);
            if (below < swash) {
                sand = mix(sand * 0.5, skyRefl * 0.75, 0.65);
                sand += vec3(1.0, 0.78, 0.5) * smoothstep(0.75, 0.95, vnoise(fq * vec2(300.0, 900.0) + t * 2.0)) * 0.25;
            }
            float edge = smoothstep(0.004, 0.0, abs(below - swash)) * (0.55 + 0.45 * fbm3(fq * vec2(200.0, 60.0) + t));
            sand = mix(sand, vec3(1.0, 0.88, 0.80), edge * 0.85);
            col = mix(col, sand, smoothstep(0.0, aa * 2.0, below));
            col = mix(col, vec3(0.06, 0.04, 0.06), max(tuft(fq, vec2(aspect - 0.27, 0.035), 0.05, t, 2.0, aa),
                    max(tuft(fq, vec2(aspect - 0.12, 0.05), 0.06, t, 5.0, aa), tuft(fq, vec2(aspect - 0.45, 0.01), 0.04, t, 9.0, aa))));
        } else {
            // A wave breaking a little way out.
            float near = smoothstep(aspect * 0.55, aspect * 0.8, fq.x);
            float wy = 0.022 + 0.005 * sin(t * 0.55 + fq.x * 1.5 + 1.5);
            float crest = smoothstep(0.005, 0.0, abs(-below - wy)) * smoothstep(0.35, 0.7, fbm3(fq * vec2(80.0, 30.0) - vec2(t * 0.4, 0.0)));
            col = mix(col, vec3(1.0, 0.86, 0.78), crest * near * 0.7);
            col = mix(col, col * 0.85, smoothstep(0.0, wy, -below) * (1.0 - smoothstep(wy, wy + 0.01, -below)) * near * 0.3);
        }
    }

    // The palms: silhouettes with a warm rim on the side facing the sun.
    if (fq.x > aspect * 0.55) {
        float m = palms(fq, aspect, t, aa);
        if (m > 0.0) {
            float lit = m * (1.0 - palms(fq - vec2(0.003, -0.001), aspect, t, aa));
            vec3 pc = vec3(0.06, 0.035, 0.06) + vec3(1.0, 0.52, 0.30) * lit * 0.55;
            col = mix(col, pc, m);
        }
    }

    vec2 v = uv - 0.5;
    col *= 1.0 - dot(v, v) * 0.5;
    col += (hash21(gl_FragCoord.xy + fract(t) * 61.0) - 0.5) / 255.0;
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
