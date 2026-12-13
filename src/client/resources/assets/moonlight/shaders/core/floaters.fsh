#version 330

// EdMoonlight Floaters (飞蚊症): the drifting dark threads and specks inside the eye.
// They sit in front of the retina, so they stay fairly sharp even when Myopia blurs the
// world, and they are most visible against bright backgrounds. Each floater is a soft
// thread or blob that drifts slowly; a camera-lag offset makes them swim when you turn
// your head, then settle. Drawn over the finished frame, independent of depth.

uniform sampler2D InSampler;

layout(std140) uniform EdParams {
    vec4 P[4];
};

#define Time      P[0].x
#define SwimX     P[0].y
#define SwimY     P[0].z
#define Count     P[0].w
#define Size      P[1].x
#define Opacity   P[1].y
#define Threshold P[1].z
#define Seed      P[1].w

in vec2 texCoord;
out vec4 fragColor;

float h11(float n) { return fract(sin(n) * 43758.5453); }
vec2  h21(float n) { return fract(sin(vec2(n, n + 31.7)) * vec2(43758.5453, 24634.6345)); }
float sm01(float x) { return clamp(x, 0.0, 1.0); }
float blob(float d, float r) { return 1.0 - smoothstep(r * 0.2, r, d); }

void main() {
    vec3 c = texture(InSampler, texCoord).rgb;
    float lum = dot(c, vec3(0.299, 0.587, 0.114));
    // always a little visible, clearly stronger on bright sky / white walls
    float vis = mix(0.35, 1.0, smoothstep(Threshold - 0.15, Threshold + 0.25, lum));

    vec2 ts = vec2(textureSize(InSampler, 0));
    float ar = ts.x / max(ts.y, 1.0);
    vec2 arv = vec2(ar, 1.0);
    vec2 uv = texCoord;

    int n = int(clamp(Count, 1.0, 16.0));
    float dark = 0.0;
    for (int i = 0; i < 16; i++) {
        if (i >= n) break;
        float fi = float(i);
        vec2 h = h21(fi + Seed * 13.0);
        vec2 base = vec2(0.14 + 0.72 * h.x, 0.18 + 0.64 * h.y);
        float ph = h11(fi * 7.13 + Seed);
        base += vec2(sin(Time * 0.31 + ph * 6.28), cos(Time * 0.24 + ph * 4.1)) * 0.022;
        base += vec2(SwimX, SwimY);

        float kind = h11(fi * 3.7 + Seed * 2.0);
        float d;
        if (kind < 0.62) {
            float ang = h11(fi * 5.1 + Seed) * 6.2831853 + Time * 0.04 * (h11(fi * 2.9 + Seed) - 0.5);
            float len = (0.02 + h11(fi * 2.3 + Seed) * 0.05) * Size;
            vec2 dir = vec2(cos(ang), sin(ang));
            vec2 p0 = base - dir * len * 0.5;
            vec2 p1 = base + dir * len * 0.5;
            vec2 pa = (uv - p0) * arv;
            vec2 ba = (p1 - p0) * arv;
            float t = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);
            d = length(pa - ba * t);
        } else {
            d = length((uv - base) * arv);
        }

        float r = (0.0022 + h11(fi * 9.1 + Seed) * 0.0045) * Size;
        float a = blob(d, r) * Opacity * (0.5 + 0.5 * h11(fi * 1.7 + Seed));
        dark += a;
    }

    dark = clamp(dark, 0.0, 0.85) * vis;
    // floaters read as slightly darker, lower-contrast smudges rather than hard dots
    vec3 outc = c * (1.0 - dark * 0.9);
    outc = mix(outc, c * 0.55, dark * 0.18);
    fragColor = vec4(outc, 1.0);
}
