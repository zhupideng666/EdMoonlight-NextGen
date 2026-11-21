#version 330

uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

// EdMoonlight: ported from 1.8 moonlight/shader/xylitol/kawaseUpGlow.frag (check = 0 in every use)
#define offset P[0].xy
#define halfpixel P[0].zw
#define lastPass P[1].x
#define exposure P[1].y

void main() {
    vec2 uv = texCoord;
    vec4 sum = texture(InSampler, uv + vec2(-halfpixel.x * 2.0, 0.0) * offset);
    sum.rgb *= sum.a;
    vec4 smpl1 = texture(InSampler, uv + vec2(-halfpixel.x, halfpixel.y) * offset);
    smpl1.rgb *= smpl1.a;
    sum += smpl1 * 2.0;
    vec4 smp2 = texture(InSampler, uv + vec2(0.0, halfpixel.y * 2.0) * offset);
    smp2.rgb *= smp2.a;
    sum += smp2;
    vec4 smp3 = texture(InSampler, uv + vec2(halfpixel.x, halfpixel.y) * offset);
    smp3.rgb *= smp3.a;
    sum += smp3 * 2.0;
    vec4 smp4 = texture(InSampler, uv + vec2(halfpixel.x * 2.0, 0.0) * offset);
    smp4.rgb *= smp4.a;
    sum += smp4;
    vec4 smp5 = texture(InSampler, uv + vec2(halfpixel.x, -halfpixel.y) * offset);
    smp5.rgb *= smp5.a;
    sum += smp5 * 2.0;
    vec4 smp6 = texture(InSampler, uv + vec2(0.0, -halfpixel.y * 2.0) * offset);
    smp6.rgb *= smp6.a;
    sum += smp6;
    vec4 smp7 = texture(InSampler, uv + vec2(-halfpixel.x, -halfpixel.y) * offset);
    smp7.rgb *= smp7.a;
    sum += smp7 * 2.0;
    vec4 result = sum / 12.0;
    vec3 unpremultiplied = result.a > 0.00001 ? result.rgb / result.a : vec3(0.0);
    fragColor = vec4(unpremultiplied, mix(result.a, 1.0 - exp(-result.a * exposure), step(0.5, lastPass)));
}
