#version 330

// PostProcessing shadow: one axis of a normalised Gaussian on the silhouette alpha. Taps are merged in pairs so one
// bilinear fetch reads two texels (weights and offsets come from ShadowEngine.kernel).
// P[0].xy = direction / texture size, P[0].z = pair count, P[0].w = centre weight, P[1..15] = (offset, weight) x2.
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[16]; };

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 dir = P[0].xy;
    int pairs = int(P[0].z);
    float a = texture(InSampler, texCoord).a * P[0].w;
    for (int i = 0; i < pairs; i++) {
        vec4 q = P[1 + i / 2];
        vec2 ow = (i % 2 == 0) ? q.xy : q.zw;
        a += (texture(InSampler, texCoord + dir * ow.x).a + texture(InSampler, texCoord - dir * ow.x).a) * ow.y;
    }
    fragColor = vec4(0.0, 0.0, 0.0, a);
}
