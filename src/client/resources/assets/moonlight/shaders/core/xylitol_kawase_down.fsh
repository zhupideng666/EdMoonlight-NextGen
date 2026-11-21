#version 330

uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

// EdMoonlight: ported from 1.8 ShaderUtil "kawaseDownBloom"
#define offset P[0].xy
#define halfpixel P[0].zw

void main() {
    vec2 uv = texCoord;
    vec4 sum = texture(InSampler, texCoord);
    sum.rgb *= sum.a;
    sum *= 4.0;
    vec4 smp1 = texture(InSampler, uv - halfpixel.xy * offset);
    smp1.rgb *= smp1.a;
    sum += smp1;
    vec4 smp2 = texture(InSampler, uv + halfpixel.xy * offset);
    smp2.rgb *= smp2.a;
    sum += smp2;
    vec4 smp3 = texture(InSampler, uv + vec2(halfpixel.x, -halfpixel.y) * offset);
    smp3.rgb *= smp3.a;
    sum += smp3;
    vec4 smp4 = texture(InSampler, uv - vec2(halfpixel.x, -halfpixel.y) * offset);
    smp4.rgb *= smp4.a;
    sum += smp4;
    vec4 result = sum / 8.0;
    vec3 unpremultiplied = result.a > 0.00001 ? result.rgb / result.a : vec3(0.0);
    fragColor = vec4(unpremultiplied, result.a);
}
