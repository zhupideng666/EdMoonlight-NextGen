#version 330

// EdMoonlight Moonlight: one full-screen pass over the finished level (before puddles / mist / the hand).
// Sky pixels (depth = 0) are repainted: night gradient, three layers of stars that turn around a tilted pole
// (they depend only on the view direction, so walking never moves them), the Milky Way, thin drifting clouds with
// silver linings, meteors, a large full moon with corona and a 22 degree halo.
// Terrain pixels get cold moonlight: N.L from a depth-reconstructed normal, a screen-space ray-marched shadow towards
// the moon (entities and blocks on screen cast it, it moves as the moon drifts), a faint starlight fill from above,
// mist at the edge of the render distance that blends into the new sky. Moon beams (moonlight_shafts.fsh) go on top.
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ShaftSampler;
uniform sampler2D AuroraSampler;
uniform sampler2D VoxelSampler;
uniform sampler2D FlagSampler;
uniform sampler2D HeightSampler;
layout(std140) uniform EdParams {
    vec4 P[318];
};
// P[0..3] inverse(projection * viewRotation), P[4..7] projection * viewRotation
#define Time P[8].x
#define ZeroToOne P[8].y
#define Moonlight P[8].z
#define ShadowStr P[8].w
#define MoonDir P[9].xyz
#define Radius P[9].w
#define MoonCol P[10].rgb
#define StarDensity P[10].w
#define StarBright P[11].w
#define PixelAngle P[12].w
#define RenderDist P[14].z
#define Mist P[14].w
#define FogColor P[15].rgb
#define Clouds P[15].w
#define ShaftsOn P[16].z
#define ShaftStr P[16].w
#define MilkyWay P[25].x
#define Halo P[25].y
#define Grade P[25].z
#define Starlight P[25].w
#define CamXZ P[26].xy
#define Rain P[26].w
#define BrightCount P[26].z      // bright stars in P[28 ..]
#define CamY P[68].x
#define FogDensity P[68].y
#define SeaLevel P[68].z
#define Lonely P[68].w
// world shadows (MoonShadows): integer window data relative to the camera block
#define CamMod ivec3(P[72].xyz + 0.5)        // camera block & 127
#define MinYRel P[72].w                      // world bottom - camera block y
#define CamFrac P[73].xyz                    // camera position - camera block
#define EntityCount int(P[73].w + 0.5)    // entities with body-part shadows at P[77 ..]
#define WinMin ivec3(floor(P[74].xyz + 0.5)) // voxel window minimum - camera block
#define VoxelSteps int(P[74].w + 0.5)
#define HCamMod ivec2(P[75].xy + 0.5)        // camera block xz & 511
#define HWinMin ivec2(floor(P[75].zw + 0.5)) // height window minimum xz - camera block
#define FarSteps int(P[76].x + 0.5)
#define ShadowRange P[76].y
#define TopRel P[76].z                       // world top - camera block y
#define MaxTopRel P[76].w                    // highest heightmap top in the window - camera block y
#define LightDir P[69].xyz       // moonlight direction on the ground (moon azimuth, >= 25 degrees up)
#define AuroraAmb P[27].rgb      // mean curtain colour x visibility (0 without Aurora)
#define AuroraOn P[27].w

in vec2 texCoord;
out vec4 fragColor;

// ---------------------------------------------------------------- noise
float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

vec3 hash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

float vnoise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * (3.0 - 2.0 * f);
    float a = hash13(i), b = hash13(i + vec3(1, 0, 0)), c = hash13(i + vec3(0, 1, 0)), d = hash13(i + vec3(1, 1, 0));
    float e = hash13(i + vec3(0, 0, 1)), g = hash13(i + vec3(1, 0, 1)), h = hash13(i + vec3(0, 1, 1)), k = hash13(i + vec3(1, 1, 1));
    return mix(mix(mix(a, b, u.x), mix(c, d, u.x), u.y), mix(mix(e, g, u.x), mix(h, k, u.x), u.y), u.z);
}

float fbm3(vec3 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        s += a * vnoise3(p);
        p = p * 2.03 + vec3(1.7, 9.2, 4.1);
        a *= 0.5;
    }
    return s;
}

// ---------------------------------------------------------------- geometry
vec3 viewPos(vec2 uv, float d) {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
    vec4 v = inv * vec4(uv * 2.0 - 1.0, z, 1.0);
    return v.xyz / v.w;
}

