package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.lwjgl.system.MemoryUtil;

/**
 * Vertex layout of the client's 2D shape pipelines (see assets/moonlight/shaders/core/shape.vsh).
 * On 26.2 vertex attributes are named {@link GpuFormat} slots; BufferBuilder only knows the vanilla
 * names, so the shape attributes are written straight into the current vertex ({@link #put}).
 */
public final class MoonFormats {
    public static final VertexFormat SHAPE = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("LocalPos", GpuFormat.RG32_FLOAT)
            .addAttribute("ShapeA", GpuFormat.RGBA32_FLOAT)
            .addAttribute("ShapeB", GpuFormat.RGBA32_FLOAT)
            .addAttribute("Clip", GpuFormat.RGBA32_FLOAT)
            .addAttribute("Extra", GpuFormat.RGBA32_FLOAT)
            .build();

    public static final VertexFormatElement LOCAL_POS = SHAPE.getElement("LocalPos");
    public static final VertexFormatElement SHAPE_A = SHAPE.getElement("ShapeA");
    public static final VertexFormatElement SHAPE_B = SHAPE.getElement("ShapeB");
    public static final VertexFormatElement CLIP = SHAPE.getElement("Clip");
    public static final VertexFormatElement EXTRA = SHAPE.getElement("Extra");

    private MoonFormats() {
    }

    /** Writes up to 4 floats of {@code element} into the vertex the builder is currently filling. */
    public static void put(BufferBuilder buffer, VertexFormatElement element, float a, float b, float c, float d) {
        long pointer = buffer.vertexPointer;
        if (pointer == -1L) {
            throw new IllegalStateException("Not building a vertex");
        }
        long at = pointer + element.offset();
        int count = element.format().componentCount();
        MemoryUtil.memPutFloat(at, a);
        if (count > 1) MemoryUtil.memPutFloat(at + 4L, b);
        if (count > 2) MemoryUtil.memPutFloat(at + 8L, c);
        if (count > 3) MemoryUtil.memPutFloat(at + 12L, d);
    }
}
