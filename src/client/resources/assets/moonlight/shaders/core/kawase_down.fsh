#version 330

// Dual Kawase blur, downsample step (EdMoonlight BlurEngine)
uniform sampler2D InSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 halfPixel = 0.5 / vec2(textureSize(InSampler, 0));
    float offset = 1.5;
    vec4 sum = texture(InSampler, texCoord) * 4.0;
    sum += texture(InSampler, texCoord - halfPixel * offset);
    sum += texture(InSampler, texCoord + halfPixel * offset);
    sum += texture(InSampler, texCoord + vec2(halfPixel.x, -halfPixel.y) * offset);
    sum += texture(InSampler, texCoord - vec2(halfPixel.x, -halfPixel.y) * offset);
    fragColor = vec4((sum / 8.0).rgb, 1.0);
}