vec3 viewDir(vec2 uv) {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    vec4 far = inv * vec4(uv * 2.0 - 1.0, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
    return normalize(far.xyz / far.w);
}

float ign(vec2 fc) {
    return fract(52.9829189 * fract(dot(fc, vec2(0.06711056, 0.00583715))));
}

// ---------------------------------------------------------------- sky
/** Night gradient with the moon's scattered light; also the colour the far terrain mist fades into. */
vec3 skyBase(vec3 dir) {
    vec3 zen = vec3(0.006, 0.010, 0.030);
    vec3 hor = mix(vec3(0.035, 0.050, 0.095), FogColor, 0.35) + AuroraAmb * 0.02;
    float h = dir.y;
    vec3 sky = mix(hor, zen, smoothstep(-0.05, 0.6, h));
    // below the horizon (looking into the void) the sky deepens back into space instead of a dark floor
    sky = mix(sky, zen * 0.9, smoothstep(0.0, -0.6, h));
    float a = max(acos(clamp(dot(dir, MoonDir), -1.0, 1.0)) - Radius, 0.0);
    sky += MoonCol * (0.07 * exp(-a / 0.2) + 0.03 * exp(-a / 0.9)) * (1.0 - Rain * 0.5);
    // rain: flat, grey overcast
    sky = mix(sky, vec3(0.03, 0.035, 0.045), Rain * 0.7);
    return sky;
}

/** Spectral tint: mostly white, some blue-white, some yellow / orange, a few red giants. Bright ones a bit more saturated. */
vec3 starTint(float r, float mag) {
    vec3 c;
    if (r < 0.10) c = vec3(0.62, 0.74, 1.0);
    else if (r < 0.45) c = vec3(0.84, 0.90, 1.0);
    else if (r < 0.75) c = vec3(1.0, 0.98, 0.92);
    else if (r < 0.92) c = vec3(1.0, 0.82, 0.58);
    else c = vec3(1.0, 0.58, 0.42);
    return mix(vec3(dot(c, vec3(0.333))), c, 0.6 + 0.6 * mag);
}

/**
 * Bright stars, drawn in screen pixels like a photograph of the night sky: a tight core, a wide soft halo (Moffat
 * profile of atmospheric seeing), thin diffraction spikes on the brightest ones with a little colour dispersion along
 * them, and scintillation: close to the horizon the turbulent air makes them flicker and flash colours.
 */
vec3 brightStars(vec3 dir) {
    int n = int(BrightCount);
    if (n <= 0) return vec3(0.0);
    mat4 vp = mat4(P[4], P[5], P[6], P[7]);
    vec2 res = vec2(textureSize(DepthSampler, 0));
    vec2 frag = texCoord * res;
    float scale = res.y / 1080.0;
    // spikes at a fixed slight tilt, like the spider vanes of a telescope
    const float ca = 0.94, sa = 0.34;
    vec3 acc = vec3(0.0);
    for (int i = 0; i < 40; i++) {
        if (i >= n) break;
        vec4 st = P[28 + i];
        if (dot(st.xyz, dir) < 0.985) continue;
        vec4 c = vp * vec4(st.xyz * 100.0, 1.0);
        if (c.w <= 0.0) continue;
        vec2 o = frag - (c.xy / c.w * 0.5 + 0.5) * res;
        float r = length(o) / scale;
        if (r > 90.0) continue;
        float cls = floor(st.w);
        float mag = fract(st.w);
        float h = float(i) * 7.31;
        vec3 tint = starTint(cls < 0.5 ? 0.05 : cls < 1.5 ? 0.3 : cls < 2.5 ? 0.6 : cls < 3.5 ? 0.85 : 0.96, mag);
        // scintillation: strong near the horizon, slight overhead
        float low = 1.0 - smoothstep(0.0, 0.5, abs(st.y));
        float sc = mix(0.06, 0.35, low);
        float f1 = sin(Time * 9.0 + h) * sin(Time * 3.7 + h * 1.9);
        float flick = 1.0 + sc * f1;
        vec3 flash = vec3(0.5) + 0.5 * cos(vec3(0.0, 2.1, 4.2) + Time * 6.0 + h);
        tint = mix(tint, tint * (0.6 + 0.8 * flash), low * 0.6);
        // core, plus a faint first diffraction ring on the brightest
        float cw = 0.8 + 1.4 * mag;
        float core = exp(-(r * r) / (cw * cw));
        float ring = exp(-pow((r - cw * 3.2) / 0.8, 2.0)) * 0.05 * mag * mag;
        // seeing halo (Moffat, beta 1.6) -- wide, soft, never a hard edge
        float hw = 2.0 + 5.0 * mag;
        float halo = pow(1.0 + (r / hw) * (r / hw), -1.6) * (0.10 + 0.35 * mag);
        // diffraction spikes, only for the brightest, length grows with brightness
        float spike = 0.0;
        vec3 spikeCol = tint;
        if (mag > 0.45) {
            vec2 q = vec2(ca * o.x - sa * o.y, sa * o.x + ca * o.y) / scale;
            float len = min(12.0 + 240.0 * (mag - 0.45) * (mag - 0.45), 80.0);
            float w = 0.45 + 0.3 * mag;
            float sx = abs(q.x), sy = abs(q.y);
            float s1 = exp(-(sy * sy) / (w * w)) * pow(max(1.0 - sx / len, 0.0), 2.5);
            float s2 = exp(-(sx * sx) / (w * w)) * pow(max(1.0 - sy / len, 0.0), 2.5);
            spike = (s1 + s2) * smoothstep(0.45, 0.9, mag) * 0.9;
            // dispersion: spikes run bluish at the root and warm at the tips
            float t = clamp(max(sx, sy) / len, 0.0, 1.0);
            spikeCol = tint * mix(vec3(0.85, 0.95, 1.15), vec3(1.15, 0.92, 0.75), t);
        }
        float bright = 0.6 + 2.6 * mag;
        acc += (tint * (core * bright + ring + halo) + spikeCol * spike) * flick;
    }
    return acc;
}

/** Large-scale density: rich regions, sparse ones and almost empty voids, fixed per cell so stars never pop. */
float starRegion(vec3 d, float seed) {
    float n = vnoise3(d * 2.6 + seed) * 0.65 + vnoise3(d * 6.0 + seed * 1.7) * 0.35;
    return 0.12 + 1.9 * smoothstep(0.32, 0.78, n);
}

/**
 * One star layer: each cell of a 3D grid around the view direction may hold one star.
 * Only the 2x2x2 cells around the sample are visited, so a star must fade to zero within 0.6 cell of its centre,
 * otherwise the cell borders cut it into squares. The window below does that; layers with bigger glows use bigger cells.
 */
vec3 starLayer(vec3 d, float scale, float prob, float size, float glow, float seed) {
    vec3 p = d * scale;
    vec3 base = floor(p - 0.5);
    vec3 acc = vec3(0.0);
    // at least ~0.7 px wide, so a star never falls between pixels and flickers
    float px = PixelAngle;
    for (int z = 0; z < 2; z++) {
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 2; x++) {
                vec3 cell = base + vec3(x, y, z);
                vec3 c = cell + seed;
                vec3 h = hash33(c);
                vec3 sp = normalize(cell + 0.15 + 0.7 * h);
                if (hash13(c + 17.31) > prob * starRegion(sp, seed)) continue;
                if (dot(d, sp) < 0.0) continue;
                float ang = length(d - sp);
                float window = 1.0 - smoothstep(0.3, 0.6, ang * scale);
                if (window <= 0.0) continue;
                float mag = pow(hash13(c + 5.37), 4.0);
                float core = px * max(0.7, (0.6 + 0.8 * mag) * size);
                // each star its own twinkle: some steady, some restless
                float amp = 0.05 + 0.35 * hash13(c + 91.7);
                float tw = 1.0 - amp + amp * sin(Time * (0.8 + 4.5 * h.x) + h.y * 40.0) * sin(Time * (0.31 + 1.7 * h.z) + h.x * 13.0);
                float r = ang / core;
                // round point plus a soft round glow (no spikes)
                float intensity = exp(-r * r) + glow * mag * exp(-r * 0.45);
                acc += starTint(h.z, mag) * intensity * window * (0.15 + 1.6 * mag) * tw;
            }
        }
    }
    return acc;
}

