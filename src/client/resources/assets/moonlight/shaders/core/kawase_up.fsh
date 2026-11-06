#version 330

// Dual Kawase blur, upsample step (EdMoonlight BlurEngine)
uniform sampler2D InSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 halfPixel = 0.5 / vec2(textureSize(InSampler, 0));
    float offset = 1.5;
    vec4 sum = texture(InSampler, texCoord + vec2(-halfPixel.x * 2.0, 0.0) * offset);
    sum += texture(InSampler, texCoord + vec2(-halfPixel.x, halfPixel.y) * offset) * 2.0;
    sum += texture(InSampler, texCoord + vec2(0.0, halfPixel.y * 2.0) * offset);
    sum += texture(InSampler, texCoord + vec2(halfPixel.x, halfPixel.y) * offset) * 2.0;
    sum += texture(InSampler, texCoord + vec2(halfPixel.x * 2.0, 0.0) * offset);
    sum += texture(InSampler, texCoord + vec2(halfPixel.x, -halfPixel.y) * offset) * 2.0;
    sum += texture(InSampler, texCoord + vec2(0.0, -halfPixel.y * 2.0) * offset);
    sum += texture(InSampler, texCoord + vec2(-halfPixel.x, -halfPixel.y) * offset) * 2.0;
    fragColor = vec4((sum / 12.0).rgb, 1.0);
}
