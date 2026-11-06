#version 330

// EdMoonlight MotionBlur: 1.8 shaders/post/motion_blur.json (phosphor pass): keep the brighter of the
// current frame and the decayed previous frame.
uniform sampler2D InSampler;
uniform sampler2D PrevSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define Phosphor P[0].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 CurrTexel = texture(InSampler, texCoord);
    vec4 PrevTexel = texture(PrevSampler, texCoord);
    fragColor = vec4(max(PrevTexel.rgb * Phosphor, CurrTexel.rgb), 1.0);
}