vec3 starfield(vec3 dir, out float bandOut) {
    mat3 rot = mat3(P[11].xyz, P[12].xyz, P[13].xyz);
    vec3 d = rot * dir;
    // bright stars one by one, then ordinary stars on the grid, then a faint background
    vec3 col = brightStars(dir);
    col += starLayer(d, 90.0, 0.035 * StarDensity, 1.1, 0.12, 51.9);
    col += starLayer(d, 210.0, 0.05 * StarDensity, 0.85, 0.0, 71.3) * 0.5;
    // two open clusters: tight knots of young blue-white stars
    vec3 k1 = normalize(vec3(0.55, 0.62, -0.56)), k2 = normalize(vec3(-0.7, -0.2, 0.68));
    float m1 = exp(-acos(clamp(dot(d, k1), -1.0, 1.0)) / 0.035), m2 = exp(-acos(clamp(dot(d, k2), -1.0, 1.0)) / 0.05);
    float km = max(m1, m2);
    if (km > 0.03) {
        col += starLayer(d, 380.0, 0.7 * km, 0.7, 0.0, 311.1) * vec3(0.8, 0.88, 1.0) * 0.8;
        col += vec3(0.25, 0.32, 0.55) * km * 0.03;
    }
    bandOut = 0.0;
    if (MilkyWay > 0.5) {
        vec3 nB = normalize(vec3(0.32, 0.18, 0.93));
        float b = dot(d, nB);
        float band = exp(-b * b / 0.018);
        if (band > 0.02) {
            float cloud = fbm3(d * 5.0);
            float detail = fbm3(d * 14.0 + 3.0);
            float lane = smoothstep(0.45, 0.7, fbm3(d * 8.0 + 11.0)) * exp(-b * b / 0.0035);
            // brighter towards the galactic core
            float core = pow(max(dot(d, normalize(vec3(-0.6, 0.75, 0.25))), 0.0), 3.0);
            float glow = band * (0.35 + 0.65 * cloud) * (0.6 + 0.4 * detail) * (1.0 - 0.75 * lane);
            vec3 tint = mix(vec3(0.35, 0.42, 0.65), vec3(0.85, 0.72, 0.60), core);
            col += tint * glow * (0.05 + 0.08 * core);
            col += starLayer(d, 260.0, 0.4 * band * StarDensity, 0.7, 0.0, 133.7) * 0.4 * band * (1.0 - 0.8 * lane);
            bandOut = band;
        }
        // faint coloured nebulae scattered over the sky (violet emission, teal reflection)
        float neb = smoothstep(0.58, 0.85, fbm3(d * 1.7 + 40.0));
        if (neb > 0.0) {
            vec3 nc = mix(vec3(0.50, 0.16, 0.55), vec3(0.12, 0.45, 0.58), vnoise3(d * 2.2 + 9.0));
            col += nc * neb * fbm3(d * 7.0 + 2.0) * 0.06;
        }
    }
    return col * StarBright;
}

