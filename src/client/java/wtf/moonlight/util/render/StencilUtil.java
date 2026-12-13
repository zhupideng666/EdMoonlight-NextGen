package wtf.moonlight.util.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import wtf.moonlight.util.render.engine.Draw2D;

public class StencilUtil {
   private static boolean maskActive;

   public static void readStencilBuffer() {
      readStencilBuffer(1);
   }

   public static void uninitStencilBuffer() {
      endMask();
   }

  /**
  * 1.8 glStencilFunc(EQUAL, ref): the shapes drawn since {@link #initStencilToWrite} (captured by Draw2D, not shown)
  * become a rounded clip — one shape gives its own rounded rect, several give their union rectangle.
  */
   public static void readStencilBuffer(int ref) {
      float[] mask = Draw2D.endMaskCapture();
      if (mask == null) {
         return;
      }
      if (maskActive) {
         Draw2D.popClip();
      }
      Draw2D.pushClipScreenRounded(mask[0], mask[1], mask[2] - mask[0], mask[3] - mask[1], mask[4]);
      maskActive = true;
   }

   public static void erase(boolean invert) {
  // 遮罩由 Draw2D 的抗锯齿裁剪实现，不需要模板函数。
   }

   public static void checkSetupFBO(RenderTarget framebuffer) {
  // RenderTarget 的深度纹理由其构造参数管理，无模板附件可设置。
   }

  /** 1.8: following shapes write the stencil mask only; here Draw2D records their bounds instead of drawing them. */
   public static void initStencilToWrite() {
      Draw2D.beginMaskCapture();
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
      Draw2D.endMaskCapture();
      if (maskActive) {
         Draw2D.popClip();
         maskActive = false;
      }
   }
}
