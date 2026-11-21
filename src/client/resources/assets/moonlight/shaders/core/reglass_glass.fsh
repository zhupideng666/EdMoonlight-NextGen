#version 330

// Liquid glass composite, ported from ReGlass liquid_glass_gui.fsh (MIT, ReStudio By RedxAx).
// ReGlass uses analytic rounded-rect SDFs; here the shape comes from the blur mask and the
// distance from reglass_distance_h/v. All ReGlass pixel constants are in "ReGlass px" = pxScale framebuffer px.
uniform sampler2D MaskSampler;
uniform sampler2D FieldSampler;
uniform sampler2D BlurSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

// P[0] = resolution.xy, fieldTexel.xy   P[1] = range, fieldScale, pxScale, refThickness
// P[2] = refFactor, refDispersion, refStrength, fresnelRange   P[3] = fresnelHardness, fresnelFactor, glareRange, glareHardness
// P[4] = glareFactor, glareDir.xy, 0   P[5] = tint
#define resolution P[0].xy
#define fieldTexel P[0].zw
#define range P[1].x
#define fieldScale P[1].y
#define pxScale P[1].z
#define refThickness P[1].w
#define refFactor P[2].x
#define refDispersion P[2].y
#define refStrength P[2].z
#define fresnelRange P[2].w
#define fresnelHardness P[3].x
#define fresnelFactor P[3].y
#define glareRange P[3].z
#define glareHardness P[3].w
#define glareFactor P[4].x
#define glareDir P[4].yz
#define tint P[5]

float dist(vec2 uv) {
    return texture(FieldSampler, uv).r * range;
}

void main() {
    vec2 uv = texCoord;
    // mask alpha = anti-aliased coverage (Draw2D already boosts faint mask shapes), so the glass edge stays smooth
    float cover = texture(MaskSampler, uv).a;
    if (cover <= 0.001) discard;

    float dField = dist(uv);
    // inward gradient of the distance field (unit length near edges, ~0 deep inside the clamp plateau)
    vec2 g = vec2(
        dist(uv + vec2(fieldTexel.x, 0.0)) - dist(uv - vec2(fieldTexel.x, 0.0)),
        dist(uv + vec2(0.0, fieldTexel.y)) - dist(uv - vec2(0.0, fieldTexel.y))
    ) * 0.5;
    float nlen = clamp(length(g), 0.0, 1.0);
    vec2 inward = nlen > 1e-4 ? normalize(g) : vec2(0.0);
    vec2 normal = -inward;

    // inside distance in ReGlass px (= -merged * inSize.y in the original)
    float nmerged = dField * fieldScale / pxScale;
    float merged = -nmerged;

    float xR = 1.0 - nmerged / max(refThickness, 1e-6);
    float thetaI = asin(pow(clamp(xR, 0.0, 1.0), 2.0));
    float thetaT = asin((1.0 / max(refFactor, 1e-6)) * sin(thetaI));
    float edgeFactor = -tan(thetaT - thetaI);
    if (nmerged >= refThickness) edgeFactor = 0.0;

    // original: refrOffset = -normal * edgeFactor * 0.08 (uv-height units)
    vec2 refrOffset = inward * edgeFactor * 0.08 * refStrength * resolution.y / resolution;

    vec4 blurredPx = texture(BlurSampler, uv + refrOffset);
    vec3 disp;
    disp.r = texture(BlurSampler, uv + refrOffset * (1.0 - (0.985 - 1.0) * refDispersion)).r;
    disp.g = blurredPx.g;
    disp.b = texture(BlurSampler, uv + refrOffset * (1.0 - (1.015 - 1.0) * refDispersion)).b;

    vec3 outColor = mix(disp, tint.rgb, tint.a * 0.8);

    float fres = clamp(pow(max(1.0 + merged / 1500.0 * pow(500.0 / max(fresnelRange, 1e-6), 2.0) + fresnelHardness / 100.0, 0.0), 5.0), 0.0, 1.0);
    vec3 fresTint = mix(vec3(1.0), tint.rgb, tint.a * 0.5);
    outColor = mix(outColor, fresTint, fres * fresnelFactor / 100.0 * 0.7 * nlen);

    float glareGeo = clamp(pow(max(1.0 + merged / 1500.0 * pow(500.0 / max(glareRange, 1e-6), 2.0) + glareHardness / 100.0, 0.0), 5.0), 0.0, 1.0);
    vec3 glareMix = mix(blurredPx.rgb, tint.rgb, tint.a * 0.5);
    outColor = mix(outColor, glareMix, 0.25 * glareGeo * nlen);

    // directional rim glare (ReGlass glare angle / opposite factor)
    float facing = dot(normal, glareDir);
    float spec = max(facing, 0.0) + 0.8 * max(-facing, 0.0) * 0.5;
    vec3 lightTint = mix(vec3(1.0), tint.rgb, tint.a * 0.15);
    outColor = mix(outColor, lightTint, clamp(glareGeo * nlen * spec * glareFactor / 100.0 * 0.35, 0.0, 0.5));

    fragColor = vec4(outColor, cover);
}
