#version 330

// EdMoonlight Moonlight: crepuscular rays from the moon (half resolution, RGBA16F).
// The light source is the moon disc and its glow, visible only where the sky shows (depth = 0). Each pixel marches
// towards the moon's screen position and sums that source with decay, so terrain, trees and players in front of the
// moon cut dark gaps into the beams. moonlight.fsh adds the result to the whole picture.
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
// P[0..3] inverse(projection * viewRotation)
#define MoonDir P[4].xyz
#define ZeroToOne P[4].w
#define MoonUv P[5].xy
#define Radius P[5].z
#define Time P[5].w

in vec2 texCoord;
out vec4 fragColor;

vec3 viewDir(vec2 uv) {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    vec4 far = inv * vec4(uv * 2.0 - 1.0, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
    return normalize(far.xyz / far.w);
}

float source(vec2 uv) {
    if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) return 0.0;
    if (texture(DepthSampler, uv).r > 0.0) return 0.0;
    vec3 dir = viewDir(uv);
    if (dir.y < -0.004) return 0.0;
    float a = acos(clamp(dot(dir, MoonDir), -1.0, 1.0));
    // the disc is huge now: a moderate source inside, a glow measured from its edge
    return 0.8 * exp(-max(a - Radius, 0.0) / 0.08) + (a < Radius ? 0.5 : 0.0);
}

void main() {
    const int N = 40;
    vec2 delta = (MoonUv - texCoord) / float(N);
    float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    vec2 uv = texCoord + delta * jit;
    float decay = 1.0, sum = 0.0;
    for (int i = 0; i < N; i++) {
        sum += source(uv) * decay;
        decay *= 0.965;
        uv += delta;
    }
    sum /= float(N);
    // beams flicker very slightly as thin air drifts through them
    float shimmer = 0.92 + 0.08 * sin(Time * 0.7 + atan(texCoord.y - MoonUv.y, texCoord.x - MoonUv.x) * 9.0);
    fragColor = vec4(vec3(sum * shimmer), 1.0);
}
