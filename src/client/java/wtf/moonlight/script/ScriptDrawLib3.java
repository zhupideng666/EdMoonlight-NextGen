package wtf.moonlight.script;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.util.render.RoundedUtil;

/** draw.* 第三部分：变换、裁剪、面板 / 模糊 / 阴影遮罩、鼠标、屏幕尺寸。 */
final class ScriptDrawLib3 {
   private ScriptDrawLib3() {
   }

   static void install(Script script, LuaTable d) {
      d.set("push", Lua.proc("push", a -> ScriptDraw.push()));
      d.set("pop", Lua.proc("pop", a -> ScriptDraw.pop()));
      d.set("translate", Lua.proc("translate", a -> ScriptDraw.translate(Lua.f(a, 1, 0), Lua.f(a, 2, 0))));
      d.set("scale", Lua.proc("scale", a -> ScriptDraw.scale(Lua.f(a, 1, 1))));
      // rotate(degrees, [cx, cy])：绕 (cx, cy) 旋转；旋转后的裁剪区 / 遮罩不跟着转
      d.set("rotate", Lua.proc("rotate", a -> {
         float cx = Lua.f(a, 2, 0), cy = Lua.f(a, 3, 0);
         GlStateManager.translate(cx, cy, 0.0F);
         GlStateManager.rotate(Lua.f(a, 1, 0), 0.0F, 0.0F, 1.0F);
         GlStateManager.translate(-cx, -cy, 0.0F);
      }));
      // scissor(x, y, w, h) ... endScissor()；也可以 scissor(x, y, w, h, fn) 只裁剪 fn 里画的东西
      d.set("scissor", Lua.proc("scissor", a -> {
         ScriptDraw.scissor(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0));
         if (a.arg(5).isfunction()) {
            try {
               a.arg(5).call();
            } finally {
               ScriptDraw.endScissor();
            }
         }
      }));
      d.set("endScissor", Lua.proc("endScissor", a -> ScriptDraw.endScissor()));
      // panel(x, y, w, h, radius=5, color=主题底色, blur=true, shadow=true)：和内置 HUD 一样的底板，跟随 PostProcessing 的模糊/阴影
      d.set("panel", Lua.proc("panel", a -> {
         float x = Lua.f(a, 1, 0), y = Lua.f(a, 2, 0), w = Lua.f(a, 3, 0), h = Lua.f(a, 4, 0), r = Lua.f(a, 5, 5);
         int bg = a.arg(6).isnil() ? ScriptDraw.ui().bgColor() : Lua.color(a, 6, 0);
         RoundedUtil.drawRound(x, y, w, h, r, new Color(bg, true));
         ScriptDraw.mask(script, x, y, w, h, r, Lua.b(a, 7, true), Lua.b(a, 8, true));
      }));
      // 只加遮罩（不画东西）：下一帧在这个区域做模糊 / 阴影
      d.set("blur", Lua.proc("blur", a -> ScriptDraw.mask(script, Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 0), true, false)));
      d.set("shadow", Lua.proc("shadow", a -> ScriptDraw.mask(script, Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 0), false, true)));
      // mouse() -> x, y（当前局部坐标）；hover(x, y, w, h) -> 鼠标是否在区域内
      d.set("mouse", Lua.fn("mouse", a -> {
         float[] m = ScriptDraw.mouseLocal();
         return LuaValue.varargsOf(LuaValue.valueOf(m[0]), LuaValue.valueOf(m[1]));
      }));
      d.set("hover", Lua.fn("hover", a -> {
         float[] m = ScriptDraw.mouseLocal();
         float x = Lua.f(a, 1, 0), y = Lua.f(a, 2, 0);
         return LuaValue.valueOf(m[0] >= x && m[1] >= y && m[0] < x + Lua.f(a, 3, 0) && m[1] < y + Lua.f(a, 4, 0));
      }));
      // width(), height(), scaleFactor()：缩放后的屏幕尺寸
      d.set("width", Lua.fn("width", a -> LuaValue.valueOf(ScriptDraw.res().getScaledWidth())));
      d.set("height", Lua.fn("height", a -> LuaValue.valueOf(ScriptDraw.res().getScaledHeight())));
      d.set("scaleFactor", Lua.fn("scaleFactor", a -> LuaValue.valueOf(ScriptDraw.res().getScaleFactor())));
      // editing()：HUD 编辑器是否打开（编辑时可以画个预览）
      d.set("editing", Lua.fn("editing", a -> {
         DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
         return LuaValue.valueOf(gui != null && ScriptDraw.mc.currentScreen == gui && gui.isHudEditing());
      }));
      d.set("color", Lua.proc("color", a -> {
         int c = Lua.color(a, 1, -1);
         GlStateManager.color((c >> 16 & 0xFF) / 255.0F, (c >> 8 & 0xFF) / 255.0F, (c & 0xFF) / 255.0F, (c >>> 24) / 255.0F);
      }));
   }
}
