// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules;



import java.awt.Color;
import java.util.IdentityHashMap;
import java.util.Map;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.module.Module;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.util.render.RenderUtil;

/** 三栏布局共用的小控件与动画工具。 */
public final class Widgets {
   static final float SWITCH_W = DropdownStyle.SWITCH_W;
   static final float SWITCH_H = DropdownStyle.SWITCH_H;
   static final float CHIP_H = DropdownStyle.CHIP_H;

   private Widgets() {
   }

   /** Animations 关闭时所有过渡直接到位。 */
   public static boolean animated() {
      return DropdownStyle.setting().dropdownAnimations.get();
   }

   /** 帧率无关的指数逼近；接近目标后直接吸附，静止时不再每帧变化。 */
   public static float approach(float current, float target, float speed, float epsilon) {
      if (!animated() || Math.abs(current - target) < epsilon) {
         return target;
      }

      return RenderUtil.animate(current, target, speed);
   }

   /** 每个模块一份开关动画，中栏和右栏读同一个值，两处的开关同步滑动。 */
   private static final Map<Module, float[]> TOGGLE = new IdentityHashMap<>();
   private static final Map<Module, long[]> TOGGLE_TIME = new IdentityHashMap<>();

   /**
    * 模块开关的动画进度 0..1。按真实时间推进（1 - e^(-dt·k)），同一帧里中栏、右栏各读一次也不会推进两次；
    * 用快捷键在打开 GUI 时切换也会动起来。
    */
   static float toggle(Module m) {
      float target = m.isEnabled() ? 1.0F : 0.0F;
      float[] v = TOGGLE.computeIfAbsent(m, k -> new float[]{target});
      long[] t = TOGGLE_TIME.computeIfAbsent(m, k -> new long[]{System.nanoTime()});
      long now = System.nanoTime();
      float dt = Math.min(0.1F, (now - t[0]) / 1.0E9F);
      t[0] = now;
      if (!animated() || Math.abs(v[0] - target) < 0.002F) {
         v[0] = target;
      } else {
         v[0] += (target - v[0]) * (1.0F - (float)Math.exp(-dt * 15.0F));
      }

      return v[0];
   }

   public static float smooth(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      return t * t * (3.0F - 2.0F * t);
   }

   /** 开关（与 HUD 编辑页共用 {@link DropdownStyle#drawSwitch}）。 */
   static void drawSwitch(float x, float y, float t, boolean hover) {
      DropdownStyle.drawSwitch(x, y, t, hover);
   }

   static String keyName(int key) {
      if (key <= 0) {
         return null;
      }

      String name = Keyboard.getKeyName(key);
      if (name == null || name.equalsIgnoreCase("NONE")) {
         return null;
      }

      return name.length() <= 1 ? name.toUpperCase() : name.charAt(0) + name.substring(1).toLowerCase();
   }

   static float chipWidth(String text) {
      return DropdownStyle.chipWidth(text);
   }

   /** 快捷键小胶囊：active = 正在等待按键（主题色呼吸）。返回宽度。 */
   static float drawKeyChip(float rightX, float cy, String text, boolean active, boolean hover) {
      return DropdownStyle.drawChip(rightX, cy, text, active, false, hover);
   }

   static boolean inside(float x, float y, float w, float h, int mx, int my) {
      return mx >= x && mx <= x + w && my >= y && my <= y + h;
   }

   /** 主题色的低透明度版本（选中底色、柔光）。 */
   public static Color accent(int alpha) {
      Color a = DropdownStyle.accent();
      return new Color(a.getRed(), a.getGreen(), a.getBlue(), Math.max(0, Math.min(255, alpha)));
   }
}
