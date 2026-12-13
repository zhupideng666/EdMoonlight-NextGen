#version 330

// EdMoonlight NeonPuddles: virtual pipe step 2. Depth += inflow - outflow; velocity from the pipe fluxes
// (cells per second, used for flow-mapped surface detail). Every cell has a settled depth (the same puddle field
// the procedural puddles further out use, scaled by the wetness): below it the cell slowly fills back up (water
// pushed away by feet returns, puddles form when the rain starts), above it the extra water drains away once it
// stops raining. Rain may raise puddles a little above their settled depth; thin films away from puddles dry off.
// w = the settled depth itself: puddle_surge treats it as a hollow in the ground of that depth, so a puddle at its
// settled depth has a level surface with the dry ground around it and stays put instead of running out into a sheet.
#moj_import <moonlight:puddle_noise.glsl>
#moj_import <moonlight:puddle_common.glsl>

uniform sampler2D WaterSampler;
uniform sampler2D SurgeSampler;
uniform sampler2D TerrainSampler;

out vec4 fragColor;

vec4 surge(ivec2 c) {
    return inGrid(c) ? texelFetch(SurgeSampler, c, 0) : vec4(0.0);
}

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    vec2 t = terrain(TerrainSampler, c);
    if (t.y < 0.5) {
        fragColor = vec4(0.0);
        return;
    }
    vec4 w = texelFetch(WaterSampler, c, 0);
    vec4 f = surge(c);
    vec4 fl = surge(c + ivec2(-1, 0)), fr = surge(c + ivec2(1, 0)), fb = surge(c + ivec2(0, -1)), ft = surge(c + ivec2(0, 1));
    float inflow = fl.y + fr.x + fb.w + ft.z;
    float outflow = f.x + f.y + f.z + f.w;
    float d0 = w.x;
    float d = max(0.0, d0 + Dt * (inflow - outflow));
    float avg = max(0.03, (d0 + d) * 0.5);
    vec2 vel = vec2(fl.y - f.x + f.y - fr.x, fb.w - f.z + f.w - ft.z) * 0.5 / avg;

    // springs: a few blocks per area well up, pulsing slowly (off for rain puddles)
    ivec2 block = ivec2(floor(GridOrigin)) + c / CELLS;
    ivec2 sub = c - (c / CELLS) * CELLS;
    float hs = hash2(block * 7 + ivec2(13, 29));
    if (SpringChance > 0.0 && hs < SpringChance && sub.x > 0 && sub.y > 0 && sub.x < CELLS - 1 && sub.y < CELLS - 1) {
        float pulse = 0.55 + 0.45 * sin(Time * (0.5 + hs * 3.0) + hs * 40.0);
        d += Dt * SpringRate * pulse;
    }

    float target = puddleTarget(TerrainSampler, c);
    d += Dt * RainRate;
    if (d < target) {
        d = min(target, d + Dt * Refill);
    } else {
        // extra water (rain, water pushed here by feet, a puddle that shrinks while the ground dries) drains away;
        // in the rain more slowly, about as fast as the rain adds water, so puddles grow a little but not without end
        float excess = d - target;
        d -= min(excess, Dt * Evaporation * 2.0 * (1.0 - 0.7 * Rain));
        // thin films away from any puddle dry off even in the rain, so puddles keep their edges
        if (target < 0.002 && d < 0.02) d = max(0.0, d - Dt * Evaporation);
    }
    // traces of water away from puddles vanish; a puddle that is filling up (a fraction of a millimetre per step)
    // must not be cut back to zero, or it never starts
    if (d < 0.0015 && target < 0.0015) d = 0.0;
    d = min(d, min(target + RainHeadroom, 0.45));

    fragColor = vec4(d, vel, target);
}
