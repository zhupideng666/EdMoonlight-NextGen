#version 330

// PostProcessing shadow: box-downsample of the silhouette alpha by P[0].x (2, 4, 8 or 16) with bilinear 2x2 taps.
// P[0].yz = low-res target size, P[0].w unused, P[1].xy = 1 / source size.
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

void main() {
    float f = P[0].x;
    vec2 origin = floor(texCoord * P[0].yz) * f;
    int n = int(f * 0.5);
    float sum = 0.0;
    for (int j = 0; j < n; j++) {
        for (int i = 0; i < n; i++) {
            sum += texture(InSampler, (origin + vec2(2.0 * float(i) + 1.0, 2.0 * float(j) + 1.0)) * P[1].xy).a;
        }
    }
    fragColor = vec4(0.0, 0.0, 0.0, sum / float(n * n));
}
