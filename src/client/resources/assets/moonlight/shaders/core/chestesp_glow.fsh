#version 330

// EdMoonlight ChestESP: composite the blurred silhouettes onto the scene, only outside the chests (like GlowESP).
uniform sampler2D InSampler;
uniform sampler2D MaskSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define exposure P[1].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 glow = texture(InSampler, texCoord);
    float inside = texture(MaskSampler, texCoord).a;
    float a = (1.0 - exp(-glow.a * exposure)) * (1.0 - inside);
    fragColor = vec4(glow.rgb, a);
}
