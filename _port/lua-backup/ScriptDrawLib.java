package wtf.moonlight.script;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/** draw.*：2D 绘制。坐标是缩放后的 GUI 像素；在 HUD 元素的 draw 里是元素的局部坐标（左上角为 0,0）。 */
final class ScriptDrawLib {
   private ScriptDrawLib() {
   }

   private static Color c(Varargs a, int i) {
      return Lua.awt(Lua.color(a, i, -1));
   }

   static LuaTable create(Script script) {
      LuaTable d = new LuaTable();
      d.set("rect", Lua.proc("rect", a -> Gui.drawRect2(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.color(a, 5, -1))));
      d.set("round", Lua.proc("round", a -> RoundedUtil.drawRound(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 4), c(a, 6))));
      d.set("outline", Lua.proc("outline", a -> RoundedUtil.drawRoundOutline(
         Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 4), Lua.f(a, 6, 1), Lua.awt(Lua.color(a, 8, 0)), c(a, 7)
      )));
      d.set("border", Lua.proc("border", a -> RenderUtil.drawBorder(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 1), Lua.color(a, 6, -1))));
      // gradient(x, y, w, h, c1, c2, vertical?, radius?)
      d.set("gradient", Lua.proc("gradient", a -> {
         float x = Lua.f(a, 1, 0), y = Lua.f(a, 2, 0), w = Lua.f(a, 3, 0), h = Lua.f(a, 4, 0), r = Lua.f(a, 8, 0);
         if (Lua.b(a, 7, false)) {
            RoundedUtil.drawGradientVertical(x, y, w, h, r, c(a, 5), c(a, 6));
         } else {
            RoundedUtil.drawGradientHorizontal(x, y, w, h, r, c(a, 5), c(a, 6));
         }
      }));
      // gradient4(x, y, w, h, radius, topLeft, topRight, bottomLeft, bottomRight)
      d.set("gradient4", Lua.proc("gradient4", a -> RoundedUtil.drawGradientRound(
         Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 0), c(a, 8), c(a, 6), c(a, 9), c(a, 7)
      )));
      d.set("circle", Lua.proc("circle", a -> {
         float r = Lua.f(a, 3, 4);
         RoundedUtil.drawRound(Lua.f(a, 1, 0) - r, Lua.f(a, 2, 0) - r, r * 2.0F, r * 2.0F, r - 0.25F, c(a, 4));
      }));
      // arc(cx, cy, radius, startDeg, endDeg, thickness, color)；0° 指向右、顺时针
      d.set("arc", Lua.proc("arc", a -> RenderUtil.drawCircle(
         Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 4, 0), Lua.f(a, 5, 360), Lua.f(a, 3, 4),
         Lua.f(a, 6, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor(), false, Lua.color(a, 7, -1)
      )));
      // ring(cx, cy, radius, progress 0..1, thickness, color)：从正上方顺时针
      d.set("ring", Lua.proc("ring", a -> {
         float p = Math.max(0.0F, Math.min(1.0F, Lua.f(a, 4, 1)));
         if (p > 0.0F) {
            RenderUtil.drawCircle(Lua.f(a, 1, 0), Lua.f(a, 2, 0), -90.0F, -90.0F + 360.0F * p, Lua.f(a, 3, 4),
               Lua.f(a, 5, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor(), false, Lua.color(a, 6, -1));
         }
      }));
      d.set("line", Lua.proc("line", a -> {
         ScriptDraw.beginShape(Lua.color(a, 6, -1));
         GL11.glLineWidth(Math.max(0.5F, Lua.f(a, 5, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor()));
         GL11.glBegin(GL11.GL_LINES);
         GL11.glVertex2f(Lua.f(a, 1, 0), Lua.f(a, 2, 0));
         GL11.glVertex2f(Lua.f(a, 3, 0), Lua.f(a, 4, 0));
         GL11.glEnd();
         ScriptDraw.endShape();
      }));
      d.set("triangle", Lua.proc("triangle", a -> {
         ScriptDraw.beginShape(Lua.color(a, 7, -1));
         GL11.glBegin(GL11.GL_TRIANGLES);
         GL11.glVertex2f(Lua.f(a, 1, 0), Lua.f(a, 2, 0));
         GL11.glVertex2f(Lua.f(a, 3, 0), Lua.f(a, 4, 0));
         GL11.glVertex2f(Lua.f(a, 5, 0), Lua.f(a, 6, 0));
         GL11.glEnd();
         ScriptDraw.endShape();
      }));
      // polygon({x1, y1, x2, y2, ...}, color, filled?, lineWidth?)
      d.set("polygon", Lua.proc("polygon", a -> {
         LuaValue pts = a.checktable(1);
         boolean filled = Lua.b(a, 3, true);
         ScriptDraw.beginShape(Lua.color(a, 2, -1));
         GL11.glLineWidth(Math.max(0.5F, Lua.f(a, 4, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor()));
         GL11.glBegin(filled ? GL11.GL_TRIANGLE_FAN : GL11.GL_LINE_LOOP);
         for (int i = 1; !pts.get(i + 1).isnil(); i += 2) {
            GL11.glVertex2f((float)pts.get(i).todouble(), (float)pts.get(i + 1).todouble());
         }

         GL11.glEnd();
         ScriptDraw.endShape();
      }));
      ScriptDrawLib2.install(script, d);
      return d;
   }
}
