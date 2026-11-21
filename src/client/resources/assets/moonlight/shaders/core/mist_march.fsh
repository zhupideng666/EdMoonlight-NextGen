#version 330

// EdMoonlight DreamMist: raymarched volumetric ground mist (half resolution, runs after the level, before the hand).
// A height layer of 3D value noise that drifts with the wind and slowly boils; lit by an ambient palette colour
// plus forward-scattered sunlight with a one-sample self shadow. Output: premultiplied in-scatter + transmittance.
// Noise is periodic over 4096 blocks so the wrapped camera origin never makes the pattern jump.
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[16];
};
// P[0..3] = inverse(projection * viewRotation): NDC -> camera-relative world direction
#define Origin P[4].xyz      // wrapped noise-space position of the camera
#define Time P[4].w
#define SunDir P[5].xyz
#define Density P[5].w
#define Ambient P[6].rgb
#define BaseY P[6].w         // layer bottom, relative to the camera
#define LitColor P[7].rgb
#define Height P[7].w
#define Ambient2 P[8].rgb
#define MaxDist P[8].w
#define SunColor P[9].rgb
#define Coverage P[9].w
#define Steps P[10].x
#define Glow P[10].y
#define ZeroToOne P[10].z
#define Daylight P[10].w

in vec2 texCoord;
out vec4 fragColor;

const float PERIOD = 4096.0;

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

float heightMask(float y) {
    float h = y - BaseY;
    return smoothstep(-0.6, 0.8, h) * exp(-max(h, 0.0) / max(0.3, Height * 0.45)) * (1.0 - smoothstep(Height, Height * 1.6 + 1.0, h));
}

float density(vec3 rel) {
    float hm = heightMask(rel.y);
    if (hm < 0.002) return 0.0;
    vec3 p = Origin + rel;
    // big rolling billows, warped so they are not blobby
    float warp = vnoise(p + vec3(0.0, Time * 0.35, 0.0), 32.0);
    p.xz += (warp - 0.5) * 9.0;
    float n = vnoise(p, 16.0) * 0.62 + vnoise(p * vec3(1.0, 1.6, 1.0) + 17.0, 8.0) * 0.28 + vnoise(p + 41.0, 4.0) * 0.10;
    // fronts that roll over the ground
    float wave = 0.5 + 0.5 * sin((p.x + p.z) * (6.2831853 * 112.0 / PERIOD) - Time * 0.6);
    n = n * (0.8 + 0.35 * wave);
    // value-noise fbm clusters around 0.5: stretch it so billows and clear gaps both show
    n = clamp((n - 0.5) * 2.2 + 0.5, 0.0, 1.0);
    float shape = smoothstep(1.0 - Coverage - 0.15, 1.0 - Coverage + 0.2, n);
    return hm * (0.06 + 0.94 * shape) * Density;
}

void main() {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    float d = texture(DepthSampler, texCoord).r;
    vec2 ndc = texCoord * 2.0 - 1.0;
    vec4 far = inv * vec4(ndc, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
    vec3 dir = normalize(far.xyz / far.w);
    float sceneDist = MaxDist;
    if (d > 0.0) {
        float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
        vec4 v = inv * vec4(ndc, z, 1.0);
        sceneDist = min(MaxDist, length(v.xyz / v.w));
    }

    // only march the part of the ray inside the layer
    float top = BaseY + Height * 1.6 + 1.0, bottom = BaseY - 0.6;
    float t0 = 0.0, t1 = sceneDist;
    if (abs(dir.y) > 1e-4) {
        float ta = (bottom) / dir.y, tb = (top) / dir.y;
        float lo = min(ta, tb), hi = max(ta, tb);
        t0 = max(t0, lo);
        t1 = min(t1, hi);
    } else if (0.0 < bottom || 0.0 > top) {
        t1 = -1.0;
    }
    if (t1 <= t0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    int steps = int(Steps);
    float len = t1 - t0;
    float dt = len / Steps;
    // interleaved gradient noise: breaks the slices up, the blur pass smooths it
    float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float mu = dot(dir, SunDir);
    float g = 0.55;
    float hg = (1.0 - g * g) / pow(1.0 + g * g - 2.0 * g * mu, 1.5) * 0.08;
    float phase = 0.35 + Glow * hg;

    float trans = 1.0;
    vec3 scat = vec3(0.0);
    for (int i = 0; i < 48; i++) {
        if (i >= steps) break;
        float t = t0 + (float(i) + jit) * dt;
        vec3 rel = dir * t;
        float sd = density(rel);
        if (sd > 0.0005) {
            float fade = 1.0 - smoothstep(MaxDist * 0.6, MaxDist, t);
            sd *= fade;
            // one shadow sample toward the sun
            float occ = density(rel + SunDir * 2.5);
            float lit = exp(-occ * 6.0);
            float hue = vnoise(Origin + rel, 64.0);
            vec3 amb = mix(Ambient, Ambient2, hue);
            vec3 col = mix(amb, LitColor, lit * 0.55 * Daylight) + SunColor * (phase * lit * Daylight);
            // tops of the layer catch more light
            col *= 0.85 + 0.25 * smoothstep(0.0, Height, rel.y - BaseY);
            float a = 1.0 - exp(-sd * dt);
            scat += trans * a * col;
            trans *= 1.0 - a;
            if (trans < 0.02) break;
        }
    }
    fragColor = vec4(scat, trans);
}
