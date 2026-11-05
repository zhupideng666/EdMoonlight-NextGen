package wtf.moonlight.util.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import wtf.moonlight.util.render.engine.Draw2D;

public class StencilUtil {
   private static boolean maskActive;

   public static void readStencilBuffer() {
      // 旧模板流程需改用 beginMask/endMask；1.21 没有可写的 GUI 模板缓冲。
   }

   public static void uninitStencilBuffer() {
      endMask();
   }

   public static void readStencilBuffer(int ref) {
      // 旧模板流程需改用 beginMask/endMask；1.21 没有可写的 GUI 模板缓冲。
   }

   public static void erase(boolean invert) {
      // 遮罩由 Draw2D 的抗锯齿裁剪实现，不需要模板函数。
   }

   public static void checkSetupFBO(RenderTarget framebuffer) {
      // RenderTarget 的深度纹理由其构造参数管理，无模板附件可设置。
   }

   public static void initStencilToWrite() {
      // 旧调用方必须改为 beginMask(x, y, width, height, radius)，再画内容并调用 endMask。
   }

   public static void beginMask(float x, float y, float width, float height, float radius) {
      if (maskActive) {
         Draw2D.popClip();
      }
      Draw2D.pushClip(x, y, width, height, radius);
      maskActive = true;
   }

   public static void beginMask(double x, double y, double width, double height, double radius) {
      beginMask((float)x, (float)y, (float)width, (float)height, (float)radius);
   }

   public static void endMask() {
      if (maskActive) {
         Draw2D.popClip();
         maskActive = false;
      }
   }
}