/** Thin moonlit clouds on a high plane; returns coverage in a and colour in rgb. */
vec4 nightClouds(vec3 dir) {
    if (Clouds <= 0.001 || dir.y < 0.01) return vec4(0.0);
    vec2 q = dir.xz / dir.y * 0.9 + CamXZ + vec2(Time * 0.004, Time * 0.0015);
    float n = fbm3(vec3(q * 1.3, Time * 0.003));
    n += 0.35 * fbm3(vec3(q * 4.5, 5.0 + Time * 0.006)) - 0.17;
    float lo = 1.0 - Clouds * 0.9;
    float cov = smoothstep(lo, lo + 0.3, n) * smoothstep(0.01, 0.18, dir.y);
    float a = acos(clamp(dot(dir, MoonDir), -1.0, 1.0));
    float near = exp(-max(a - Radius, 0.0) / 0.3);
    // silver lining: thin edges close to the moon light up
    float edge = cov * (1.0 - cov) * 4.0;
    vec3 c = vec3(0.025, 0.03, 0.045) + MoonCol * (near * (0.25 + 0.9 * edge) + 0.015);
    return vec4(c, cov * 0.92);
}

/** Moon disc colour: ivory, a touch warm, so it reads as a soft lamp rather than a grey rock. */
const vec3 MOON_IVORY = vec3(1.0, 0.965, 0.88);

vec3 moonAndHalo(vec3 dir, vec3 sky) {
    float cosA = dot(dir, MoonDir);
    float a = acos(clamp(cosA, -1.0, 1.0));
    float edge = max(a - Radius, 0.0);
    // glow: warm ivory right at the rim, fading into the cold moonlit sky further out
    vec3 rimGlow = mix(MOON_IVORY, MoonCol, smoothstep(0.0, 0.08, edge));
    // the horizon cuts the disc: below it (open sea, the void) only a dim glow remains
    float hz = smoothstep(-0.004, 0.012, dir.y);
    sky += rimGlow * (0.30 * exp(-edge / 0.03) + 0.09 * exp(-edge / 0.14)) * mix(0.3, 1.0, hz);
    // where the moon sinks, a band of its light spreads along the horizon
    vec2 hd = normalize(dir.xz + vec2(1e-5)), hm = normalize(MoonDir.xz + vec2(1e-5));
    float side = acos(clamp(dot(hd, hm), -1.0, 1.0));
    float sunk = smoothstep(0.0, -Radius * 0.5, MoonDir.y - Radius) + smoothstep(Radius, 0.0, MoonDir.y) * 0.5;
    sky += MOON_IVORY * exp(-abs(dir.y) / 0.012) * exp(-side / (Radius * 1.6)) * 0.22 * clamp(sunk + 0.4, 0.0, 1.0);
    // ice halo, a faint ring well outside the big disc
    if (Halo > 0.0) {
        float hr0 = Radius + 0.36;
        float hr = exp(-pow((a - hr0) / 0.025, 2.0));
        sky += mix(MOON_IVORY, MoonCol, 0.5) * hr * 0.03 * Halo;
    }
    if (cosA > 0.0 && a < Radius + 4.0 * PixelAngle) {
        vec3 r = normalize(cross(MoonDir, vec3(0.0, 1.0, 0.0)));
        vec3 u = cross(r, MoonDir);
        vec2 q = vec2(dot(dir, r), dot(dir, u)) / Radius;
        float rr = length(q);
        vec2 qc = rr > 0.999 ? q / rr * 0.999 : q;
        vec3 sn = vec3(qc, sqrt(max(1.0 - dot(qc, qc), 0.0)));
        // full moon, evenly lit; only a few large, very soft and pale maria, no craters
        float maria = smoothstep(0.42, 0.68, fbm3(sn * 1.5 + 7.0));
        float shade = 1.0 - 0.13 * maria - 0.04 * (vnoise3(sn * 5.0 + 3.0) - 0.5);
        // gentle limb: slightly brighter, creamier centre
        float limb = mix(0.9, 1.0, sqrt(sn.z));
        vec3 disc = MOON_IVORY * shade * limb * 1.08;
        // soft edge a few pixels wide, so the disc glows instead of being cut out
        float soft = max(2.5 * PixelAngle / Radius, 0.004);
        float aa = (1.0 - smoothstep(1.0 - soft, 1.0, rr)) * hz;
        // a little dimmer and creamier close to the horizon, where it shines through more air
        disc *= mix(vec3(0.86, 0.82, 0.74), vec3(1.0), smoothstep(0.0, 0.1, dir.y));
        sky = mix(sky, disc, aa);
    }
    return sky;
}

