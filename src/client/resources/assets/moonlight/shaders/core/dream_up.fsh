#version 330

// EdMoonlight Dreamcore bloom: tent-filtered upsample of the smaller level, mixed with this level.
// Weighted average (not a sum) so the RGBA8 chain never clips.
uniform sampler2D InSampler;    // this level (downsample result)
uniform sampler2D LowSampler;   // smaller level (already upsampled)
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define LowWeight P[0].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 t = 1.0 / vec2(textureSize(LowSampler, 0));
    vec3 u = texture(LowSampler, texCoord).rgb * 4.0;
    u += (texture(LowSampler, texCoord + t * vec2(-1, 0)).rgb + texture(LowSampler, texCoord + t * vec2(1, 0)).rgb
        + texture(LowSampler, texCoord + t * vec2(0, -1)).rgb + texture(LowSampler, texCoord + t * vec2(0, 1)).rgb) * 2.0;
    u += texture(LowSampler, texCoord + t * vec2(-1, -1)).rgb + texture(LowSampler, texCoord + t * vec2(1, -1)).rgb
        + texture(LowSampler, texCoord + t * vec2(-1, 1)).rgb + texture(LowSampler, texCoord + t * vec2(1, 1)).rgb;
    u /= 16.0;
    vec3 cur = texture(InSampler, texCoord).rgb;
    fragColor = vec4(mix(cur, u, LowWeight), 1.0);
}
