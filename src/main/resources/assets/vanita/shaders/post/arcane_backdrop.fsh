#version 330
#extension GL_ARB_separate_shader_objects : require

// The Arcane menu theme: a ruined temple courtyard at night. A violet nebula and a full moon hang over far ridges
// with a castle on them, floating islands drip light, a colonnade stands behind, and in the middle a stone ring on a
// dais swirls with light, its runes pulsing and rocks orbiting it. Braziers burn either side, lines inlaid in the
// floor lead to the dais, broken columns, vines, grass and crystals frame the scene, and sparks, motes and fog drift
// through it.

layout(std140) uniform TitleConfig {
    vec4 Params;  // x: seconds, y: target width, z: target height
    vec4 Moon;    // xy: the moon's centre (0 to 1, y up), z: its radius as a fraction of the height
    vec4 Mouse;   // xy: the eased cursor (0 to 1, y up)
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;
// Where the courtyard's floor meets the far ridges, and how quickly the floor recedes towards it.
const float HOR = 0.30;
const float FOCAL = 0.10;
// The ring's inner and outer radius, and its centre's height.
const float R_IN = 0.30;
const float R_OUT = 0.355;
const float RING_Y = 0.50;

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

float sdBox(vec2 p, vec2 b) {
    vec2 d = abs(p) - b;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}

vec2 rot(vec2 p, float a) {
    float c = cos(a);
    float s = sin(a);
    return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
}

float cover(float d, float aa) {
    return smoothstep(aa, -aa, d);
}

// A ridge line with sharp peaks, from folded noise.
float ridges(float x, float freq, float seed) {
    float h = 0.0;
    float a = 0.5;
    float f = freq;
    for (int i = 0; i < 4; i++) {
        float n = vnoise(vec2(x * f, seed + float(i) * 7.3));
        h += a * (1.0 - abs(n * 2.0 - 1.0));
        a *= 0.45;
        f *= 2.17;
    }
    return h;
}

// Stars in one grid layer: `density` of the cells hold one, the brightest few with a soft cross.
float starLayer(vec2 p, float cells, float density, float t, float px) {
    vec2 g = p * cells;
    vec2 id = floor(g);
    float h = hash21(id);
    if (h > density) return 0.0;
    vec2 off = vec2(hash21(id + 7.1), hash21(id + 3.3)) - 0.5;
    vec2 d = (fract(g) - 0.5 - off * 0.6) / cells;
    float tw = 0.55 + 0.45 * sin(t * (0.8 + 2.2 * hash21(id + 1.9)) + h * 60.0);
    float s = smoothstep(px * 1.5, 0.0, length(d));
    if (h < density * 0.12) {
        s += (smoothstep(px, 0.0, abs(d.x)) * exp(-abs(d.y) / (px * 5.0))
            + smoothstep(px, 0.0, abs(d.y)) * exp(-abs(d.x) / (px * 5.0))) * 0.6;
    }
    return s * tw;
}

// Now and then a meteor streaks across the upper sky.
float meteor(vec2 p, float aspect, float t, float px) {
    float period = 9.0;
    float n = floor(t / period);
    float life = fract(t / period) * period;
    if (life > 0.8) return 0.0;
    float f = life / 0.8;
    vec2 start = vec2((0.15 + 0.6 * hash11(n * 3.7)) * aspect, 0.82 + 0.12 * hash11(n * 5.1));
    vec2 dir = normalize(vec2(0.8, -0.5));
    vec2 rel = p - (start + dir * f * 0.5);
    float along = dot(rel, -dir);
    float across = abs(rel.x * dir.y - rel.y * dir.x);
    return smoothstep(0.18, 0.0, along) * step(0.0, along) * smoothstep(px * 1.6, 0.0, across) * sin(f * PI);
}

// A rock floating in the sky, centred on c at scale s: a grassy slab on a jagged point, two broken pillars and a
// lintel on top. Signed distance in screen units.
float island(vec2 p, vec2 c, float s, float seed) {
    vec2 q = (p - c) / s;
    float jag = (vnoise(vec2(q.y * 6.0, seed)) - 0.5) * 0.30 + (vnoise(vec2(q.y * 17.0, seed + 3.0)) - 0.5) * 0.12;
    float w = mix(1.0, 0.04, clamp(-q.y / 1.4, 0.0, 1.0)) + jag * step(q.y, 0.0);
    float topY = 0.07 + 0.04 * vnoise(vec2(q.x * 7.0, seed + 1.0));
    float body = max(abs(q.x) - w, max(q.y - topY, -1.4 - q.y));
    float pa = sdBox(q - vec2(-0.45, 0.33), vec2(0.07, 0.26));
    float pb = sdBox(q - vec2(0.30, 0.24), vec2(0.07, 0.16));
    float lintel = sdBox(q - vec2(-0.30, 0.62), vec2(0.24, 0.04));
    return min(body, min(min(pa, pb), lintel)) * s;
}

// A castle on a far ridge, its base at `base` and `s` across: a crenellated wall and four towers with pointed roofs.
float castle(vec2 p, vec2 base, float s) {
    vec2 q = (p - base) / s;
    float d = sdBox(q - vec2(0.0, 0.25), vec2(0.95, 0.35));
    float teeth = max(sdBox(q - vec2(0.0, 0.64), vec2(0.95, 0.05)), sin(q.x * 30.0) * 0.05);
    d = min(d, teeth);
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float x = -0.95 + fi * 0.63;
        float h = 0.75 + 0.5 * hash11(fi * 3.3 + 1.0) + (i == 1 ? 0.7 : 0.0);
        float w = 0.13 + 0.04 * hash11(fi * 5.1);
        d = min(d, sdBox(q - vec2(x, h * 0.5), vec2(w, h * 0.5)));
        vec2 r = q - vec2(x, h);
        d = min(d, max((abs(r.x) * 3.0 + r.y - w * 3.6) / 3.16, -r.y));
    }
    return d * s;
}

