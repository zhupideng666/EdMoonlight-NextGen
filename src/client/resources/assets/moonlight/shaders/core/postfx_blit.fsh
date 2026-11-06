#version 330

uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

// EdMoonlight: plain textured full-screen quad (1.8 ShaderUtil.drawQuads with no program bound); blending comes from the pipeline.
void main() {
    fragColor = texture(InSampler, texCoord);
}
