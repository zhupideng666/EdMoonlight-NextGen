#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <moonlight:shape_common.glsl>

in vec4 vertexColor;
in vec2 texCoord;
in vec2 localPos;
in vec2 guiPos;
flat in vec4 shapeA;
flat in vec4 shapeB;
flat in vec4 clipRect;
flat in vec4 extra;

out vec4 fragColor;

void main() {
    float alpha = shapeAlpha(localPos, shapeA, shapeB) * clipAlpha(guiPos, clipRect, extra.x);
    vec4 color = vec4(vertexColor.rgb, vertexColor.a * alpha) * ColorModulator;
    if (color.a <= 0.0) {
        discard;
    }
    fragColor = color;
}