vec3 meteors(vec3 dir) {
    vec3 acc = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        vec4 head = P[17 + i * 2];
        vec4 tail = P[18 + i * 2];
        if (head.w <= 0.0) continue;
        vec3 v = head.xyz - tail.xyz;
        float t = clamp(dot(dir - tail.xyz, v) / max(dot(v, v), 1e-6), 0.0, 1.0);
        float dd = length(dir - (tail.xyz + v * t));
        float w = PixelAngle * (0.5 + 1.1 * t);
        float streak = exp(-(dd * dd) / (w * w)) * pow(t, 1.6);
        float hd = length(dir - head.xyz);
        float glow = exp(-hd / (PixelAngle * 3.0)) * 0.6;
        vec3 c = mix(vec3(0.55, 0.75, 1.0), vec3(1.0, 0.96, 0.88), t);
        acc += c * (streak + glow) * head.w * 1.6;
    }
    return acc;
}

vec3 nightSky(vec3 dir, vec3 aurora) {
    vec3 sky = skyBase(dir);
    float a = acos(clamp(dot(dir, MoonDir), -1.0, 1.0));
    // extinction near the horizon, glare around the moon
    // mild extinction close to the horizon on both sides, so the void below shows stars too
    float starVis = (0.3 + 0.7 * smoothstep(0.0, 0.22, abs(dir.y))) * (1.0 - 0.9 * exp(-max(a - Radius, 0.0) / 0.25)) * (1.0 - Rain);
    float band;
    vec3 stars = starfield(dir, band) * starVis;
    // Aurora: a little less saturated so it sits in the cold palette, washed out close to the moon;
    // its glow brightens the sky enough to hide the faintest stars under it
    float al = dot(aurora, vec3(0.2126, 0.7152, 0.0722));
    aurora = mix(vec3(al), aurora, 0.8) * 0.85 * (1.0 - 0.55 * exp(-max(a - Radius, 0.0) / 0.3));
    stars *= (1.0 - min(al * 1.5, 0.45)) * mix(1.0, 0.85, AuroraOn);
    vec4 cl = nightClouds(dir);
    cl.rgb += AuroraAmb * 0.04;
    sky += stars * (1.0 - cl.a);
    sky = moonAndHalo(dir, sky);
    // the curtains hang in front of the moon but above the clouds
    sky += aurora;
    // clouds drift in front of the moon too, lit from behind
    sky = mix(sky, cl.rgb + MoonCol * 0.6 * exp(-max(a - Radius, 0.0) / 0.12) * cl.a, cl.a);
    sky += meteors(dir) * (1.0 - cl.a * 0.85);
    return sky;
}

// ---------------------------------------------------------------- terrain
/** Voxel cell code at an integer cell (relative to the camera block). a = 0 means empty. */
vec4 voxelAt(ivec3 cell, out bool sectionEmpty) {
    ivec3 w = (cell + CamMod) & 127;
    int idx = (w.x >> 4) + (w.y >> 4) * 8 + (w.z >> 4) * 64;
    ivec2 tile = ivec2(idx & 31, idx >> 5);
    sectionEmpty = texelFetch(FlagSampler, tile, 0).r < 0.5;
    if (sectionEmpty) return vec4(0.0);
    ivec3 l = w & 15;
    ivec2 t = tile * 64 + ivec2((l.y & 3) * 16 + l.x, (l.y >> 2) * 16 + l.z);
    return texelFetch(VoxelSampler, t, 0);
}

/** Distance from the ray p + L t (t >= 0) to an axis-aligned box centred at the origin with half extents h. */
float rayBoxDist(vec3 p, vec3 L, vec3 h) {
    float t = 0.0;
    vec3 q;
    for (int k = 0; k < 3; k++) {
        q = clamp(p + L * t, -h, h);
        t = max(dot(q - p, L), 0.0);
    }
    q = clamp(p + L * t, -h, h);
    return length(p + L * t - q);
}

bool inWindow(ivec3 cell) {
    ivec3 r = cell - WinMin;
    return all(greaterThanEqual(r, ivec3(0))) && all(lessThan(r, ivec3(128)));
}

