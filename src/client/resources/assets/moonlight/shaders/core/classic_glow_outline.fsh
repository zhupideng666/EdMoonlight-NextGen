#version 330

uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

// EdMoonlight: ported from 1.8 moonlight/shader/classic/outline.frag
#define texelSize P[0].xy
#define direction P[0].zw
#define radius P[1].x

void main() {
    vec2 offset = direction * texelSize;
    vec4 center = texture(InSampler, texCoord);
    center.rgb *= center.a;
    if (center.a > 0.0) discard;
    for (float r = 1.0; r <= radius; r++) {
        vec4 alphaCurrent1 = texture(InSampler, texCoord + offset * r);
        vec4 alphaCurrent2 = texture(InSampler, texCoord - offset * r);
        alphaCurrent1.rgb *= alphaCurrent1.a;
        alphaCurrent2.rgb *= alphaCurrent2.a;
        center += alphaCurrent1 + alphaCurrent2;
    }

    // Transparent pixels have no premultiplied colour.  Avoid 0/0 here:
    // Vulkan propagates the resulting NaN through the blend pass and can make
    // the whole GlowESP composite disappear or corrupt the frame.
    vec3 unpremultiplied = center.a > 0.00001 ? center.rgb / center.a : vec3(0.0);
    fragColor = vec4(unpremultiplied, center.a);
}
