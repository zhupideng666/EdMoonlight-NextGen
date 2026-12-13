#version 330

// EdMoonlight Aurora: curtains of light high in the sky, drawn only on sky pixels (depth = 0) into the main target,
// before puddles / mist (so puddles can reflect them and mist hides them).
// Volume rendering of a thin emissive layer: the ray is sampled on N horizontal planes between the bottom and the top
// of the curtain band. On each plane the curtain is a thin sheet along an isoline of a slowly drifting, domain-warped
// noise field (folds and spirals), broken into vertical rays by a fast noise along it. The lower edge is sharp and
// bright green, the top fades out into purple / red, as real auroras (oxygen 557.7 nm low, 630 nm high).
// Plane projection makes the rays converge towards the zenith like real ones seen from below.
// This pass only computes the emitted light (into an RGBA16F target, usually at half resolution);
// aurora_composite.fsh adds it to the sky at full resolution.
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[16];
};
// P[0..3] inverse(projection * viewRotation)
#define Time P[4].x
#define Intensity P[4].y
#define Visibility P[4].z
#define ZeroToOne P[4].w
#define ColLow P[5].rgb
#define Steps P[5].w
#define ColMid P[6].rgb
#define Scale P[6].w
#define ColHigh P[7].rgb
#define Drift P[8].xy          // camera xz in curtain units: the curtains are fixed in the world
#define CamY P[8].z
#define BaseY P[8].w           // world altitude of the lower edge
#define Ratio P[9].x           // full-res pixels per output pixel (1 or 2)

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i), b = hash(i + vec2(1.0, 0.0)), c = hash(i + vec2(0.0, 1.0)), d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

/** Curtain density on one plane; p in curtain units, h = 0 at the bottom edge .. 1 at the top.
 *  fp = distance (curtain units) between this sample and the next along the ray: the sheet is pre-filtered over that
 *  footprint (wider, dimmer, same energy) so a sheet that falls between two planes is not lost, and the fine rays fade
 *  to their mean where they would alias. Without this the low sky breaks into disconnected stripes. */
float curtain(vec2 p, float h, float t, float fp) {
    // slow large-scale warp: the bands fold and wander
    vec2 w = p + vec2(noise(p * 0.35 + vec2(t * 0.03, 0.0)), noise(p * 0.35 + vec2(5.2, -t * 0.025))) * 2.4;
    w += vec2(noise(w * 0.9 - t * 0.05), noise(w * 0.9 + 3.7 + t * 0.04)) * 0.5;
    float s = noise(w * 0.3 + vec2(0.0, t * 0.01));
    // thin sheet along the isoline s = 0.5, a second fainter one beside it
    float ds = 0.45 * fp;                      // footprint in s (s changes ~0.45 per curtain unit)
    float w1 = sqrt(1.0 / 121.0 + ds * ds), w2 = sqrt(1.0 / 196.0 + ds * ds);
    float a1 = (s - 0.5) / w1, a2 = (s - 0.36) / w2;
    float sheet = exp(-a1 * a1) * (1.0 / 11.0) / w1
                + 0.5 * exp(-a2 * a2) * (1.0 / 14.0) / w2;
    // far from both sheets nothing is visible (< 1/255 even summed over every plane at max intensity)
    if (sheet < 1e-4) return 0.0;
    // vertical rays: fast flicker along the curtain, stretched upward (constant in h)
    float rays = noise(w * vec2(7.0, 7.0) + vec2(t * 0.35, -t * 0.2));
    rays = 0.35 + 0.65 * smoothstep(0.25, 0.85, rays);
    rays = mix(rays, 0.68, smoothstep(0.06, 0.25, fp));
    // pulsing patches that wander along the curtains
    float pulse = 0.55 + 0.45 * noise(w * 0.6 + t * 0.15);
    return sheet * rays * pulse;
}

/** True if any full-res pixel this output texel feeds (through the bilinear upsample) shows sky. */
bool anySky() {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 c = ivec2(floor(texCoord * vec2(size)));
    if (Ratio < 1.5) return texelFetch(DepthSampler, clamp(c, ivec2(0), size - 1), 0).r <= 0.0;
    for (int y = -2; y <= 1; y++) {
        for (int x = -2; x <= 1; x++) {
            if (texelFetch(DepthSampler, clamp(c + ivec2(x, y), ivec2(0), size - 1), 0).r <= 0.0) return true;
        }
    }
    return false;
}

void main() {
    fragColor = vec4(0.0);
    if (Visibility <= 0.001 || !anySky()) return;
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    vec4 far = inv * vec4(texCoord * 2.0 - 1.0, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
    vec3 dir = normalize(far.xyz / far.w);
    if (dir.y < 0.005) return;

    // low sky: the ray crosses much more curtain per plane, so take more planes there
    vec2 slope = dir.xz / dir.y;
    float dist = length(slope);
    int n = min(48, int(Steps * mix(1.0, 1.8, smoothstep(1.0, 5.0, dist))));
    float fp = dist * 1.6 * Scale / float(n);
    float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy * Ratio, vec2(0.06711056, 0.00583715))));
    vec3 acc = vec3(0.0);
    for (int i = 0; i < 48; i++) {
        if (i >= n) break;
        float h = (float(i) + jit) / float(n);
        // plane at a fixed world altitude; Scale is curtain units per (BaseY - 64) blocks
        float alt = (BaseY - 64.0) * (1.0 + h * 1.6) + 64.0;
        float above = max(alt - CamY, 40.0) / (BaseY - 64.0);
        // fade by the real horizontal distance of this sample, not per ray: per ray, a far curtain lost its
        // lower edge while its top (seen higher, at a smaller ray distance) stayed, floating as a detached band.
        // rd only grows with h, so once past the fade every later plane is too.
        float rd = dist * above;
        if (rd > 14.0) break;
        vec2 p = slope * (above * Scale) + Drift;
        float c = curtain(p, h, Time, fp);
        if (c <= 0.0) continue;
        // sharp lower edge, slow fade upward
        float profile = smoothstep(0.0, 0.06, h) * exp(-h * 1.8);
        vec3 col = h < 0.35 ? mix(ColLow, ColMid, h / 0.35) : mix(ColMid, ColHigh, (h - 0.35) / 0.65);
        acc += col * c * profile * (1.0 - smoothstep(4.0, 14.0, rd));
    }
    acc *= 7.0 / float(n);
    float horizon = smoothstep(0.0, 0.3, dir.y);
    fragColor = vec4(acc * horizon * Intensity * Visibility, 1.0);
}