/**
 * Amanatides-Woo DDA from x (block-relative coordinates: camera-relative position + CamFrac) towards the light through
 * the voxel window. Each occupied cell is tested against its real box (slabs, fences, carpets...), leaves and glass only
 * dim the light. Empty sections are skipped 16 blocks at once. Returns transmittance; 'leftAt' is where the ray left
 * the window sideways (for the heightmap to continue), or a negative t when it does not need to continue.
 */
float traceVoxels(vec3 x, vec3 L, out float leftAt) {
    leftAt = -1.0;
    ivec3 cell = ivec3(floor(x));
    if (!inWindow(cell)) {
        leftAt = 0.0;
        return 1.0;
    }
    vec3 invL = 1.0 / (abs(L) + 1e-6) * sign(L + 1e-9);
    ivec3 stp = ivec3(sign(L + 1e-9));
    vec3 tDelta = abs(invL);
    vec3 tMax = (vec3(cell) + max(vec3(stp), 0.0) - x) * invL;
    float tCur = 0.0, trans = 1.0;
    int n = VoxelSteps;
    for (int i = 0; i < 256; i++) {
        if (i >= n) break;
        bool secEmpty;
        vec4 v = voxelAt(cell, secEmpty);
        if (secEmpty) {
            // leave this 16^3 section in one jump
            ivec3 w = (cell + CamMod) & 15;
            vec3 bmin = vec3(cell - w), bmax = bmin + 16.0;
            vec3 tb = ((mix(bmin, bmax, step(0.0, L))) - x) * invL;
            float tExit = min(tb.x, min(tb.y, tb.z));
            tCur = max(tCur, tExit) + 1e-3;
            vec3 q = x + L * tCur;
            cell = ivec3(floor(q));
            tMax = (vec3(cell) + max(vec3(stp), 0.0) - x) * invL;
        } else {
            if (v.a > 0.0) {
                float h = v.a * 0.5;
                vec3 cc = vec3(cell) + vec3(0.5, (v.r + v.g) * 0.5, 0.5);
                vec3 ext = vec3(h, max((v.g - v.r) * 0.5, 0.01), h);
                // the penumbra widens with the distance to the shaded point, so block edges read soft and contact stays sharp
                float soft = min(0.06 + tCur * 0.05, 0.7);
                vec3 rel = cc - x;
                vec3 perp = rel - L * max(dot(rel, L), 0.0);
                if (dot(perp, perp) < (1.0 + soft) * (1.0 + soft)) {
                    float d = rayBoxDist(x - cc, L, ext);
                    float occ = 1.0 - smoothstep(0.0, soft, d);
                    if (occ > 0.0) {
                        trans *= 1.0 - v.b * occ;
                        if (trans < 0.03) return 0.0;
                    }
                }
            }
            if (tMax.x < tMax.y && tMax.x < tMax.z) {
                cell.x += stp.x; tCur = tMax.x; tMax.x += tDelta.x;
            } else if (tMax.y < tMax.z) {
                cell.y += stp.y; tCur = tMax.y; tMax.y += tDelta.y;
            } else {
                cell.z += stp.z; tCur = tMax.z; tMax.z += tDelta.z;
            }
        }
        float cy = float(cell.y);
        if (cy > TopRel + 1.0) return trans;          // above the world: nothing more to hit
        if (!inWindow(cell)) {
            // left through the top of the window: still nothing above but the heightmap can tell
            leftAt = tCur;
            return trans;
        }
    }
    leftAt = tCur;
    return trans;
}

/**
 * Long shadows of hills and trees from the heightmap beyond the voxel window: an exact 2D DDA over the height cells from
 * t0 on, so thin walls and single trees are never stepped over (fixed steps made banded stripes far away). The ray
 * stops once it is above the highest terrain in the window.
 */
float traceHeights(vec3 x, vec3 L, float t0) {
    vec2 d = L.xz;
    if (dot(d, d) < 1e-8) return 1.0;
    vec3 o = x + L * (t0 + 0.01);
    ivec2 c = ivec2(floor(o.xz));
    vec2 invD = 1.0 / max(abs(d), vec2(1e-6));
    ivec2 stp = ivec2(d.x >= 0.0 ? 1 : -1, d.y >= 0.0 ? 1 : -1);
    vec2 tMax = (vec2(c) + max(vec2(stp), 0.0) - o.xz) * vec2(stp) * invD;
    float tEnter = 0.0;
    int n = FarSteps;
    for (int i = 0; i < 256; i++) {
        if (i >= n) break;
        float y = o.y + L.y * tEnter;          // the ray is lowest where it enters the cell (it climbs)
        if (y > MaxTopRel + 0.05) return 1.0;
        ivec2 r = c - HWinMin;
        if (any(lessThan(r, ivec2(0))) || any(greaterThanEqual(r, ivec2(512)))) return 1.0;
        vec4 hv = texelFetch(HeightSampler, (c + HCamMod) & 511, 0);
        float top = (hv.r * 255.0 * 256.0 + hv.g * 255.0) + MinYRel;
        if (hv.a > 0.5 && y < top - 0.02) {
            // grazing rays only dim: the shadow edge is soft and widens away from the caster
            float occ = smoothstep(0.0, min(0.12 + tEnter * 0.03, 0.9), top - y);
            return mix(1.0, hv.b < 0.9 ? 0.35 : 0.0, occ);
        }
        if (tMax.x < tMax.y) {
            tEnter = tMax.x; tMax.x += invD.x; c.x += stp.x;
        } else {
            tEnter = tMax.y; tMax.y += invD.y; c.y += stp.y;
        }
    }
    return 1.0;
}

