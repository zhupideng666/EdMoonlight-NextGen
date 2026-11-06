#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec2 LocalPos;
in vec4 ShapeA;
in vec4 ShapeB;
in vec4 Clip;
in vec4 Extra;

out vec4 vertexColor;
out vec2 texCoord;
out vec2 localPos;
out vec2 guiPos;
flat out vec4 shapeA;
flat out vec4 shapeB;
flat out vec4 clipRect;
flat out vec4 extra;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    texCoord = UV0;
    localPos = LocalPos;
    guiPos = Position.xy;
    shapeA = ShapeA;
    shapeB = ShapeB;
    clipRect = Clip;
    extra = Extra;
}
