#version 330

// EdMoonlight Ambience: bloom downsample (box of 4 bilinear taps = 16 texels).
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    vec3 c = texture(InSampler, texCoord + px * vec2(-1, -1)).rgb + texture(InSampler, texCoord + px * vec2(1, -1)).rgb
           + texture(InSampler, texCoord + px * vec2(-1, 1)).rgb + texture(InSampler, texCoord + px * vec2(1, 1)).rgb;
    fragColor = vec4(c * 0.25, 1.0);
}