/** Closest approach of the light ray p + L t (t > 0) to the segment a..b: (distance, t). */
vec2 rayToSegment(vec3 p, vec3 L, vec3 a, vec3 b) {
    vec3 ba = b - a, w0 = p - a;
    float bb = max(dot(ba, ba), 1e-6), bl = dot(ba, L), bw = dot(ba, w0), lw = dot(L, w0);
    float den = bb - bl * bl;
    float t = den > 1e-5 ? (bb * -lw + bl * bw) / den : 0.0;
    float u = clamp((bw + bl * max(t, 0.0)) / bb, 0.0, 1.0);
    vec3 q = a + ba * u;
    t = max(dot(q - p, L), 0.0);
    return vec2(length(p + L * t - q), t);
}

/** Distance from the light ray to an oriented box (v0 centre + half right, v1 up + half up, v2 forward + half fwd). */
vec2 rayToBox(vec3 p, vec3 L, vec4 v0, vec4 v1, vec4 v2) {
    vec3 right = normalize(cross(v1.xyz, v2.xyz));
    vec3 rel = p - v0.xyz;
    vec3 o = vec3(dot(rel, right), dot(rel, v1.xyz), dot(rel, v2.xyz));
    vec3 d = vec3(dot(L, right), dot(L, v1.xyz), dot(L, v2.xyz));
    return vec2(rayBoxDist(o, d, vec3(v0.w, v1.w, v2.w)), max(dot(o, d), 0.0));
}

/**
 * Soft shadows of entities (players, mobs) cast from body-part boxes in the shape of their model: a player throws a
 * player-shaped silhouette (head, torso, arms and legs, swinging as they walk). The own body casts too, so the shadow
 * shows in first person. An entity is skipped when the ray misses its bounding capsule; its parts merge into one
 * silhouette (the darkest part wins, overlaps do not stack) with a penumbra that widens away from the caster.
 */
float traceCapsules(vec3 p, vec3 L) {
    float s = 1.0;
    int n = EntityCount;
    for (int e = 0; e < 12; e++) {
        if (e >= n) break;
        vec4 A = P[77 + e * 2], B = P[78 + e * 2];
        vec2 bt = rayToSegment(p, L, A.xyz, B.xyz);
        if (bt.y <= 0.0 || bt.x > A.w + 0.3 + bt.y * 0.04) continue;
        int count = int(B.w / 64.0 + 0.001);
        int start = int(B.w + 0.5) - count * 64;
        float lit = 1.0;
        for (int k = 0; k < 16; k++) {
            if (k >= count) break;
            int i = (start + k) * 3;
            vec2 bd = rayToBox(p, L, P[101 + i], P[102 + i], P[103 + i]);
            if (bd.y <= 0.0) continue;
            // the penumbra widens away from the caster: sharp at the feet, softer further out
            float soft = min(0.02 + bd.y * 0.025, 0.22);
            lit = min(lit, smoothstep(0.0, soft, bd.x));
        }
        s *= mix(0.10, 1.0, lit);
    }
    return s;
}

float worldShadow(vec3 p, vec3 n, float dist) {
    vec3 L = normalize(LightDir);
    vec3 o = p + n * (0.02 + dist * 0.0015);
    vec3 x = o + CamFrac;
    float leftAt;
    float s = traceVoxels(x, L, leftAt);
    if (s > 0.03 && leftAt >= 0.0) s *= traceHeights(x, L, leftAt);
    if (s > 0.03 && dist < 48.0) s *= traceCapsules(o, L);
    return s;
}

vec3 normalAt(vec2 uv, vec3 p) {
    vec2 px = 1.0 / vec2(textureSize(DepthSampler, 0));
    vec3 r1 = viewPos(uv + vec2(px.x, 0.0), texture(DepthSampler, uv + vec2(px.x, 0.0)).r);
    vec3 l1 = viewPos(uv - vec2(px.x, 0.0), texture(DepthSampler, uv - vec2(px.x, 0.0)).r);
    vec3 u1 = viewPos(uv + vec2(0.0, px.y), texture(DepthSampler, uv + vec2(0.0, px.y)).r);
    vec3 d1 = viewPos(uv - vec2(0.0, px.y), texture(DepthSampler, uv - vec2(0.0, px.y)).r);
    vec3 dx = length(r1 - p) < length(p - l1) ? r1 - p : p - l1;
    vec3 dy = length(u1 - p) < length(p - d1) ? u1 - p : p - d1;
    vec3 n = normalize(cross(dy, dx));
    if (dot(n, p) > 0.0) n = -n;
    return n;
}

