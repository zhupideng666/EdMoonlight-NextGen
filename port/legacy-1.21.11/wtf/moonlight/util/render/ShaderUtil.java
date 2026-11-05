package wtf.moonlight.util.render;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.engine.Draw2D;

/** 旧 GLSL 程序的兼容门面；模糊、阴影和发光由 Draw2D pass 与 BlurEngine 完成。 */
public class ShaderUtil {
   // EdMoonlight-TODO: 旧版任意自定义 GLSL（mainmenu、cape、chams、outline 等）没有逐着色器的 1.21 等价实现。
   private final Draw2D.Pass pass;

   public ShaderUtil(String fragmentShaderLoc, String vertexShaderLoc) {
      this.pass = switch (fragmentShaderLoc) {
         case "gaussianBlur", "kawaseUp", "kawaseDown", "kawaseUpBloom", "kawaseDownBloom" -> Draw2D.Pass.BLUR;
         case "shadow" -> Draw2D.Pass.SHADOW;
         case "glow", "outline" -> Draw2D.Pass.GLOW;
         default -> Draw2D.Pass.NORMAL;
      };
   }

   public ShaderUtil(String fragmentShaderLoc) {
      this(fragmentShaderLoc, "moonlight/shader/vertex.vsh");
   }

   public void init() {
      Draw2D.setPass(this.pass, 8.0F);
   }

   public void unload() {
      Draw2D.setPass(Draw2D.Pass.NORMAL, 8.0F);
   }

   public int getUniform(String name) {
      return -1;
   }

   public int getProgramID() {
      return 0;
   }

   public void setUniformf(String name, float v0) {
   }

   public void setUniformf(String name, float v0, float v1) {
   }

   public void setUniformf(String name, float v0, float v1, float v2) {
   }

   public void setUniformf(String name, float v0, float v1, float v2, float v3) {
   }

   public void setUniformi(String name, int v0) {
   }

   public void setUniformi(String name, int v0, int v1) {
   }

   public void setUniformf(String name, float... args) {
   }

   public void setUniformi(String name, int... args) {
   }

   public static void drawQuads(float x, float y, float width, float height) {
      Draw2D.rect(x, y, width, height, -1);
   }

   public static void drawQuads() {
      Minecraft mc = Minecraft.getInstance();
      drawQuads((float)mc.getWindow().getWidth() / mc.getWindow().getGuiScale(),
         (float)mc.getWindow().getHeight() / mc.getWindow().getGuiScale());
   }

   public static void drawQuads(float width, float height) {
      drawQuads(0.0F, 0.0F, width, height);
   }

   public static void drawFixedQuads() {
      drawQuads();
   }

   public static String readInputStream(InputStream inputStream) {
      StringBuilder stringBuilder = new StringBuilder();
      try (BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(inputStream))) {
         String line;
         while ((line = bufferedReader.readLine()) != null) {
            stringBuilder.append(line).append('\n');
         }
      } catch (IOException var4) {
         var4.printStackTrace();
      }
      return stringBuilder.toString();
   }
}
