package wtf.moonlight.script;

import java.awt.Color;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.legacy.GlStateManager;

/** draw.* 第三部分：变换、裁剪、面板 / 模糊 / 阴影遮罩、鼠标、屏幕尺寸。 */
final class ScriptDrawLib3 {
   private ScriptDrawLib3() {
   }

   static void install(Script script, Scriptable d) {
      Js.defProc(d, "push", a -> ScriptDraw.push());
      Js.defProc(d, "pop", a -> ScriptDraw.pop());
      Js.defProc(d, "translate", a -> ScriptDraw.translate(a.f(1, 0), a.f(2, 0)));
      Js.defProc(d, "scale", a -> ScriptDraw.scale(a.f(1, 1)));
  // rotate(degrees, [cx, cy])：绕 (cx, cy) 旋转；旋转后的裁剪区 / 遮罩不跟着转
      Js.defProc(d, "rotate", a -> {
         float cx = a.f(2, 0), cy = a.f(3, 0);
         GlStateManager.translate(cx, cy, 0.0F);
         GlStateManager.rotate(a.f(1, 0), 0.0F, 0.0F, 1.0F);
         GlStateManager.translate(-cx, -cy, 0.0F);
      });
  // scissor(x, y, w, h) ... endScissor()；也可以 scissor(x, y, w, h, fn) 只裁剪 fn 里画的东西
      Js.defProc(d, "scissor", a -> {
         ScriptDraw.scissor(a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0));
         if (a.isFn(5)) {
            try {
               script.invoke("draw.scissor", a.arg(5), null, new Object[0], Script.FRAME_BUDGET);
            } finally {
               ScriptDraw.endScissor();
            }
         }
      });
      Js.defProc(d, "endScissor", a -> ScriptDraw.endScissor());
  // panel(x, y, w, h, radius=5, color=主题底色, blur=true, shadow=true)：和内置 HUD 一样的底板，跟随 PostProcessing 的模糊/阴影
      Js.defProc(d, "panel", a -> {
         float x = a.f(1, 0), y = a.f(2, 0), w = a.f(3, 0), h = a.f(4, 0), r = a.f(5, 5);
         int bg = a.nil(6) ? ScriptDraw.ui().bgColor() : a.color(6, 0);
         RoundedUtil.drawRound(x, y, w, h, r, new Color(bg, true));
         ScriptDraw.mask(script, x, y, w, h, r, a.b(7, true), a.b(8, true));
      });
  // 只加遮罩（不画东西）：下一帧在这个区域做模糊 / 阴影
      Js.defProc(d, "blur", a -> ScriptDraw.mask(script, a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.f(5, 0), true, false));
      Js.defProc(d, "shadow", a -> ScriptDraw.mask(script, a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.f(5, 0), false, true));
  // mouse() -> {x, y}（当前局部坐标）；hover(x, y, w, h) -> 鼠标是否在区域内
      Js.def(d, "mouse", a -> {
         float[] m = ScriptDraw.mouseLocal();
         Scriptable point = Js.obj();
         Js.set(point, "x", m[0]);
         Js.set(point, "y", m[1]);
         return point;
      });
      Js.def(d, "hover", a -> {
         float[] m = ScriptDraw.mouseLocal();
         float x = a.f(1, 0), y = a.f(2, 0);
         return m[0] >= x && m[1] >= y && m[0] < x + a.f(3, 0) && m[1] < y + a.f(4, 0);
      });
  // width(), height(), scaleFactor()：缩放后的屏幕尺寸
      Js.def(d, "width", a -> ScriptDraw.res().getScaledWidth());
      Js.def(d, "height", a -> ScriptDraw.res().getScaledHeight());
      Js.def(d, "scaleFactor", a -> ScriptDraw.res().getScaleFactor());
  // editing()：HUD 编辑器是否打开（编辑时可以画个预览）
      Js.def(d, "editing", a -> {
         DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
         return gui != null && ScriptDraw.mc.gui.screen() == gui && gui.isHudEditing();
      });
      Js.defProc(d, "color", a -> {
         int c = a.color(1, -1);
         GlStateManager.color((c >> 16 & 0xFF) / 255.0F, (c >> 8 & 0xFF) / 255.0F, (c & 0xFF) / 255.0F, (c >>> 24) / 255.0F);
      });
   }
}
