#version 330

// EdMoonlight GlowESP outline pass (1.8 ShaderUtil "outline"): alpha of the silhouettes summed along `direction`,
// written only outside them.
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define texelSize P[0].xy
#define direction P[0].zw
#define radius P[1].x
#define color P[1].yzw

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 offset = direction * texelSize;
    float centerAlpha = texture(InSampler, texCoord).a;
    float innerAlpha = centerAlpha;
    for (float r = 1.0; r <= radius; r++) {
        innerAlpha += texture(InSampler, texCoord + offset * r).a + texture(InSampler, texCoord - offset * r).a;
    }
    fragColor = vec4(color, innerAlpha) * step(0.0, -centerAlpha);
}