// The lit windows of the castle above.
float castleWindows(vec2 p, vec2 base, float s, float t, float px) {
    vec2 q = (p - base) / s;
    float g = 0.0;
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        if (hash11(fi * 9.7 + 2.0) < 0.3) continue;
        float x = -0.95 + fi * 0.63;
        float h = 0.75 + 0.5 * hash11(fi * 3.3 + 1.0) + (i == 1 ? 0.7 : 0.0);
        float d = length((q - vec2(x, h * 0.72)) * s);
        float flick = 0.75 + 0.25 * sin(t * (1.3 + fi) + fi * 4.0);
        g += (smoothstep(px * 1.6, 0.0, d) + exp(-d / (px * 4.0)) * 0.4) * flick;
    }
    return g;
}

// One glyph carved in the ring: a stem and, picked by h, bars, a slash or a loop. q runs 0 to 1 across its cell.
float rune(vec2 q, float h) {
    q = (q - 0.5) * vec2(1.0, 1.25);
    float w = 0.075;
    float g = smoothstep(w, w * 0.4, abs(q.x)) * step(abs(q.y), 0.42);
    if (fract(h * 7.0) > 0.5) g = max(g, smoothstep(w, w * 0.4, abs(q.y - 0.30)) * step(abs(q.x), 0.28));
    if (fract(h * 13.0) > 0.5) g = max(g, smoothstep(w, w * 0.4, abs(q.y + 0.25)) * step(abs(q.x), 0.22));
    if (fract(h * 29.0) > 0.45) g = max(g, smoothstep(w, w * 0.4, abs(q.x * 0.8 - q.y + 0.05)) * step(abs(q.x), 0.30) * step(abs(q.y), 0.40));
    if (fract(h * 53.0) > 0.6) g = max(g, smoothstep(w, w * 0.4, abs(length(q - vec2(0.0, 0.05)) - 0.20)));
    return g * step(abs(q.x), 0.45);
}

