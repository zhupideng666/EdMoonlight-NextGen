package wtf.moonlight.util.render.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import wtf.moonlight.util.render.ShaderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

public class KawaseBloom {
   public static ShaderUtil bloomShader = new ShaderUtil("shadow");
   public static RenderTarget bloomFramebuffer;
   public static float prevRadius;

   public static void renderBloom(int sourceTexture, int radius, int offset) {
      // EdMoonlight-TODO: 1.21 不能用裸 GL 纹理 id 对旧离屏 HUD 帧缓冲执行 Bloom；请改用 Draw2D 的 SHADOW/GLOW pass。
   }

   public static void setupUniforms(int radius, int directionX, int directionY) {
      prevRadius = radius;
      Draw2D.setPass(Draw2D.Pass.SHADOW, radius);
   }
}
