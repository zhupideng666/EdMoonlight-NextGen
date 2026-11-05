package wtf.moonlight.util.render;

/**
 * 渲染事件逐 handler 的 GL 状态看门狗。
 *
 * <p>1.21 不再暴露旧固定管线的矩阵、着色器与帧缓冲全局状态；新 RenderPipeline 会隔离这些状态，
 * 因此保留原 API，但不再读取或恢复裸 GL 状态。</p>
 */
public final class GLStateGuard {
   private GLStateGuard() {
   }

   public static final class State {
      int modelviewDepth;
      int projectionDepth;
      int textureDepth;
      int matrixMode;
      int program;
      int framebuffer;
      boolean depthMask;
      boolean stencilTest;
      boolean colorMask;
   }

   public static State capture() {
      return new State();
   }

   /**
    * @return 是否发现并修复了脏状态（事件总线据此临时切换成逐 handler 检查来定位肇事者）
    */
   public static boolean verify(String handlerName, State before) {
      return false;
   }
}
