package wtf.moonlight.script;

import java.awt.Color;
import java.util.List;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/** draw.*：2D 绘制。坐标是缩放后的 GUI 像素；在 HUD 元素的 draw 里是元素的局部坐标（左上角为 0,0）。 */
final class ScriptDrawLib {
   private ScriptDrawLib() {
   }

   private static Color c(Args a, int i) {
      return Js.awt(a.color(i, -1));
   }

   static Scriptable create(Script script) {
      Scriptable d = Js.obj();
      Js.defProc(d, "rect", a -> Gui.drawRect2(a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.color(5, -1)));
      Js.defProc(d, "round", a -> RoundedUtil.drawRound(a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.f(5, 4), c(a, 6)));
      Js.defProc(d, "outline", a -> RoundedUtil.drawRoundOutline(
         a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.f(5, 4), a.f(6, 1), Js.awt(a.color(8, 0)), c(a, 7)
      ));
      Js.defProc(d, "border", a -> RenderUtil.drawBorder(a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.f(5, 1), a.color(6, -1)));
  // gradient(x, y, w, h, c1, c2, vertical?, radius?)
      Js.defProc(d, "gradient", a -> {
         float x = a.f(1, 0), y = a.f(2, 0), w = a.f(3, 0), h = a.f(4, 0), r = a.f(8, 0);
         if (a.b(7, false)) {
            RoundedUtil.drawGradientVertical(x, y, w, h, r, c(a, 5), c(a, 6));
         } else {
            RoundedUtil.drawGradientHorizontal(x, y, w, h, r, c(a, 5), c(a, 6));
         }
      });
  // gradient4(x, y, w, h, radius, topLeft, topRight, bottomLeft, bottomRight)
      Js.defProc(d, "gradient4", a -> RoundedUtil.drawGradientRound(
         a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0), a.f(5, 0), c(a, 8), c(a, 6), c(a, 9), c(a, 7)
      ));
      Js.defProc(d, "circle", a -> {
         float r = a.f(3, 4);
         RoundedUtil.drawRound(a.f(1, 0) - r, a.f(2, 0) - r, r * 2.0F, r * 2.0F, r - 0.25F, c(a, 4));
      });
  // arc(cx, cy, radius, startDeg, endDeg, thickness, color)；0° 指向右、顺时针
      Js.defProc(d, "arc", a -> RenderUtil.drawCircle(
         a.f(1, 0), a.f(2, 0), a.f(4, 0), a.f(5, 360), a.f(3, 4),
         a.f(6, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor(), false, a.color(7, -1)
      ));
  // ring(cx, cy, radius, progress 0..1, thickness, color)：从正上方顺时针
      Js.defProc(d, "ring", a -> {
         float p = Math.max(0.0F, Math.min(1.0F, a.f(4, 1)));
         if (p > 0.0F) {
            RenderUtil.drawCircle(a.f(1, 0), a.f(2, 0), -90.0F, -90.0F + 360.0F * p, a.f(3, 4),
               a.f(5, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor(), false, a.color(6, -1));
         }
      });
      Js.defProc(d, "line", a -> {
         ScriptDraw.beginShape(a.color(6, -1));
         GL11.glLineWidth(Math.max(0.5F, a.f(5, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor()));
         GL11.glBegin(GL11.GL_LINES);
         GL11.glVertex2f(a.f(1, 0), a.f(2, 0));
         GL11.glVertex2f(a.f(3, 0), a.f(4, 0));
         GL11.glEnd();
         ScriptDraw.endShape();
      });
      Js.defProc(d, "triangle", a -> {
         ScriptDraw.beginShape(a.color(7, -1));
         GL11.glBegin(GL11.GL_TRIANGLES);
         GL11.glVertex2f(a.f(1, 0), a.f(2, 0));
         GL11.glVertex2f(a.f(3, 0), a.f(4, 0));
         GL11.glVertex2f(a.f(5, 0), a.f(6, 0));
         GL11.glEnd();
         ScriptDraw.endShape();
      });
  // polygon([x1, y1, x2, y2, ...], color, filled?, lineWidth?)
      Js.defProc(d, "polygon", a -> {
         List<Object> pts = Js.list(a.obj(1));
         boolean filled = a.b(3, true);
         ScriptDraw.beginShape(a.color(2, -1));
         GL11.glLineWidth(Math.max(0.5F, a.f(4, 1) * ScriptDraw.scale * ScriptDraw.res().getScaleFactor()));
         GL11.glBegin(filled ? GL11.GL_TRIANGLE_FAN : GL11.GL_LINE_LOOP);
         for (int i = 0; i + 1 < pts.size() && !Js.isNil(pts.get(i + 1)); i += 2) {
            GL11.glVertex2f((float)Js.num(pts.get(i)), (float)Js.num(pts.get(i + 1)));
         }

         GL11.glEnd();
         ScriptDraw.endShape();
      });
      ScriptDrawLib2.install(script, d);
      return d;
   }
}
