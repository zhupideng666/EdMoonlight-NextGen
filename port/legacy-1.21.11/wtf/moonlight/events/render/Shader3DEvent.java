package wtf.moonlight.events.render;

import com.cubk.impl.Event;

public class Shader3DEvent implements Event {
   private Shader3DEvent.ShaderType shaderType;

   public Shader3DEvent(Shader3DEvent.ShaderType shaderType) {
      this.shaderType = shaderType;
   }

   public Shader3DEvent.ShaderType getShaderType() {
      return this.shaderType;
   }

   public void setShaderType(Shader3DEvent.ShaderType shaderType) {
      this.shaderType = shaderType;
   }

   public static enum ShaderType {
      BLUR,
      SHADOW,
      GLOW;
   }
}
