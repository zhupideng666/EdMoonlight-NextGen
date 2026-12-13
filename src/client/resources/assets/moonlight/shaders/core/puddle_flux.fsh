#version 330

// EdMoonlight NeonPuddles: virtual pipe step 1. Outflow of each cell towards its 4 neighbours (L, R, B, T) is
// accelerated by the difference of the free surface (terrain + water) and scaled so a cell never sends out more
// water than it holds. Water runs down slopes and steps, collects in hollows and pours off ledges onto the block
// below. Walking players push water away from their feet and drag a bow wave along.
// Every cell sits that cell's settled puddle depth (water state w) lower than its block top: puddles are small
// hollows, so a full puddle is level with the dry ground around it and does not run out over flat ground.
#moj_import <moonlight:puddle_noise.glsl>
#moj_import <moonlight:puddle_common.glsl>

uniform sampler2D WaterSampler;
uniform sampler2D SurgeSampler;
uniform sampler2D TerrainSampler;

out vec4 fragColor;

float pipe(float f, float hc, ivec2 n) {
    vec2 t = terrain(TerrainSampler, n);
    if (t.y < 0.5) return 0.0;
    vec4 wn = texelFetch(WaterSampler, n, 0);
    float hn = t.x - wn.w + wn.x;
    return max(0.0, f * Damping + Dt * Gravity * (hc - hn));
}

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    vec2 t = terrain(TerrainSampler, c);
    vec4 wc = texelFetch(WaterSampler, c, 0);
    float d = wc.x;
    if (t.y < 0.5 || d <= 0.0) {
        fragColor = vec4(0.0);
        return;
    }
    float hc = t.x - wc.w + d;
    // cohesion: a film thinner than a few millimetres does not run (puddles keep their edges instead of
    // spreading into an invisible sheet); deeper water flows freely
    float film = smoothstep(0.01, 0.025, d);
    vec4 f = texelFetch(SurgeSampler, c, 0);
    f.x = pipe(f.x, hc, c + ivec2(-1, 0));
    f.y = pipe(f.y, hc, c + ivec2(1, 0));
    f.z = pipe(f.z, hc, c + ivec2(0, -1));
    f.w = pipe(f.w, hc, c + ivec2(0, 1));

    // feet: push the water out of the way, more ahead of the walking direction
    vec2 pc = vec2(c) + 0.5;
    float rad = float(CELLS) * 0.75;
    for (int i = 0; i < 8; i++) {
        if (i >= PlayerCount) break;
        vec4 pl = P[4 + i];
        vec2 q = pc - pl.xy;
        float r = length(q);
        float speed = length(pl.zw);
        if (r > rad * 1.6 || speed < 0.05) continue;
        vec2 dir = normalize(q + pl.zw * 0.12 + vec2(1e-4));
        float k = Splash * min(speed, 40.0) * 0.06 * (1.0 - smoothstep(rad * 0.4, rad * 1.6, r));
        f += k * vec4(max(0.0, -dir.x), max(0.0, dir.x), max(0.0, -dir.y), max(0.0, dir.y));
    }

    f *= film;
    float out_ = (f.x + f.y + f.z + f.w) * Dt;
    if (out_ > d) f *= d / out_;
    fragColor = f;
}
