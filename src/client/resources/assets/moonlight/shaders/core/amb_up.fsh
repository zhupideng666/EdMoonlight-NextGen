#version 330

// EdMoonlight Ambience: bloom upsample: this level (InSampler) + the tent-filtered coarser level (LowSampler).
uniform sampler2D InSampler;
uniform sampler2D LowSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 px = 1.0 / vec2(textureSize(LowSampler, 0));
    vec3 low = texture(LowSampler, texCoord).rgb * 4.0;
    low += (texture(LowSampler, texCoord + px * vec2(1, 0)).rgb + texture(LowSampler, texCoord - px * vec2(1, 0)).rgb
          + texture(LowSampler, texCoord + px * vec2(0, 1)).rgb + texture(LowSampler, texCoord - px * vec2(0, 1)).rgb) * 2.0;
    low += texture(LowSampler, texCoord + px).rgb + texture(LowSampler, texCoord - px).rgb
         + texture(LowSampler, texCoord + px * vec2(1, -1)).rgb + texture(LowSampler, texCoord + px * vec2(-1, 1)).rgb;
    fragColor = vec4(texture(InSampler, texCoord).rgb + low / 16.0, 1.0);
}
