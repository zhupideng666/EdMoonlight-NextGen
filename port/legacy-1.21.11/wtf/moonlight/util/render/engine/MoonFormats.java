package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

/** Vertex layout of the client's 2D shape pipelines (see assets/moonlight/shaders/core/shape.vsh). */
public final class MoonFormats {
    public static final VertexFormatElement LOCAL_POS = register(VertexFormatElement.Type.FLOAT, 2);
    public static final VertexFormatElement SHAPE_A = register(VertexFormatElement.Type.FLOAT, 4);
    public static final VertexFormatElement SHAPE_B = register(VertexFormatElement.Type.FLOAT, 4);
    public static final VertexFormatElement CLIP = register(VertexFormatElement.Type.FLOAT, 4);
    public static final VertexFormatElement EXTRA = register(VertexFormatElement.Type.FLOAT, 4);

    public static final VertexFormat SHAPE = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("Color", VertexFormatElement.COLOR)
            .add("UV0", VertexFormatElement.UV0)
            .add("LocalPos", LOCAL_POS)
            .add("ShapeA", SHAPE_A)
            .add("ShapeB", SHAPE_B)
            .add("Clip", CLIP)
            .add("Extra", EXTRA)
            .build();

    private MoonFormats() {
    }

    /** Takes the highest free element id so we never collide with vanilla or other mods (which count up). */
    private static VertexFormatElement register(VertexFormatElement.Type type, int count) {
        for (int id = VertexFormatElement.MAX_COUNT - 1; id > 0; id--) {
            if (VertexFormatElement.byId(id) == null) {
                return VertexFormatElement.register(id, 0, type, VertexFormatElement.Usage.GENERIC, count);
            }
        }
        throw new IllegalStateException("No free vertex format element ids");
    }
}
