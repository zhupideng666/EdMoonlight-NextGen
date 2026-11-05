// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.performance;



import com.cubk.EventTarget;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;
// EdMoonlight-PORT: 1.8 import org.lwjglx.opengl.Display
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * 窗口失焦或长时间无操作时降低帧率上限。
 *
 * <p>不改 gameSettings.limitFramerate（它会写进 options.txt，崩溃或强关后会一直停在降帧值）：
 * Minecraft.getLimitFramerate() 每帧调用 {@link #limit(int)}，降帧时只在返回值上取 min，恢复不需要还原任何设置。</p>
 */
@ModuleInfo(
   name = "FPSReducer",
   category = Categor.Performance
)
public class FPSReducer extends Module {
   /** getLimitFramerate 每帧调用，避免每帧查 ModuleManager。 */
   private static FPSReducer instance;

   private final SliderValue timeout = new SliderValue("Idle Timeout", 60.0F, 5.0F, 600.0F, 5.0F, this);
   private final SliderValue target = new SliderValue("Target FPS", 10.0F, 1.0F, 60.0F, 1.0F, this);
   private final BoolValue unfocused = new BoolValue("When Unfocused", true, this);
   private final BoolValue idle = new BoolValue("When Idle", true, this);

   private long lastInput = System.currentTimeMillis();
   private int lastMouseX = Integer.MIN_VALUE;
   private int lastMouseY = Integer.MIN_VALUE;
   private float lastYaw = Float.NaN;
   private float lastPitch = Float.NaN;
   private boolean reducing;

   public FPSReducer() {
      instance = this;
   }

   /** 由 Minecraft.getLimitFramerate 调用：返回本帧实际使用的帧率上限。 */
   public static int limit(int framerate) {
      FPSReducer m = instance;
      if (m == null || !m.isEnabled() || !m.reducing) {
         return framerate;
      }

      return Math.min(framerate, Math.round(m.target.getValue()));
   }

   @Override
   public void onEnable() {
      this.lastInput = System.currentTimeMillis();
      this.reducing = false;
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.reducing = false;
      super.onDisable();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      long now = System.currentTimeMillis();
      if (this.hasInput()) {
         this.lastInput = now;
      }

      boolean lostFocus = this.unfocused.get() && !mc.isWindowActive();
      boolean wentIdle = this.idle.get() && now - this.lastInput > (long)(this.timeout.getValue() * 1000.0F);
      this.reducing = lostFocus || wentIdle;
   }

   /** 本 tick 内有没有任何操作：光标移动、视角变化、任意按键或鼠标键按下。 */
   private boolean hasInput() {
      boolean input = false;
      int mx = Mouse.getX();
      int my = Mouse.getY();
      if (mx != this.lastMouseX || my != this.lastMouseY) {
         input = this.lastMouseX != Integer.MIN_VALUE;
         this.lastMouseX = mx;
         this.lastMouseY = my;
      }

      if (mc.player != null) {
         float yaw = mc.player.yRot;
         float pitch = mc.player.xRot;
         if (yaw != this.lastYaw || pitch != this.lastPitch) {
            input |= !Float.isNaN(this.lastYaw);
            this.lastYaw = yaw;
            this.lastPitch = pitch;
         }
      }

      for (int i = 0; i < Mouse.getButtonCount() && !input; i++) {
         input = Mouse.isButtonDown(i);
      }

      for (int k = org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE; k <= org.lwjgl.glfw.GLFW.GLFW_KEY_LAST && !input; k++) {
         input = Keyboard.isKeyDown(k);
      }

      return input;
   }
}
