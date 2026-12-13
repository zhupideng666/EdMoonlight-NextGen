#version 330

// EdMoonlight Myopia (近视): true distance-dependent defocus, not a screen-wide blur.
// Near stays sharp, far melts into a circular bokeh disc whose radius follows the real
// diopter curve (clear up to the far point, then grows with distance). The world depth
// buffer drives the radius, so "near sharp / far blurry" is real per-pixel distance,
// plus the optical tells of myopia: longitudinal chromatic fringing, optional astigmatism
// and highlight bloom into soft discs.
//
// The centre pixel always contributes weight 1.0 (see the seed of sum/wsum below): a pixel
// whose whole disc lands on nearer occluders would otherwise divide 0 by 0 and go black.
// That was the scattered black speckle.

uniform sampler2D InSampler;     // sharp scene copy
uniform sampler2D DepthSampler;  // world depth

layout(std140) uniform EdParams {
    vec4 P[16];
};

// P[0..3] = inverse(projection * viewRotation): NDC -> camera-relative world
#define Strength  P[4].x   // blur growth per block beyond ClearDist
#define ClearDist P[4].y   // far point in blocks (nearer stays sharp)
#define MaxBlur   P[4].z   // cap on the disc radius, in pixels
#define ZeroToOne P[4].w
#define Chromatic P[5].x   // longitudinal dispersion (R/B split of the disc)
#define Astig     P[5].y   // 0..1 astigmatism stretch
#define Bokeh     P[5].z   // highlight bloom boost
#define Samples   P[5].w   // tap count

in vec2 texCoord;
out vec4 fragColor;

const int MAX_TAPS = 24;
const float GOLDEN = 2.39996323;

float toDist(vec2 uv, float d) {
    if (d <= 0.0) return 1.0e5; // sky = infinitely far
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    vec2 ndc = uv * 2.0 - 1.0;
    float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
    vec4 v = inv * vec4(ndc, z, 1.0);
    vec3 rel = v.xyz / v.w;
    return length(rel);
}

void main() {
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));

    vec4 centre = texture(InSampler, texCoord);
    float d0 = texture(DepthSampler, texCoord).r;
    float dist = toDist(texCoord, d0);

    // diopter curve: clear within the far point, then the disc grows and saturates
    float radius = MaxBlur * (1.0 - exp(-max(0.0, dist - ClearDist) * Strength));

    // sharp zone: nothing to do, skip the whole disc loop
    if (radius < 0.5) {
        fragColor = vec4(centre.rgb, 1.0);
        return;
    }

    int ns = clamp(int(Samples), 4, MAX_TAPS);
    float ca = Chromatic;
    vec2 axis = normalize(vec2(1.0, 0.35));

    // seed with the centre sample so wsum can never reach zero (no black holes)
    vec3 sum = centre.rgb;
    float wsum = 1.0;
    for (int i = 0; i < MAX_TAPS; i++) {
        if (i >= ns) break;
        float fi = float(i) + 0.5;
        float r = sqrt(fi / float(ns));
        float a = fi * GOLDEN;
        vec2 o = vec2(cos(a), sin(a)) * r;
        o += axis * dot(o, axis) * Astig;

        vec2 uv = texCoord + o * radius * px;
        // taps nearer than the centre are occluders: a sharp edge must not bleed into the blur
        float delta = dist - toDist(uv, texture(DepthSampler, uv).r);
        float w = clamp(1.0 - smoothstep(0.0, 0.6, delta), 0.0, 1.0);
        if (w <= 0.0) continue;

        vec3 c;
        c.r = texture(InSampler, texCoord + o * (radius * (1.0 + ca)) * px).r;
        c.g = texture(InSampler, texCoord + o * radius * px).g;
        c.b = texture(InSampler, texCoord + o * (radius * (1.0 - ca)) * px).b;

        // bright sources survive across the disc (bokeh lights)
        float l = dot(c, vec3(0.299, 0.587, 0.114));
        float boost = 1.0 + Bokeh * smoothstep(0.5, 1.0, l);
        sum += c * (w * boost);
        wsum += w * boost;
    }

    fragColor = vec4(sum / wsum, 1.0);
}
