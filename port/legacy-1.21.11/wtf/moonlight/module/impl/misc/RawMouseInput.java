// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;



import org.lwjgl.glfw.GLFW;
import wtf.moonlight.util.input.Mouse;
// EdMoonlight-PORT: 1.8 import org.lwjglx.opengl.Display
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

@ModuleInfo(
   name = "RawMouseInput",
   category = Categor.Misc
)
public class RawMouseInput extends Module {
   @Override
   public void onEnable() {
      // EdMoonlight: 1.21 自带原始鼠标输入选项
      if (GLFW.glfwRawMouseMotionSupported()) {
         mc.options.rawMouseInput().set(true);
      }
   }

   @Override
   public void onDisable() {
      if (GLFW.glfwRawMouseMotionSupported()) {
         mc.options.rawMouseInput().set(false);
      }
   }
}
