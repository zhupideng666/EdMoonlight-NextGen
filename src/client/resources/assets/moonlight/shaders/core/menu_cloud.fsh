#version 330
// EdMoonlight: ported from legacy_shaders/menu_cloud.frag (1.8 GLSL 120). Uniforms travel as flat vertex attributes
// (Draw2D.customQuad params p0..p15 = shapeA, shapeB, clipRect, extra).
in vec4 vertexColor;
in vec2 texCoord;
in vec2 localPos;
in vec2 guiPos;
flat in vec4 shapeA;
flat in vec4 shapeB;
flat in vec4 clipRect;
flat in vec4 extra;
out vec4 fragColor;
#define res vec2(shapeA.x, shapeA.y)
#define time shapeA.z
#define scale shapeA.w
#define pan vec2(shapeB.x, shapeB.y)
#define moonC vec2(shapeB.z, shapeB.w)
#define moonR clipRect.x
#define moonLit clipRect.y
#define moonLight vec3(clipRect.z, clipRect.w, extra.x)
// 菜单云层：画在月亮之后、界面之前的一层半透明薄云，两层噪声以不同速度缓慢飘动，形状也在慢慢变化。
// 靠近月亮的云被月光照成银白色（越靠近被照亮的一侧越亮），远处的云是暗淡的蓝灰色。
// 云量上薄下厚，标题附近基本是晴空。坐标均为帧缓冲像素。

float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec2(17.1, 9.2);
        a *= 0.5;
    }
    return v;
}

void main() {
    vec2 frag = gl_FragCoord.xy;
    vec2 uv = frag / res;
    // 云比星星近，视差更大；在归一化的 GUI 像素上采样，避免高分辨率下云格变成方块。
    vec2 p = (frag + pan * 1.4) / max(scale, 1.0);
    p *= vec2(0.0022, 0.0044);
    vec2 drift = vec2(time * 0.0035, time * 0.0008);
    vec2 warp = vec2(
        fbm(p * 0.72 + drift + vec2(3.0, 1.0)),
        fbm(p * 0.72 - drift + vec2(8.0, 5.0))
    ) - 0.5;
    float n = fbm(p + warp * 0.38 + drift) * 0.76;
    n += fbm(p * 1.75 - warp * 0.18 - drift * 0.65 + 4.0) * 0.24;

    // smoothstep 的边界必须递增；反向边界会产生未定义结果并在部分驱动上形成分块。
    float lowerSky = 1.0 - smoothstep(0.18, 0.86, uv.y);
    float cover = mix(0.76, 0.61, lowerSky);
    float dens = smoothstep(cover, cover + 0.22, n);

    // 月光照在云上：离月亮越近越亮，偏向月亮被照亮的一侧
    vec2 rel = frag - moonC;
    float md = max(0.0, length(rel) - moonR * 0.6) / max(moonR, 1.0);
    vec2 dir = rel / max(length(rel), 0.001);
    float side = clamp(dot(dir, normalize(moonLight.xy + vec2(1e-4))) * length(moonLight.xy) + max(moonLight.z, 0.0), 0.0, 1.0);
    float lit = exp(-md * 0.9) * (0.3 + 0.7 * moonLit) * (0.35 + 0.65 * side);
    vec3 col = mix(vec3(0.16, 0.2, 0.34), vec3(0.72, 0.78, 0.92), clamp(lit * 1.3, 0.0, 1.0));
    // 云团内部略暗、边缘略亮（被月光勾出来的银边）
    float edge = 1.0 - smoothstep(0.0, 0.6, dens);
    col += vec3(0.25, 0.27, 0.32) * edge * lit;
    fragColor = vec4(col, dens * (0.12 + 0.12 * lit));
}
