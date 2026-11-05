package wtf.moonlight.events.render;

import com.cubk.impl.Event;

public class Shader2DEvent implements Event {
   private Shader2DEvent.ShaderType shaderType;

   public Shader2DEvent(Shader2DEvent.ShaderType shaderType) {
      this.shaderType = shaderType;
   }

   public Shader2DEvent.ShaderType getShaderType() {
      return this.shaderType;
   }

   public void setShaderType(Shader2DEvent.ShaderType shaderType) {
      this.shaderType = shaderType;
   }

   public static enum ShaderType {
      BLUR,
      SHADOW,
      GLOW;
   }
}
