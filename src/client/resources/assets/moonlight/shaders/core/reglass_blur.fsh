#version 330

// Separable gaussian for the glass backdrop (weights computed in-shader).
// P[0] = (texelX, texelY, dirX, dirY), P[1].x = radius
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texelSize = P[0].xy;
    vec2 direction = P[0].zw;
    float radius = P[1].x;
    vec2 uv = texCoord;
    float sigma = max(radius * 0.5, 0.5);
    float k = -0.5 / (sigma * sigma);
    vec3 sum = texture(InSampler, uv).rgb;
    float wsum = 1.0;
    for (float f = 1.0; f <= 64.0; f += 1.0) {
        if (f > radius) break;
        float w = exp(f * f * k);
        vec2 o = f * texelSize * direction;
        sum += (texture(InSampler, uv + o).rgb + texture(InSampler, uv - o).rgb) * w;
        wsum += 2.0 * w;
    }
    fragColor = vec4(sum / wsum, 1.0);
}
