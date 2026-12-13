#version 330

// EdMoonlight ChestESP: separable gaussian of the coloured silhouette mask along `direction`.
// Colour is averaged weighted by alpha, so neighbouring chests of different colours keep their own tint.
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define texelSize P[0].xy
#define direction P[0].zw
#define radius P[1].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 offset = direction * texelSize;
    float sigma = max(radius / 2.0, 0.5);
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (float r = -radius; r <= radius; r++) {
        float w = exp(-(r * r) / (2.0 * sigma * sigma));
        vec4 c = texture(InSampler, texCoord + offset * r);
        sum += vec4(c.rgb * c.a, c.a) * w;
        weights += w;
    }
    sum /= weights;
    fragColor = vec4(sum.a > 1.0e-4 ? sum.rgb / sum.a : vec3(0.0), sum.a);
}