/**
 * Moonlit ground fog: exponential height fog lying on the sea level, integrated analytically along the view ray.
 * In-scattering uses a forward-peaked Henyey-Greenstein phase, so looking towards the moon the mist glows and the
 * hills, trees and players in between become dark silhouettes against it.
 */
vec3 groundFog(vec3 col, vec3 dir, float dist) {
    if (FogDensity <= 0.0) return col;
    const float H = 7.0;
    float y0 = max(CamY - SeaLevel - 1.0, -10.0);
    float k = FogDensity * 0.03 * exp(-y0 / H);
    float dy = dir.y * dist;
    float od = abs(dir.y) < 1e-3 ? k * dist : k * H * (1.0 - exp(-dy / H)) / dir.y;
    float T = exp(-min(od, 12.0));
    float mu = dot(dir, MoonDir);
    const float g = 0.72;
    float hg = (1.0 - g * g) / pow(1.0 + g * g - 2.0 * g * mu, 1.5);
    vec3 fogCol = vec3(0.035, 0.045, 0.07) + MoonCol * (0.025 + 0.022 * hg) * max(Moonlight, 0.2) + AuroraAmb * 0.03;
    return mix(fogCol, col, T);
}

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec3 scene = texture(InSampler, texCoord).rgb;
    float d = texture(DepthSampler, texCoord).r;
    vec3 outc;
    vec3 dir = viewDir(texCoord);
    if (d <= 0.0) {
        outc = nightSky(dir, texture(AuroraSampler, texCoord).rgb);
        // the mist bank on the horizon, the moon rising out of it
        outc = groundFog(outc, dir, RenderDist * 1.1);
    } else {
        vec3 p = viewPos(texCoord, d);
        float dist = length(p);
        vec3 n = normalAt(texCoord, p);
        float ndl = dot(n, LightDir);
        float shadow = 1.0;
        if (ShadowStr > 0.0 && ndl > 0.02 && dist < ShadowRange) {
            shadow = worldShadow(p, n, dist);
            shadow = mix(shadow, 1.0, smoothstep(ShadowRange * 0.85, ShadowRange, dist));
            shadow = mix(1.0, shadow, ShadowStr);
        }
        float lit = smoothstep(0.0, 0.35, ndl) * shadow;
        // lonely: what the moon does not touch sinks into the dark
        vec3 ambient = vec3(0.70, 0.76, 0.90) * (1.0 - 0.3 * ShadowStr) * mix(1.0, 0.62, Lonely)
                     + Starlight * vec3(0.05, 0.07, 0.12) * max(n.y, 0.0)
                     + AuroraAmb * 0.10 * (0.4 + 0.6 * max(n.y, 0.0));
        vec3 direct = MoonCol * lit * 1.4;
        vec3 f = mix(vec3(1.0), ambient + direct * max(Moonlight, 0.0), clamp(Moonlight, 0.0, 1.0));
        // torches, lava and glowing things keep their own warm light
        float lum = luma(scene);
        float warm = smoothstep(0.04, 0.22, scene.r - scene.b) * smoothstep(0.15, 0.5, lum);
        outc = scene * mix(f, vec3(1.0), warm * 0.75);
        if (Grade > 0.5) {
            vec3 cold = mix(vec3(luma(outc)), outc, mix(0.72, 0.5, Lonely)) * vec3(0.84, 0.95, 1.16);
            outc = mix(cold, outc, warm * 0.8);
        }
        if (Mist > 0.5) {
            float m = smoothstep(RenderDist * 0.5, RenderDist * 0.95, dist);
            outc = mix(outc, skyBase(dir), m * 0.9);
        }
        outc = groundFog(outc, dir, dist);
    }
    if (ShaftsOn > 0.5) {
        outc += MoonCol * texture(ShaftSampler, texCoord).r * ShaftStr * 0.55;
    }
    if (Grade > 0.5) {
        float v = length(texCoord - 0.5) * 1.35;
        outc *= mix(1.0, mix(0.82, 0.62, Lonely), smoothstep(mix(0.45, 0.3, Lonely), 1.0, v));
    }
    outc = outc / (1.0 + max(outc - 1.0, 0.0));
    if (Lonely > 0.5) {
        // a cold, quiet frame: slight overall blue shift and a fine, slow film grain in the darks
        // (the world only: the moon keeps its own ivory)
        outc = mix(outc, outc * vec3(0.92, 0.97, 1.08), d > 0.0 ? 0.6 : 0.2);
        float grain = hash13(vec3(gl_FragCoord.xy, floor(Time * 24.0))) - 0.5;
        outc += grain * 0.018 * (1.0 - luma(outc));
        outc = max(outc, vec3(0.0));
    }
    fragColor = vec4(outc, 1.0);
}
