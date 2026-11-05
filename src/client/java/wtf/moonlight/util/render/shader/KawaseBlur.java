package wtf.moonlight.util.render.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.engine.BlurEngine;
import wtf.moonlight.util.render.engine.Draw2D;

public class KawaseBlur {
   /** PostProcessing 的 Full Res Shaders：BlurEngine 自行选择分辨率链。 */
   public static boolean fullRes;

   public static void startBlur() {
      Draw2D.setPass(Draw2D.Pass.BLUR, 8.0F);
   }

   public static void endBlur(float radius, float compression) {
      BlurEngine.setStrength(strength(radius));
      Draw2D.setPass(Draw2D.Pass.NORMAL, 8.0F);
   }

   public static void renderBlur(float radius) {
      Minecraft mc = Minecraft.getInstance();
      BlurEngine.setStrength(strength(radius));
      Draw2D.blur(0.0F, 0.0F, (float)mc.getWindow().getWidth() / mc.getWindow().getGuiScale(),
         (float)mc.getWindow().getHeight() / mc.getWindow().getGuiScale(), 0.0F, 1.0F);
   }

   public static void update(RenderTarget framebuffer) {
      Minecraft mc = Minecraft.getInstance();
      if (framebuffer.width != mc.getWindow().getWidth() || framebuffer.height != mc.getWindow().getHeight()) {
         framebuffer.resize(mc.getWindow().getWidth(), mc.getWindow().getHeight());
      }
   }

   private static int strength(float radius) {
      return Math.max(1, Math.min(5, Math.round(radius / 8.0F)));
   }
}
