#version 330

// EdMoonlight DreamMist: raymarched volumetric fog (half resolution, after the level, before the hand).
// The fog fills the air all around: above, below and between things, so distant terrain melts into a misty
// haze. Large 3D noise splits it into thick drifts and thin veils (never fully clear) that swirl with the wind;
// Ground Bias pulls more of it down onto the ground (heightmap). Each ray is marched out to the range with
// samples packed towards the camera; past that an analytic fog of the same average density carries it on.
// Sunlight is shadowed by the fog itself and by blocks, torches light it up, players stir it as they walk.
// Output: premultiplied in-scattered light (rgb) + transmittance (a), accumulated over frames by mist_temporal.
// Noise is periodic over 4096 blocks so the wrapped camera origin never makes the pattern jump.
uniform sampler2D DepthSampler;
uniform sampler2D HeightSampler;
uniform sampler2D LightSampler;
layout(std140) uniform EdParams {
    vec4 P[160];
};
// P[0..3] = inverse(projection * viewRotation): NDC -> camera-relative world direction
#define Origin P[4].xyz      // wrapped noise-space position of the camera
#define Time P[4].w
#define SunDir P[5].xyz
#define Density P[5].w
#define Ambient P[6].rgb
#define BaseY P[6].w         // typical ground level around the player, relative to the camera
#define LitColor P[7].rgb
#define Height P[7].w
#define Ambient2 P[8].rgb
#define MaxDist P[8].w
#define SunColor P[9].rgb
#define Coverage P[9].w      // share of the land under a thick bank
#define Steps P[10].x
#define Glow P[10].y
#define ZeroToOne P[10].z
#define Daylight P[10].w
#define MapOrigin P[11].xy   // world xz of heightmap texel 0 minus the camera xz
#define MapRefY P[11].z      // heightmap values are relative to this (relative to the camera)
#define MapSize P[11].w
#define PatchCell P[12].x    // lattice of the thick / thin patches in blocks (power of two, divides 4096)
#define FarFog P[12].y       // density of the analytic fog past the march range
#define Frame P[12].z
#define Detail P[12].w
#define SkyColor P[13].rgb
#define PlayerCount int(P[13].w)
#define LightOrigin P[30].xyz  // block-light volume corner relative to the camera
#define LampGlow P[30].w
#define GroundLo P[31].z     // lowest / highest ground near the player, relative to the camera
#define GroundHi P[31].w
#define GroundBias P[32].x   // 0 = fills the air evenly, 1 = settles on the ground as a layer
// P[14..21]: players xyz (camera relative feet), w radius; P[22..29]: velocity xyz (blocks / s)

in vec2 texCoord;
out vec4 fragColor;

const float PERIOD = 4096.0;
// thin parts of the layer keep this share of the thick density: a veil, never clear air
const float THIN = 0.3;
// extinction per block at the ground in a thick bank, per unit of Density
const float SIGMA = 0.45;

