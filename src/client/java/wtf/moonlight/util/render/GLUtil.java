package wtf.moonlight.util.render;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.engine.Projection;

public class GLUtil {
   private static final Minecraft MC = Minecraft.getInstance();

   public static int getMouseX() {
      return (int)(MC.mouseHandler.xpos() * getScreenWidth() / MC.getWindow().getWidth());
   }

   public static int getMouseY() {
      return (int)(MC.mouseHandler.ypos() * getScreenHeight() / MC.getWindow().getHeight());
   }

   public static int getScreenWidth() {
      return MC.getWindow().getWidth() / getScaleFactor();
   }

   public static int getScreenHeight() {
      return MC.getWindow().getHeight() / getScaleFactor();
   }

   public static int getScaleFactor() {
      return MC.getWindow().getGuiScale();
   }

   public static void enableDepth() {
  // 1.21 的深度状态由 RenderPipeline 管理。
   }

   public static void enableBlending() {
  // 1.21 的混合状态由 RenderPipeline 管理。
   }

   public static void color(int color) {
      RenderUtil.color(color);
   }

   public static void disableDepth() {
  // 1.21 的深度状态由 RenderPipeline 管理。
   }

   public static void setupRendering(int mode, Runnable runnable) {
      runnable.run();
   }

   public static void startBlend() {
  // 1.21 的混合状态由 RenderPipeline 管理。
   }

   public static void endBlend() {
  // 1.21 的混合状态由 RenderPipeline 管理。
   }

   public static void setup2DRendering(Runnable f) {
      f.run();
   }

   public static void setup2DRendering(boolean blend) {
  // Draw2D 自动使用正确的混合与贴图管线。
   }

   public static void end2DRendering() {
  // Draw2D 自动使用正确的混合与贴图管线。
   }

  /**
  * 批量投影：调用方在循环前调用一次，循环内 project2D 复用这一次读到的矩阵，
  * 免得每个点 3 次同步 glGet（NameTags/ESP2D 每人 8 个角）。循环里矩阵不能变；结束后必须 {@link #endProjectionBatch()}。
  */
   public static void beginProjectionBatch() {
  // Projection 已保存整帧共用的矩阵，无需逐调用读取。
   }

   public static void endProjectionBatch() {
  // Projection 已保存整帧共用的矩阵，无需逐调用读取。
   }

  /** 1.8 gluProject with the camera matrices: (x, y, z) relative to the camera, result in GUI coordinates. */
   public static float[] project2D(float x, float y, float z, int scaleFactor) {
      return Projection.project2DRelative(x, y, z);
   }

   public static void render(int mode, Runnable render) {
      render.run();
   }
}
