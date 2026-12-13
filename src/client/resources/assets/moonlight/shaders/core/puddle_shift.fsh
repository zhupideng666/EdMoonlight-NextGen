#version 330

// EdMoonlight NeonPuddles: moves the simulation state when the grid origin moves (Shift = cells), and seeds
// cells that enter the grid (or the whole grid on the first frame) with their settled puddle depth, so they match
// the procedural puddles that were drawn there a moment ago. ShiftIsWater = 1 for the water state, 0 for the fluxes.
#moj_import <moonlight:puddle_noise.glsl>
#moj_import <moonlight:puddle_common.glsl>

uniform sampler2D InSampler;
uniform sampler2D TerrainSampler;

out vec4 fragColor;

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    ivec2 s = c + ivec2(Shift);
    if (inGrid(s)) {
        fragColor = texelFetch(InSampler, s, 0);
        return;
    }
    if (ShiftIsWater < 0.5) {
        fragColor = vec4(0.0);
        return;
    }
    float target = puddleTarget(TerrainSampler, c);
    fragColor = vec4(target, 0.0, 0.0, target);
}
