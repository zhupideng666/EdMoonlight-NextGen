#version 330

// EdMoonlight Ambience: multiplies the blurred AO into the scene (before puddles / mist / fog, so those stay on top).
// P[0].x = strength.
uniform sampler2D InSampler;
uniform sampler2D AoSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 c = texture(InSampler, texCoord).rgb;
    float ao = texture(AoSampler, texCoord).r;
    // a soft curve: light contact shadows stay subtle, deep corners get properly dark
    float k = mix(1.0, ao * ao * (3.0 - 2.0 * ao), P[0].x);
    fragColor = vec4(c * k, 1.0);
}
