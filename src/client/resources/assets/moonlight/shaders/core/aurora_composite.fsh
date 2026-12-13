#version 330

// EdMoonlight Aurora: adds the (upsampled) curtain light from aurora.fsh to sky pixels (depth = 0) of the scene.
uniform sampler2D InSampler;
uniform sampler2D GlowSampler;
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 scene = texture(InSampler, texCoord).rgb;
    if (texture(DepthSampler, texCoord).r > 0.0) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    // emission adds to the sky; a soft shoulder keeps bright folds from clipping to white
    vec3 outc = scene + texture(GlowSampler, texCoord).rgb;
    outc = outc / (1.0 + max(outc - 1.0, 0.0));
    fragColor = vec4(outc, 1.0);
}
