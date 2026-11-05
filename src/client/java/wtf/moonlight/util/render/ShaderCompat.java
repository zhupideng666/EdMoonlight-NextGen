package wtf.moonlight.util.render;

/**
 * 光影下的 3D 模块渲染兼容。
 * 1.21 使用 RenderPipeline 和世界渲染目标，不再需要 OptiFine 固定管线的 composite/depthtex0 修复。
 */
public final class ShaderCompat {
   private ShaderCompat() {
   }

   /** 在光影合成完成后执行 3D 模块渲染；调用方须保证 composite final 已经画到主帧缓冲。 */
   public static void renderAfterComposite(Runnable render) {
      render.run();
   }
}