// Rocks orbiting the ring on a tilted path: the half behind it (front false) or the half in front.
void orbitRocks(inout vec3 col, vec2 p, vec2 pc, float t, bool front, float aa) {
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float ph = t * 0.12 + fi * (2.0 * PI / 7.0) + hash11(fi) * 0.4;
        float depth = sin(ph);
        if ((depth < 0.0) != front) continue;
        vec2 c = pc + vec2(cos(ph) * 0.47, depth * 0.10 + sin(t * 0.6 + fi * 1.7) * 0.012 - 0.03);
        float s = (0.010 + 0.008 * hash11(fi * 3.7)) * (1.0 - 0.25 * depth);
        vec2 q = rot(p - c, t * (0.2 + 0.3 * hash11(fi * 9.1)) + fi);
        float d = sdBox(q, vec2(s, s * 0.7)) - s * 0.3 + (vnoise(q / s * 2.5 + fi * 5.0) - 0.5) * s * 0.5;
        vec2 toRing = normalize(pc - c);
        float lit = smoothstep(-s, s * 1.2, dot(p - c, toRing));
        vec3 rc = vec3(0.05, 0.035, 0.08) + vec3(0.55, 0.30, 0.95) * lit * (front ? 0.55 : 0.35);
        col += vec3(0.50, 0.25, 0.90) * exp(-max(d, 0.0) / (s * 1.2)) * 0.06;
        col = mix(col, rc, cover(d, aa) * (front ? 1.0 : 0.85));
    }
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
    float u = uv.x;
    vec2 lean = Mouse.xy - 0.5;
    vec2 mouseP = vec2(Mouse.x * aspect, Mouse.y);

    // Each layer follows the cursor a little, the near ones more.
    vec2 pFar = p - lean * vec2(0.008, 0.003);
    vec2 pMid = p - lean * vec2(0.020, 0.006);
    vec2 pNear = p - lean * vec2(0.035, 0.010);
    vec2 pFront = p - lean * vec2(0.060, 0.016);
    vec2 pc = vec2(cx, RING_Y);
    float near = exp(-length(mouseP - (pc + lean * vec2(0.035, 0.010))) / 0.30);
    float pulse = 0.5 + 0.5 * sin(t * 0.9);

    // The sky: violet over the ridges, night blue above, and a glow where the ring stands.
    vec3 col = mix(vec3(0.17, 0.07, 0.30), vec3(0.06, 0.04, 0.16), smoothstep(HOR, 0.68, uv.y));
    col = mix(col, vec3(0.012, 0.014, 0.045), smoothstep(0.62, 1.0, uv.y));
    col += vec3(0.40, 0.14, 0.60) * exp(-length((pNear - vec2(cx, HOR)) * vec2(0.55, 1.3)) / 0.30) * 0.40;

    // A nebula in a diagonal band, with dark lanes of dust through it.
    float skyMask = smoothstep(HOR + 0.08, 0.55, uv.y);
    vec2 np = pFar * 1.4 + vec2(t * 0.004, 0.0);
    vec2 nw = vec2(fbm3(np + 3.1), fbm3(np + 7.4));
    float neb = fbm(np * 1.7 + nw * 1.5);
    float band = exp(-pow((p.y - 0.78 + (p.x - cx) * 0.22) / 0.17, 2.0));
    vec3 nebCol = mix(vec3(0.42, 0.12, 0.62), vec3(0.10, 0.32, 0.62), smoothstep(0.35, 0.65, fbm3(np * 0.7 + 11.0)));
    col += nebCol * smoothstep(0.42, 0.85, neb) * (0.20 + 0.70 * band) * 0.55 * skyMask;
    col *= 1.0 - smoothstep(0.55, 0.78, fbm3(np * 3.2 + 4.0)) * band * 0.40 * skyMask;

    // Stars, thicker in the band, and a meteor now and then.
    float stars = starLayer(pFar, 70.0, 0.06, t, px) + starLayer(pFar + 3.7, 150.0, 0.04 + 0.22 * band, t * 1.3, px) * 0.7;
    col += vec3(0.88, 0.84, 1.0) * stars * smoothstep(HOR + 0.12, 0.6, uv.y);
    col += vec3(1.0, 0.92, 1.0) * meteor(pFar, aspect, t, px) * smoothstep(0.5, 0.8, uv.y);

    // The moon: a full disc with seas and craters, a halo around it.
    vec2 mc = vec2(aspect * 0.76, 0.83) - lean * vec2(0.012, 0.004);
    float mr = 0.068;
    float mdist = length(p - mc);
    col += vec3(0.55, 0.40, 0.95) * exp(-max(mdist - mr, 0.0) / 0.05) * 0.25;
    col += vec3(0.35, 0.25, 0.75) * exp(-max(mdist - mr, 0.0) / 0.22) * 0.12;
    float moonCover = cover(mdist - mr, aa);
    if (moonCover > 0.0) {
        vec2 mq = (p - mc) / mr;
        float limb = sqrt(max(1.0 - dot(mq, mq), 0.0));
        float maria = smoothstep(0.48, 0.66, fbm3(mq * 1.7 + 8.0));
        float craters = fbm(mq * 3.5 + 2.0);
        vec3 surf = vec3(0.95, 0.91, 1.0) * (0.80 + 0.25 * craters) * (1.0 - 0.28 * maria) * (0.62 + 0.38 * limb);
        col = mix(col, surf, moonCover);
    }

    // Thin clouds drifting past, silvered near the moon.
    float cl = fbm(vec2(pFar.x * 1.1 + t * 0.010, pFar.y * 3.6) + vec2(fbm3(vec2(pFar.x * 2.1 - t * 0.006, pFar.y * 5.0)) * 0.9, 0.0));
    float cloudBand = smoothstep(0.48, 0.62, uv.y) * (1.0 - smoothstep(0.92, 1.0, uv.y));
    float moonLit = exp(-mdist / 0.28);
    col = mix(col, mix(vec3(0.08, 0.05, 0.16), vec3(0.55, 0.46, 0.85), moonLit), smoothstep(0.52, 0.74, cl) * cloudBand * 0.75);
    col += vec3(0.70, 0.60, 1.0) * smoothstep(0.48, 0.54, cl) * (1.0 - smoothstep(0.54, 0.62, cl)) * moonLit * cloudBand * 0.45;

    // Floating islands, lit by the moon on one side, their undersides dripping light.
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        vec2 ic = i == 0 ? vec2(aspect * 0.22, 0.70) : (i == 1 ? vec2(aspect * 0.79, 0.58) : vec2(aspect * 0.36, 0.90));
        float is = i == 0 ? 0.060 : (i == 1 ? 0.045 : 0.024);
        ic.y += sin(t * 0.45 + fi * 2.1) * 0.006;
        vec2 ip = p - lean * vec2(0.010 + is * 0.15, 0.004);
        float d = island(ip, ic, is, fi * 13.0);
        float dLit = island(ip + normalize(mc - ic) * 0.004, ic, is, fi * 13.0);
        float haze = i == 2 ? 0.55 : 0.25;
        vec3 rock = mix(vec3(0.045, 0.03, 0.08), vec3(0.20, 0.11, 0.32), haze);
        rock += vec3(0.50, 0.42, 0.80) * (1.0 - cover(dLit, aa)) * 0.35;
        rock += vec3(0.40, 0.20, 0.70) * smoothstep(0.0, -1.2 * is, ip.y - ic.y) * 0.12;
        col = mix(col, rock, cover(d, aa));
        vec2 tip = ic + vec2(0.0, -1.25 * is);
        col += vec3(0.45, 0.65, 1.0) * exp(-length(ip - tip) / (is * 0.45)) * 0.35;
        for (int k = 0; k < 3; k++) {
            float fk = float(k);
            float life = fract(t * 0.25 + fk * 0.33 + fi * 0.21);
            vec2 drop = tip + vec2((hash11(fk + fi * 5.0) - 0.5) * is * 0.4, -life * 0.20);
            col += vec3(0.55, 0.75, 1.0) * smoothstep(px * 1.8, 0.0, length(ip - drop)) * (1.0 - life);
        }
    }

    // Two ranges of ridges: the far one pale with haze, the near one dark with a castle on it.
    float side = abs(u - 0.5) * 2.0;
    float farAmp = 0.16 * (0.45 + 0.75 * side);
    float farH = HOR + 0.015 + ridges(pFar.x, 1.3, 3.0) * farAmp;
    float farSlope = (ridges(pFar.x + 0.004, 1.3, 3.0) - ridges(pFar.x, 1.3, 3.0)) * farAmp / 0.004;
    vec3 farCol = vec3(0.15, 0.08, 0.26) + vec3(0.40, 0.32, 0.65) * clamp(-farSlope * 0.5, 0.0, 1.0) * 0.18;
    col = mix(col, farCol, cover(pFar.y - farH, aa));
    float nearAmp = 0.11 * (0.25 + 1.0 * side);
    float nearH = HOR + 0.005 + ridges(pMid.x, 2.2, 9.0) * nearAmp;
    float nearSlope = (ridges(pMid.x + 0.004, 2.2, 9.0) - ridges(pMid.x, 2.2, 9.0)) * nearAmp / 0.004;
    vec3 nearCol = vec3(0.065, 0.04, 0.11) + vec3(0.40, 0.32, 0.65) * clamp(-nearSlope * 0.5, 0.0, 1.0) * 0.10;
    col = mix(col, nearCol, cover(pMid.y - nearH, aa));
    float castleX = aspect * 0.22;
    vec2 castleBase = vec2(castleX, HOR + 0.005 + ridges(castleX, 2.2, 9.0) * 0.11 * (0.25 + 1.0 * abs(0.22 - 0.5) * 2.0) - 0.01);
    col = mix(col, nearCol, cover(castle(pMid, castleBase, 0.035), aa));
    col += vec3(1.0, 0.70, 0.45) * castleWindows(pMid, castleBase, 0.035, t, px) * 0.9;

    // The courtyard's floor: flagstones in perspective, two inlaid lines glowing in pulses towards the dais, a pool
    // of the ring's light in the middle and the braziers' either side, fading into the haze further away.
    if (pNear.y < HOR) {
        float fy = max(HOR - pNear.y, 1e-4);
        float z = FOCAL / fy;
        vec2 w = vec2((pNear.x - cx) * z, z) * 5.0;
        vec2 tw = vec2(w.x + 0.5 * mod(floor(w.y), 2.0), w.y);
        vec2 fw = max(fwidth(tw), vec2(1e-5));
        vec2 lineD = (0.5 - abs(fract(tw) - 0.5)) / fw;
        float grout = (1.0 - smoothstep(0.5, 1.5, min(lineD.x, lineD.y))) * (1.0 - smoothstep(0.12, 0.45, max(fw.x, fw.y)));
        float tv = hash21(floor(tw));
        vec3 stone = vec3(0.085, 0.065, 0.12) * (0.75 + 0.5 * tv) * (0.80 + 0.35 * fbm3(tw * 2.3));
        stone *= 1.0 - grout * 0.65;
        float crack = smoothstep(0.015, 0.0, abs(fbm3(tw * 1.3 + 7.0) - 0.5)) * (1.0 - smoothstep(0.1, 0.3, max(fw.x, fw.y)));
        stone *= 1.0 - crack * 0.5;
        float wPortal = FOCAL / (HOR - 0.06) * 5.0;
        float pool = exp(-length(vec2(w.x * 0.7, w.y - wPortal)) / 2.0);
        float braziers = exp(-length(vec2(abs(w.x) - 1.05, w.y - wPortal)) / 0.7) * (0.85 + 0.15 * sin(t * 11.0));
        vec3 floorCol = stone * (0.45 + vec3(1.6, 0.9, 2.4) * pool * (0.8 + 0.4 * near) + vec3(1.4, 0.8, 2.2) * braziers * 0.6);
        float lane = abs(abs(w.x) - 1.25);
        float laneW = max(fwidth(w.x), 1e-5);
        float inlay = 1.0 - smoothstep(0.035, 0.035 + laneW * 1.5, lane);
        float lanePulse = 0.30 + 0.70 * pow(0.5 + 0.5 * sin(w.y * 1.4 + t * 2.2), 4.0);
        floorCol += vec3(0.60, 0.35, 1.0) * inlay * lanePulse * (1.0 - smoothstep(0.2, 0.6, laneW)) * 0.9;
        floorCol += vec3(0.50, 0.25, 0.90) * exp(-lane / 0.25) * lanePulse * 0.06;
        col = mix(floorCol, vec3(0.20, 0.10, 0.32), 1.0 - exp(-max(z - 0.3, 0.0) * 0.35));
    }

    // Mist where the floor meets the ridges.
    float mist = exp(-pow((p.y - HOR - 0.02) / 0.055, 2.0)) * (0.45 + 0.55 * fbm3(vec2(pFar.x * 2.0 + t * 0.02, p.y * 6.0)));
    col = mix(col, vec3(0.28, 0.13, 0.42), mist * 0.55);

    // A colonnade behind the ring: columns with capitals, some broken, a beam over the whole ones.
    {
        float cell = 0.105;
        float baseY = 0.255;
        float rel = (pMid.x - cx) / cell;
        float id = floor(rel);
        float d = 1e5;
        float bestX = 0.0;
        for (int k = -1; k <= 1; k++) {
            float c = id + float(k);
            float x0 = cx + (c + 0.5) * cell;
            float hs = hash11(c * 7.13 + 2.0);
            bool broken = hs < 0.35;
            float colH = broken ? 0.05 + 0.20 * hs : 0.15;
            float hw = 0.011;
            vec2 r = pMid - vec2(x0, baseY);
            float shaft = sdBox(r - vec2(0.0, colH * 0.5), vec2(hw, colH * 0.5));
            if (broken) shaft = max(shaft, r.y - colH + (vnoise(vec2(r.x * 300.0, c)) - 0.5) * 0.014);
            float part = min(shaft, sdBox(r - vec2(0.0, 0.004), vec2(hw * 1.5, 0.004)));
            if (!broken) part = min(part, sdBox(r - vec2(0.0, colH - 0.003), vec2(hw * 1.6, 0.005)));
            if (part < d) {
                d = part;
                bestX = x0;
            }
        }
        float bc = floor(rel - 0.5);
        bool beam = hash11(bc * 7.13 + 2.0) >= 0.35 && hash11((bc + 1.0) * 7.13 + 2.0) >= 0.35 && hash11(bc * 3.9) > 0.3;
        if (beam) d = min(d, sdBox(pMid - vec2(cx + (bc + 1.0) * cell, baseY + 0.158), vec2(cell * 0.5 + 0.012, 0.007)));
        d = max(d, 0.30 - abs(pMid.x - cx));
        float xn = clamp((pMid.x - bestX) / 0.011, -1.0, 1.0);
        float toRing = -sign(pMid.x - cx);
        vec3 cc = vec3(0.075, 0.048, 0.115);
        cc += vec3(0.45, 0.38, 0.70) * smoothstep(0.4, 1.0, xn) * 0.12;
        cc += vec3(0.55, 0.30, 0.95) * smoothstep(0.4, 1.0, xn * toRing) * 0.20 * exp(-abs(pMid.x - cx) / 0.5);
        cc = mix(cc, vec3(0.28, 0.13, 0.42), 0.25 + 0.35 * smoothstep(baseY + 0.05, baseY, pMid.y));
        col = mix(col, cc, cover(d, aa));
    }

    // Light pouring out of the ring in rays, and its halo.
    vec2 rq = pNear - pc;
    float rl = length(rq);
    vec2 rdir = rq / max(rl, 1e-4);
    float rays = smoothstep(0.45, 0.95, vnoise(rdir * 5.0 + vec2(t * 0.08, 0.0)) * 0.6 + vnoise(rdir * 13.0 - vec2(0.0, t * 0.12)) * 0.4);
    col += vec3(0.55, 0.28, 1.0) * rays * exp(-max(rl - R_OUT, 0.0) / 0.30) * smoothstep(R_IN, R_OUT + 0.01, rl) * 0.26;
    col += vec3(0.50, 0.25, 0.95) * exp(-max(rl - R_OUT, 0.0) / 0.07) * (0.18 + 0.08 * pulse + 0.10 * near);

    orbitRocks(col, pNear, pc, t, false, aa);

    // The ring's inside: a swirl winding into a bright core, stars streaming in along it.
    vec2 q = pNear - pc;
    float r = length(q);
    float a = atan(q.y, q.x);
    if (r < R_IN + aa) {
        float rn = r / R_IN;
        vec2 tq = rot(q / R_IN, t * 0.25 + (1.0 - rn) * 2.8);
        float n = fbm(tq * 2.6 + vec2(fbm3(tq * 1.8 - t * 0.12), fbm3(tq * 1.8 + 4.0 + t * 0.1)) * 1.2);
        float arms = 0.5 + 0.5 * sin(3.0 * a + t * 0.9 + log(max(rn, 0.03)) * 5.0);
        float v = clamp(n * 0.8 + arms * 0.45 - 0.2, 0.0, 1.0);
        vec3 inner = mix(vec3(0.05, 0.02, 0.14), vec3(0.40, 0.12, 0.72), smoothstep(0.15, 0.6, v));
        inner = mix(inner, vec3(0.90, 0.70, 1.0), smoothstep(0.62, 0.95, v) * 0.8);
        float su = (a / (2.0 * PI) + 0.5) * 40.0;
        float sv = -log(max(rn, 0.02)) * 6.0 + t * 0.8;
        vec2 sid = vec2(mod(floor(su), 40.0), floor(sv));
        vec2 sf = fract(vec2(su, sv)) - 0.5;
        float star = hash21(sid) < 0.12 ? smoothstep(0.16, 0.0, length(sf * vec2(1.0, 0.6))) : 0.0;
        inner += vec3(0.85, 0.80, 1.0) * star * smoothstep(0.3, 0.6, rn) * 0.45;
        inner += vec3(0.95, 0.85, 1.0) * exp(-rn / 0.16) * 0.9;
        inner += vec3(0.65, 0.35, 1.0) * exp(-(1.0 - rn) / 0.05) * 0.6;
        // Now and then an arc crackles along the inner edge.
        float arcOn = step(0.72, hash11(floor(t * 5.0)));
        float arcR = R_IN - 0.012 + (vnoise(vec2(a * 9.0, t * 25.0)) - 0.5) * 0.012;
        inner += vec3(0.85, 0.75, 1.0) * smoothstep(px * 2.0, 0.0, abs(r - arcR)) * arcOn * step(0.6, vnoise(vec2(a * 3.0, floor(t * 5.0))));
        inner *= 0.88 + 0.12 * pulse + 0.15 * near;
        col = mix(col, inner, cover(r - R_IN, aa));
    }

    // The ring itself: stone blocks lit violet on the inner lip and by the moon on the outer edge, runes pulsing in a
    // groove around it, a keystone on top and two feet holding it on the dais.
    {
        float ringD = max(r - R_OUT, R_IN - r);
        vec2 kq = q - vec2(0.0, R_OUT - 0.005);
        float key = max(abs(kq.x) - (0.030 + kq.y * 0.3), abs(kq.y + 0.015) - 0.045);
        float feet = min(sdBox(q - vec2(-0.25, -0.30), vec2(0.045, 0.07)), sdBox(q - vec2(0.25, -0.30), vec2(0.045, 0.07)));
        feet = max(feet, R_IN - r);
        float frame = min(min(ringD, key), feet);
        if (frame < aa) {
            float s = clamp((r - R_IN) / (R_OUT - R_IN), 0.0, 1.0);
            float seg = (a / (2.0 * PI) + 0.5) * 24.0;
            float jointPx = (0.5 - abs(fract(seg) - 0.5)) / max(fwidth(seg), 1e-5);
            float joint = (1.0 - smoothstep(0.5, 1.5, jointPx)) * step(ringD, 0.0);
            vec3 stone = vec3(0.10, 0.08, 0.14) * (0.8 + 0.35 * fbm3(q * 40.0)) * (0.85 + 0.3 * hash11(floor(seg)));
            float up = clamp(dot(q / max(r, 1e-4), normalize(vec2(0.6, 0.8))), 0.0, 1.0);
            stone += vec3(0.60, 0.32, 1.0) * exp(-s / 0.10) * (0.45 + 0.25 * near) * step(ringD, 0.0);
            stone += vec3(0.50, 0.45, 0.75) * exp(-(1.0 - s) / 0.10) * up * 0.25;
            stone *= 1.0 - joint * 0.55;
            float g = (s - 0.32) / 0.36;
            float runePulse = 0.25 + 0.75 * pow(0.5 + 0.5 * sin(a * 2.0 - t * 1.6), 8.0) + 0.15 * pulse;
            if (ringD < 0.0 && g > 0.0 && g < 1.0) {
                float gs = seg * 3.0;
                float glyph = rune(vec2(fract(gs), g), hash11(mod(floor(gs), 72.0) * 1.37 + 5.0));
                stone *= 0.72;
                stone = mix(stone, vec3(0.80, 0.60, 1.0) * (0.6 + 0.8 * runePulse), glyph * (0.35 + 0.65 * runePulse));
            }
            // The keystone's emblem: a glowing diamond.
            float gem = abs(kq.x) + abs(kq.y + 0.012) - 0.012;
            stone = mix(stone, vec3(0.85, 0.65, 1.0) * (0.8 + 0.4 * pulse), cover(gem, aa) * step(key, 0.0));
            // The feet: lit on the side facing the swirl, darker towards the ground.
            if (feet < 0.0 && ringD > 0.0) {
                stone = vec3(0.08, 0.06, 0.11) * (0.8 + 0.3 * fbm3(q * 30.0));
                stone += vec3(0.55, 0.30, 0.95) * smoothstep(0.05, 0.0, abs(q.x) - 0.205) * 0.30;
            }
            col = mix(col, stone, cover(frame, aa));
        }
        col += vec3(0.55, 0.30, 1.0) * exp(-abs(r - (R_IN + R_OUT) * 0.5) / 0.03) * 0.05 * (1.0 + pulse);
        col += vec3(0.70, 0.50, 1.0) * exp(-length(kq - vec2(0.0, -0.012)) / 0.025) * 0.25 * (0.6 + 0.4 * pulse);
    }

    // The dais: three steps, the top edges catching the ring's light, runes along the middle riser.
    for (int k = 0; k < 3; k++) {
        float fk = float(k);
        float y0 = 0.05 + fk * 0.035;
        float y1 = y0 + 0.035;
        float hw = 0.42 - fk * 0.06;
        float d = sdBox(pNear - vec2(cx, (y0 + y1) * 0.5), vec2(hw, 0.0175));
        if (d < aa) {
            vec2 bq = vec2((pNear.x - cx) / 0.07 + fk * 0.5, (pNear.y - y0) / 0.035);
            float blk = hash21(vec2(floor(bq.x), fk));
            vec3 sc = vec3(0.075, 0.06, 0.10) * (0.8 + 0.4 * blk) * (0.85 + 0.3 * fbm3(pNear * 60.0));
            sc *= 1.0 - smoothstep(0.46, 0.49, abs(fract(bq.x) - 0.5)) * 0.5;
            float glowK = exp(-abs(pNear.x - cx) / 0.35);
            sc += vec3(0.55, 0.30, 0.95) * exp(-(y1 - pNear.y) / 0.004) * glowK * 0.8;
            sc += vec3(0.35, 0.18, 0.60) * glowK * 0.22;
            sc *= 0.55 + 0.45 * glowK;
            if (k == 1) {
                float gx = (pNear.x - cx) / 0.026;
                vec2 gq = vec2(fract(gx), (pNear.y - y0 - 0.007) / 0.021);
                if (abs(pNear.x - cx) < hw - 0.04 && gq.y > 0.0 && gq.y < 1.0) {
                    float glyph = rune(gq, hash11(floor(gx) * 2.7 + 11.0));
                    float wave = 0.25 + 0.75 * pow(0.5 + 0.5 * sin(abs(pNear.x - cx) * 18.0 - t * 2.0), 6.0);
                    sc = mix(sc, vec3(0.75, 0.55, 1.0) * (0.5 + wave), glyph * (0.3 + 0.7 * wave));
                }
            }
            col = mix(col, sc, cover(d, aa));
        }
    }

    orbitRocks(col, pNear, pc, t, true, aa);

    // Two braziers on the floor either side of the dais: a pedestal, a wide bowl and a violet flame.
    for (int s = -1; s <= 1; s += 2) {
        float fs = float(s);
        vec2 bp = pNear - vec2(cx + fs * 0.47, 0.030);
        float ped = min(sdBox(bp - vec2(0.0, 0.010), vec2(0.030, 0.010)), sdBox(bp - vec2(0.0, 0.085), vec2(0.013, 0.065)));
        ped = min(ped, sdBox(bp - vec2(0.0, 0.152), vec2(0.022, 0.004)));
        float bowl = max(length((bp - vec2(0.0, 0.172)) * vec2(1.0, 1.6)) - 0.040, bp.y - 0.172);
        bowl = min(bowl, sdBox(bp - vec2(0.0, 0.172), vec2(0.042, 0.003)));
        float bd = min(ped, bowl);
        vec3 bc = vec3(0.05, 0.035, 0.07) * (0.85 + 0.3 * fbm3(bp * 80.0));
        bc += vec3(0.55, 0.28, 0.95) * smoothstep(0.0, 0.025, -fs * bp.x) * 0.30;
        bc += vec3(0.70, 0.45, 1.0) * exp(-(0.175 - bp.y) / 0.010) * step(bp.y, 0.176) * 0.30;
        col = mix(col, bc, cover(bd, aa));
        // The flame: a body that narrows as it rises, bent by the draught, broken into tongues at the top.
        vec2 fq = bp - vec2(0.0, 0.172);
        float fh = 0.13;
        float rise = clamp(fq.y / fh, 0.0, 1.0);
        float sway = (fbm3(vec2(fq.y * 22.0 - t * 3.2, fs * 4.0)) - 0.5) * 0.045 * rise;
        float fx = fq.x + sway;
        float width = 0.038 * (1.0 - rise * 0.85) * (0.75 + 0.5 * smoothstep(0.0, 0.2, rise));
        float body = 1.0 - abs(fx) / max(width, 1e-4);
        float turb = fbm3(vec2(fx * 45.0, fq.y * 16.0 - t * 5.5) + fs * 7.0);
        float flame = smoothstep(0.0, 0.25, body - (1.0 - turb) * rise * 1.1 + 0.2) * step(0.0, fq.y) * step(fq.y, fh);
        float heat = clamp(body * (1.0 - rise * 0.75) * 1.4, 0.0, 1.0);
        vec3 fire = mix(vec3(0.40, 0.10, 0.80), vec3(0.85, 0.40, 1.0), smoothstep(0.1, 0.6, heat));
        fire = mix(fire, vec3(1.0, 0.93, 1.0), smoothstep(0.6, 0.95, heat));
        col = mix(col, fire, flame);
        col += vec3(0.55, 0.25, 1.0) * exp(-length(fq - vec2(0.0, 0.03)) / 0.12) * 0.22 * (0.9 + 0.1 * sin(t * 13.0 + fs));
    }

    // Sparks rising from the braziers.
    for (int i = 0; i < 24; i++) {
        float fi = float(i);
        float fs = mod(fi, 2.0) * 2.0 - 1.0;
        vec2 origin = vec2(cx + fs * 0.47, 0.25);
        float life = fract(t * (0.25 + 0.2 * hash11(fi * 1.3)) + hash11(fi * 7.7));
        vec2 sp = origin + vec2(sin(t * (1.0 + hash11(fi)) + fi) * 0.02 * life + (hash11(fi * 2.9) - 0.5) * 0.04,
                life * (0.25 + 0.2 * hash11(fi * 4.4)));
        float d = length(pNear - sp);
        float fade = smoothstep(0.0, 0.1, life) * (1.0 - life);
        col += vec3(0.85, 0.55, 1.0) * (smoothstep(px * 2.0, 0.0, d) + exp(-d / (px * 5.0)) * 0.3) * fade;
    }

    // Fog along the ground, lit by the ring in the middle.
    float fogN = fbm(vec2(pNear.x * 2.2 - t * 0.04, p.y * 7.0 + t * 0.015));
    float fog = smoothstep(0.24, 0.0, p.y) * (0.30 + 0.70 * fogN);
    vec3 fogCol = mix(vec3(0.10, 0.05, 0.18), vec3(0.42, 0.20, 0.66), exp(-abs(pNear.x - cx) / 0.45) * 0.8);
    col = mix(col, fogCol, fog * 0.50);

    // The broken fluted column on the left, a drum fallen beside it.
    {
        float x0 = 0.17;
        float hw = 0.065;
        float topY = 0.80 + (pFront.x - x0) * 0.6 + (vnoise(vec2(pFront.x * 70.0, 2.0)) - 0.5) * 0.05;
        float shaft = max(abs(pFront.x - x0) - hw, pFront.y - topY);
        float plinth = sdBox(pFront - vec2(x0, 0.02), vec2(hw * 1.35, 0.045));
        float d = min(shaft, plinth);
        if (d < aa) {
            float nx = clamp((pFront.x - x0) / hw, -1.0, 1.0);
            float th = asin(nx);
            float flute = 0.72 + 0.28 * smoothstep(-0.2, 0.6, cos(th * 16.0));
            if (plinth < shaft) flute = 1.0;
            float facing = clamp(sin(th) * 0.8 + 0.3, 0.0, 1.0);
            vec3 cc = vec3(0.06, 0.045, 0.08) * flute;
            cc += vec3(0.42, 0.22, 0.75) * facing * facing * 0.30 * flute;
            cc += vec3(0.55, 0.30, 1.0) * smoothstep(0.75, 1.0, nx) * 0.35;
            cc *= 0.8 + 0.35 * fbm3(pFront * vec2(30.0, 12.0));
            float moss = smoothstep(0.55, 0.7, fbm3(pFront * 18.0 + 3.0)) * smoothstep(0.5, 0.1, pFront.y);
            cc = mix(cc, vec3(0.04, 0.065, 0.05), moss * 0.6);
            cc += vec3(0.50, 0.45, 0.75) * exp(-(topY - pFront.y) / 0.006) * 0.35 * step(shaft, 0.0);
            col = mix(col, cc, cover(d, aa));
        }
        vec2 dq = rot(pFront - vec2(0.37, 0.035), -0.08);
        float drum = sdBox(dq, vec2(0.055, 0.022)) - 0.012;
        vec3 dc = vec3(0.06, 0.045, 0.08) * (0.8 + 0.3 * fbm3(dq * 40.0));
        dc += vec3(0.55, 0.30, 1.0) * smoothstep(0.0, 0.03, dq.y) * 0.18;
        dc *= 0.8 + 0.2 * sin(dq.x * 120.0);
        col = mix(col, dc, cover(drum, aa));
    }

    // The right ruin: the end of a broken wall with an arched window, its blocks jointed and mossy, rubble at its foot.
    {
        float x0 = aspect - 0.30;
        float topY = 0.58 + (pFront.x - x0) * 0.75 + (vnoise(vec2(pFront.x * 55.0, 3.0)) - 0.5) * 0.05;
        float edge = x0 + (vnoise(vec2(pFront.y * 30.0, 6.0)) - 0.5) * 0.02;
        float wall = max(edge - pFront.x, pFront.y - topY);
        vec2 wq = pFront - vec2(aspect - 0.15, 0.30);
        float window = min(sdBox(wq - vec2(0.0, 0.12), vec2(0.045, 0.12)), length(wq - vec2(0.0, 0.24)) - 0.045);
        wall = max(wall, -window);
        float rubble = 1e5;
        for (int k = 0; k < 3; k++) {
            float fk = float(k);
            vec2 rc = vec2(x0 - 0.03 - fk * 0.045, 0.012 + 0.008 * hash11(fk));
            rubble = min(rubble, sdBox(rot(pFront - rc, hash11(fk * 3.1) - 0.5), vec2(0.016 + 0.008 * hash11(fk * 5.0), 0.012)) - 0.004);
        }
        float d = min(wall, rubble);
        if (d < aa) {
            vec2 bq = vec2(pFront.x / 0.075 + 0.5 * mod(floor(pFront.y / 0.04), 2.0), pFront.y / 0.04);
            float blk = hash21(floor(bq));
            vec3 cc = vec3(0.06, 0.045, 0.08) * (0.75 + 0.4 * blk) * (0.8 + 0.3 * fbm3(pFront * 30.0));
            vec2 jd = abs(fract(bq) - 0.5);
            cc *= 1.0 - smoothstep(0.42, 0.48, max(jd.x * 0.9, jd.y)) * 0.55 * step(wall, 0.0);
            cc += vec3(0.55, 0.30, 1.0) * exp(-(pFront.x - edge) / 0.012) * 0.30 * step(wall, 0.0);
            cc += vec3(0.55, 0.30, 1.0) * exp(-max(window, 0.0) / 0.010) * 0.16 * step(wall, 0.0);
            cc += vec3(0.50, 0.45, 0.75) * exp(-(topY - pFront.y) / 0.006) * 0.30 * step(wall, 0.0);
            float moss = smoothstep(0.58, 0.72, fbm3(pFront * 16.0 + 9.0)) * smoothstep(0.7, 0.2, pFront.y);
            cc = mix(cc, vec3(0.04, 0.065, 0.05), moss * 0.55);
            col = mix(col, cc, cover(d, aa));
        }
    }

    // Crystal clusters at the ruins' feet, glowing and pulsing.
    for (int c = 0; c < 2; c++) {
        float fc = float(c);
        vec2 cb = c == 0 ? vec2(0.31, 0.010) : vec2(aspect - 0.32, 0.010);
        float best = 1e5;
        vec3 shardCol = vec3(0.0);
        for (int k = 0; k < 5; k++) {
            float fk = float(k);
            float ang = (fk - 2.0) * 0.30 + (hash11(fk + fc * 9.0) - 0.5) * 0.2;
            float len = (0.045 + 0.045 * hash11(fk * 3.1 + fc)) * (k == 2 ? 1.5 : 1.0);
            float wd = len * 0.17;
            vec2 sq = rot(pFront - cb - vec2((fk - 2.0) * 0.012, 0.0), ang);
            float shard = max(max(abs(sq.x) - wd, (sq.y - len) + abs(sq.x) * 2.5), -sq.y);
            if (shard < best) {
                best = shard;
                float facet = sq.x > 0.0 ? 1.0 : 0.65;
                shardCol = mix(vec3(0.30, 0.10, 0.60), vec3(0.55, 0.85, 1.0), clamp(sq.y / len, 0.0, 1.0)) * facet;
            }
        }
        float glow = 0.75 + 0.25 * sin(t * 1.3 + fc * 2.0);
        col += vec3(0.45, 0.55, 1.0) * exp(-max(best, 0.0) / 0.03) * 0.18 * glow;
        col = mix(col, shardCol * (0.8 + 0.4 * glow), cover(best, aa));
    }

    // Grass along the bottom edge, thickest towards the sides.
    {
        float tuft = pow(vnoise(vec2(pFront.x * 38.0, 1.0)), 2.0) * 0.055 * (smoothstep(0.45, 0.05, u) + smoothstep(0.55, 0.95, u));
        float blades = pow(vnoise(vec2(pFront.x * 420.0 + sin(t * 1.3 + pFront.x * 9.0) * 0.3, 4.0)), 2.5);
        float gh = tuft * (0.4 + 0.9 * blades) + 0.005;
        col = mix(col, vec3(0.022, 0.018, 0.038), cover(pFront.y - gh, aa));
    }

    // Leaves across the top-left corner and vines hanging from them, swaying.
    {
        float edge = 0.90 + 0.12 * smoothstep(0.0, 0.32, u) - fbm3(vec2(pFront.x * 14.0, pFront.y * 14.0 + t * 0.05)) * 0.09 * (1.0 - smoothstep(0.0, 0.34, u));
        float leaves = cover(edge - pFront.y, aa * 2.0);
        float vines = 0.0;
        for (int i = 0; i < 6; i++) {
            float fi = float(i);
            float vx = 0.03 + fi * 0.072 + hash11(fi * 3.3) * 0.02;
            float len = 0.10 + 0.16 * hash11(fi * 7.1);
            float vtop = 0.97;
            float along = clamp((vtop - pFront.y) / len, 0.0, 1.0);
            float x = vx + sin(t * 0.7 + fi) * 0.008 * along * along + sin(pFront.y * 25.0 + fi) * 0.003;
            float w = (0.0022 + 0.0045 * pow(abs(sin((vtop - pFront.y) * 140.0 + fi * 3.0)), 4.0)) * (1.0 - along * 0.5);
            float vd = max(abs(pFront.x - x) - w, max(pFront.y - vtop, vtop - len - pFront.y));
            vines = max(vines, cover(vd, aa));
        }
        col = mix(col, vec3(0.020, 0.016, 0.034), max(leaves, vines));
    }

    // Motes drifting up around the ring, drawn towards the cursor.
    for (int i = 0; i < 26; i++) {
        float fi = float(i);
        float life = fract(t * (0.05 + 0.04 * hash11(fi * 3.3)) + hash11(fi * 5.5));
        vec2 sp = pc + vec2((hash11(fi * 8.1) - 0.5) * 0.95 + sin(t * 0.5 + fi) * 0.02, -0.38 + life * 0.80);
        sp += lean * vec2(0.035, 0.010);
        sp = mix(sp, mouseP, 0.3 * exp(-length(mouseP - sp) / 0.12));
        float d = length(p - sp);
        vec3 mcol = mix(vec3(0.60, 0.40, 1.0), vec3(0.50, 0.85, 1.0), hash11(fi * 2.2));
        col += mcol * (smoothstep(px * 1.8, 0.0, d) * 0.8 + exp(-d / (px * 6.0)) * 0.25) * sin(life * PI);
    }

    // Fireflies close to the camera, out of focus.
    for (int i = 0; i < 8; i++) {
        float fi = float(i);
        vec2 sp = vec2((0.05 + 0.9 * hash11(fi * 4.1)) * aspect + sin(t * 0.13 + fi * 2.0) * 0.08,
                0.08 + 0.35 * hash11(fi * 6.7) + sin(t * 0.21 + fi) * 0.05);
        float rad = 0.006 + 0.009 * hash11(fi * 9.9);
        float blink = 0.5 + 0.5 * sin(t * (0.7 + hash11(fi)) + fi * 3.0);
        float d = length(pFront - sp);
        col += vec3(0.60, 0.70, 1.0) * (smoothstep(rad, rad * 0.3, d) * 0.22 + exp(-d / (rad * 2.0)) * 0.10) * blink;
    }

    vec2 v = (uv - 0.5) * vec2(1.0, 1.2);
    col *= 1.0 - dot(v, v) * 0.75;
    col = 1.0 - exp(-col * 1.1);
    col += (hash21(gl_FragCoord.xy + fract(t) * 61.0) - 0.5) / 255.0;
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