float hash(vec3 p) {
    p = mod(p, PERIOD);
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

// value noise on a lattice of `cell` blocks (PERIOD / cell must be an integer)
float vnoise(vec3 x, float cell) {
    vec3 q = x / cell;
    vec3 i = floor(q);
    vec3 f = fract(q);
    f = f * f * (3.0 - 2.0 * f);
    float per = PERIOD / cell;
    vec3 i0 = mod(i, per), i1 = mod(i + 1.0, per);
    float a = mix(hash(vec3(i0.x, i0.y, i0.z)), hash(vec3(i1.x, i0.y, i0.z)), f.x);
    float b = mix(hash(vec3(i0.x, i1.y, i0.z)), hash(vec3(i1.x, i1.y, i0.z)), f.x);
    float c = mix(hash(vec3(i0.x, i0.y, i1.z)), hash(vec3(i1.x, i0.y, i1.z)), f.x);
    float d = mix(hash(vec3(i0.x, i1.y, i1.z)), hash(vec3(i1.x, i1.y, i1.z)), f.x);
    return mix(mix(a, b, f.y), mix(c, d, f.y), f.z);
}

// ---- terrain (heightmap texels are whole blocks) ----
vec2 mapAt(ivec2 c) {
    int s = int(MapSize);
    c = clamp(c, ivec2(0), ivec2(s - 1));
    // RGBA8: rg = roof, ba = ground, each 16-bit fixed point (+128 blocks, 1/256 block steps)
    vec4 t = floor(texelFetch(HeightSampler, c, 0) * 255.0 + 0.5);
    return vec2(t.r * 256.0 + t.g, t.b * 256.0 + t.a) / 256.0 - 128.0 + MapRefY;
}

/** Top of the sun-blocking column (leaves, roofs) at a camera-relative xz. */
float roofAt(vec2 rel) {
    return mapAt(ivec2(floor(rel - MapOrigin))).x;
}

/** Ground (no leaves), bilinear so the mist surface follows slopes smoothly. */
float groundAt(vec2 rel) {
    vec2 q = rel - MapOrigin - 0.5;
    ivec2 i = ivec2(floor(q));
    vec2 f = q - vec2(i);
    float a = mapAt(i).y, b = mapAt(i + ivec2(1, 0)).y, c = mapAt(i + ivec2(0, 1)).y, d = mapAt(i + ivec2(1, 1)).y;
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

/** 1 = sunlit, 0 = a block column stands between this point and the sun. */
float terrainVis(vec3 rel) {
    float v = 1.0;
    float s = 0.8;
    for (int k = 0; k < 6; k++) {
        vec3 q = rel + SunDir * s;
        v *= smoothstep(-0.35, 0.25, q.y - roofAt(q.xz));
        s *= 1.85;
    }
    return v;
}

// ---- block light (torches, lanterns, glowstone ...): 64 x 32 x 64 volume, y slices tiled 8 x 4 ----
float lightTexel(ivec3 c) {
    if (c.x < 0 || c.z < 0 || c.y < 0 || c.x >= 64 || c.z >= 64 || c.y >= 32) return 0.0;
    ivec2 t = ivec2((c.y % 8) * 64 + c.x, (c.y / 8) * 64 + c.z);
    return texelFetch(LightSampler, t, 0).r;
}

float blockLight(vec3 rel) {
    vec3 q = rel - LightOrigin - 0.5;
    ivec3 i = ivec3(floor(q));
    vec3 f = q - vec3(i);
    float a = mix(mix(lightTexel(i), lightTexel(i + ivec3(1, 0, 0)), f.x), mix(lightTexel(i + ivec3(0, 0, 1)), lightTexel(i + ivec3(1, 0, 1)), f.x), f.z);
    float b = mix(mix(lightTexel(i + ivec3(0, 1, 0)), lightTexel(i + ivec3(1, 1, 0)), f.x), mix(lightTexel(i + ivec3(0, 1, 1)), lightTexel(i + ivec3(1, 1, 1)), f.x), f.z);
    return mix(a, b, f.y);
}

// ---- fog ----
vec3 stir(vec3 rel) {
    // moving players drag the medium along behind them
    vec3 off = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        if (i >= PlayerCount) break;
        vec3 q = rel - P[14 + i].xyz - vec3(0.0, 0.9, 0.0);
        float w = exp(-dot(q, q) * 0.25);
        off += P[22 + i].xyz * w * 0.35;
    }
    return off;
}

/** 1 where the fog is a thick drift, 0 where it thins to a veil. Big 3D patches, wider than tall, that churn. */
float patchiness(vec3 p) {
    vec3 f = p * vec3(1.0, 1.7, 1.0);
    float warp = vnoise(f + vec3(Time * 0.15, -Time * 0.1, 0.0) + 91.0, PatchCell);
    f.xz += (warp - 0.5) * PatchCell * 0.6;
    float n = vnoise(f, PatchCell) * 0.65 + vnoise(f + 57.0, PatchCell * 0.5) * 0.35;
    // value noise bunches around 0.5: stretch it so both banks and thin stretches show up
    n = clamp((n - 0.5) * 2.8 + 0.5, 0.0, 1.0);
    float c = 1.0 - Coverage;
    return smoothstep(c - 0.25, c + 0.25, n);
}

/** Fog extinction per block at a camera-relative point; above = height over the ground there. */
float fogDensity(vec3 rel, bool detail, out float above) {
    above = rel.y - groundAt(rel.xz);
    if (above < -0.6) return 0.0;
    vec3 p = Origin + rel - (detail ? stir(rel) : vec3(0.0));
    float th = patchiness(p);
    // the air is full of it; Ground Bias adds a layer settling on the ground (thick drifts stand taller)
    float top = Height * (0.8 + 0.6 * th);
    float layer = exp(-max(above, 0.0) / max(0.6, top * 0.6)) * (1.0 - smoothstep(top, top * 1.7 + 0.8, above));
    float h = smoothstep(-0.6, 0.4, above) * mix(1.0, layer * 1.6, GroundBias);
    if (h < 0.002) return 0.0;
    float d = mix(THIN, 1.0, th);
    if (detail) {
        // rolling billows and boiling wisps inside the layer (they modulate it, they never cut holes to clear air)
        float warp = vnoise(p + vec3(0.0, Time * 0.3, 0.0), 8.0);
        vec3 q = p;
        q.xz += (warp - 0.5) * 4.0;
        q.y += (warp - 0.5) * 2.0;
        float n = vnoise(q * vec3(1.0, 1.8, 1.0), 4.0) * 0.6
                + vnoise(q + vec3(Time * 0.6, Time * 0.2, -Time * 0.4) + 41.0, 2.0) * 0.4;
        d *= mix(1.0, 0.2 + 1.6 * n, 0.85 * Detail);
    }
    return Density * SIGMA * h * d;
}

void main() {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    float d = texture(DepthSampler, texCoord).r;
    vec2 ndc = texCoord * 2.0 - 1.0;
    if (P[31].y > 0.5) ndc.y = -ndc.y;
    vec4 far = inv * vec4(ndc, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
    vec3 dir = normalize(far.xyz / far.w);
    // sky: the fog runs out to a few times the range
    float sceneFull = MaxDist * 4.0;
    if (d > 0.0) {
        float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
        vec4 v = inv * vec4(ndc, z, 1.0);
        sceneFull = length(v.xyz / v.w);
    }
    float marchEnd = min(MaxDist, sceneFull);

    // a pure ground layer only occupies a slab (lowest ground .. highest ground + tallest bank)
    float ylo = GroundLo - 1.0, yhi = GroundHi + Height * 2.4 + 1.0;
    float t0 = 0.0, t1 = marchEnd;
    if (GroundBias < 0.98) {
        // fills the air: march the whole range
    } else if (abs(dir.y) > 1e-4) {
        float ta = ylo / dir.y, tb = yhi / dir.y;
        t0 = max(t0, min(ta, tb));
        t1 = min(t1, max(ta, tb));
    } else if (ylo > 0.0 || yhi < 0.0) {
        t1 = -1.0;
    }

    if (P[31].x > 0.5) {
        // debug views (-Dedmoonlight.mistDebug=N)
        int mode = int(P[31].x + 0.5);
        if (mode == 1) {
            float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
            vec4 v = inv * vec4(ndc, z, 1.0);
            fragColor = vec4(d, fract(d * 64.0), length(v.xyz / v.w) / 32.0, 0.0);
            return;
        }
        if (mode == 2) { float ab; vec3 r = dir * 3.0; fragColor = vec4(fogDensity(r, true, ab) * 4.0, ab * 0.2, patchiness(Origin + r), 0.0); return; }
        if (mode == 3) { vec3 r = dir * 6.0; fragColor = vec4(fract(groundAt(r.xz)), fract(roofAt(r.xz) * 0.25), marchEnd / MaxDist, 0.0); return; }
        if (mode == 4) { fragColor = vec4(max(t0, 0.0) / MaxDist, max(t1, 0.0) / MaxDist, patchiness(Origin + dir * max(t0, 0.0)), 0.0); return; }
        if (mode == 8) { fragColor = vec4(max(dir.y, 0.0) * 3.0, max(-dir.y, 0.0) * 3.0, d > 0.0 ? 0.0 : 1.0, 0.0); return; }
        if (mode == 7) {
            float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
            vec4 v = inv * vec4(ndc, z, 1.0);
            vec3 w = v.xyz / v.w + vec3(0.5, 0.0, 0.5);
            vec3 g = smoothstep(0.44, 0.49, abs(fract(w) - 0.5));
            fragColor = vec4(g.x, g.z, d > 0.0 ? 0.0 : 1.0, 0.0);
            return;
        }
    }

    // interleaved gradient noise, shifted every frame: the temporal pass averages the slices away
    vec2 fc = gl_FragCoord.xy + Frame * vec2(5.588238, 3.17);
    float jit = fract(52.9829189 * fract(dot(fc, vec2(0.06711056, 0.00583715))));
    float mu = dot(dir, SunDir);
    // two-lobe Henyey-Greenstein: bright forward glow around the sun + a soft back lobe
    float g1 = 0.6, g2 = -0.25;
    float hg1 = (1.0 - g1 * g1) / pow(1.0 + g1 * g1 - 2.0 * g1 * mu, 1.5);
    float hg2 = (1.0 - g2 * g2) / pow(1.0 + g2 * g2 - 2.0 * g2 * mu, 1.5);
    float phase = mix(hg2, hg1, 0.7) * 0.0796 * (0.6 + Glow * 0.8);

    float trans = 1.0;
    vec3 scat = vec3(0.0);
    if (t1 > t0) {
        float len = t1 - t0;
        for (int i = 0; i < 40; i++) {
            if (float(i) >= Steps || trans < 0.01) break;
            // samples packed towards the camera (t ~ s^1.7): near fog needs detail, far fog is mostly depth
            float s = (float(i) + jit) / Steps;
            float t = t0 + len * pow(s, 1.7);
            float dt = len * 1.7 * pow(max(s, 0.03), 0.7) / Steps;
            vec3 rel = dir * t;
            float above;
            float sd = fogDensity(rel, true, above);
            if (sd < 0.0005) continue;
            // light reaching this point: fog between it and the sun (one cheap sample) x blocks in the way
            float ab2;
            float od = (fogDensity(rel + SunDir * 2.5, false, ab2) * 3.0 + fogDensity(rel + SunDir * 7.0, false, ab2) * 6.0);
            float sun = terrainVis(rel) * exp(-od);
            float powder = 1.0 - exp(-sd * 4.0);
            float skyLit = 0.6 + 0.4 * smoothstep(0.0, 3.0, above);
            // inside a thick drift less sky light gets in: darker cores, lighter veils
            skyLit *= mix(1.0, exp(-od * 0.35), 0.6);
            vec3 amb = mix(Ambient, Ambient2, vnoise(vec3((Origin + rel).x, 0.0, (Origin + rel).z) + 13.0, 32.0));
            vec3 col = amb * skyLit * (0.45 + 0.55 * Daylight)
                     + SkyColor * 0.15 * skyLit
                     + (LitColor * 0.3 + SunColor * phase * 2.2 * (0.35 + 0.65 * powder)) * sun * Daylight;
            if (LampGlow > 0.0) {
                float bl = blockLight(rel);
                col += vec3(1.0, 0.68, 0.36) * pow(bl, 3.0) * LampGlow * 2.2 * (1.0 - 0.75 * Daylight);
            }
            float a = 1.0 - exp(-sd * dt);
            scat += trans * a * col;
            trans *= 1.0 - a;
        }
    }
    // ---- past the march range: the same fog at its average density, integrated analytically: an even part
    // plus the ground layer (density c * exp(-height over the typical ground / H)), so it goes on to the scene
    if (FarFog > 0.0 && trans > 0.01 && sceneFull > marchEnd) {
        float H = max(0.6, Height * (0.8 + 0.6 * Coverage) * 0.6);
        float c = FarFog * SIGMA * mix(THIN, 1.0, Coverage);
        float y0 = -BaseY;   // camera height above the typical ground
        float ts = marchEnd, te = sceneFull;
        float k = dir.y / H;
        float e0 = exp(-max(y0 + dir.y * ts, -1.0) / H);
        float odLayer = abs(k) < 1e-4 ? e0 * (te - ts) : e0 * (1.0 - exp(-k * (te - ts))) / k;
        float od = c * mix(te - ts, odLayer * 1.6, GroundBias);
        // soft cap: dense far away, but never a flat opaque sheet
        od = 5.0 * (1.0 - exp(-max(od, 0.0) / 5.0));
        vec3 amb = mix(Ambient, Ambient2, 0.5);
        vec3 col = amb * (0.45 + 0.55 * Daylight) * 0.9 + SkyColor * 0.15 + LitColor * 0.3 * Daylight
                 + SunColor * phase * 1.2 * Daylight;
        float a = 1.0 - exp(-od);
        scat += trans * a * col;
        trans *= 1.0 - a;
    }
    fragColor = vec4(scat, trans);
}
