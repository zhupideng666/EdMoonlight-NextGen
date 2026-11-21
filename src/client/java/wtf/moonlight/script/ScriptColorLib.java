package wtf.moonlight.script;

import java.awt.Color;
import net.minecraft.world.entity.LivingEntity;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.util.render.ColorUtil;

/** color.*：颜色都是 ARGB 整数，绘制函数也接受 "#RRGGBB" / "#RRGGBBAA" 和 {r, g, b, a}。 */
final class ScriptColorLib {
   private ScriptColorLib() {
   }

   static Scriptable create() {
      Scriptable t = Js.obj();
      Js.def(t, "rgb", a -> Js.argb(a.i(1, 255), a.i(2, 255), a.i(3, 255), a.i(4, 255)));
      Js.set(t, "rgba", Js.get(t, "rgb"));
      Js.def(t, "hex", a -> Js.parseHex(a.str(1)));
      // hsb(h 0..1, s, b, alpha 0..255)
      Js.def(t, "hsb", a -> Color.HSBtoRGB(a.f(1, 0), a.f(2, 1), a.f(3, 1)) & 0xFFFFFF | Math.max(0, Math.min(255, a.i(4, 255))) << 24);
      // theme(index=0)：Interface 的主题色（随 Color Mode 变化，index 用于渐变错位）
      Js.def(t, "theme", a -> ScriptDraw.ui().color(a.i(1, 0)));
      Js.def(t, "theme2", a -> ScriptDraw.ui().getSecondColor().getRGB());
      Js.def(t, "main", a -> ScriptDraw.ui().getMainColor().getRGB());
      // background([alpha 0..255])：Interface 的 HUD 底色
      Js.def(t, "background", a -> {
         int bg = ScriptDraw.ui().bgColor();
         return a.isNum(1) ? bg & 0xFFFFFF | Math.max(0, Math.min(255, a.i(1, 255))) << 24 : bg;
      });
      // rainbow(offset=0, speed=1, saturation=0.6, brightness=1)
      Js.def(t, "rainbow", a -> {
         double speed = Math.max(0.01, a.d(2, 1));
         float hue = (float)((System.currentTimeMillis() * speed / 4000.0 + a.d(1, 0) * 0.05) % 1.0);
         return Color.HSBtoRGB(hue, a.f(3, 0.6F), a.f(4, 1.0F));
      });
      Js.def(t, "astolfo", a -> ColorUtil.astolfoRainbow(a.i(1, 0), a.i(2, 1), a.i(3, 1)));
      // mix(c1, c2, t 0..1)
      Js.def(t, "mix", a -> mix(a.color(1, 0), a.color(2, 0), a.f(3, 0.5F)));
      // fade(c1, c2, speed=1, offset=0)：两色之间来回渐变
      Js.def(t, "fade", a -> {
         double ph = (System.currentTimeMillis() * a.d(3, 1) / 1000.0 + a.d(4, 0) * 0.1) % 2.0;
         float k = (float)(ph > 1.0 ? 2.0 - ph : ph);
         return mix(a.color(1, 0), a.color(2, 0), k);
      });
      // alpha(color, alpha 0..255)
      Js.def(t, "alpha", a -> a.color(1, 0) & 0xFFFFFF | Math.max(0, Math.min(255, a.i(2, 255))) << 24);
      // opacity(color, 0..1)：在原透明度上乘
      Js.def(t, "opacity", a -> {
         int c = a.color(1, 0);
         int al = Math.round((c >>> 24) * Math.max(0.0F, Math.min(1.0F, a.f(2, 1))));
         return c & 0xFFFFFF | al << 24;
      });
      Js.def(t, "darker", a -> scale(a.color(1, 0), 1.0F - a.f(2, 0.3F)));
      Js.def(t, "brighter", a -> {
         int c = a.color(1, 0);
         return mix(c, c | 0xFFFFFF, a.f(2, 0.3F));
      });
      // health(entity | fraction 0..1)：绿 → 黄 → 红
      Js.def(t, "health", a -> {
         float f;
         if (a.isJava(1)) {
            LivingEntity e = a.java(1, LivingEntity.class, "living entity");
            f = e.getHealth() / Math.max(1.0F, e.getMaxHealth());
         } else {
            f = a.f(1, 1);
         }

         return Color.HSBtoRGB(Math.max(0.0F, Math.min(1.0F, f)) / 3.0F, 0.75F, 1.0F);
      });
      // unpack(color) -> {r, g, b, a}
      Js.def(t, "unpack", a -> {
         int c = a.color(1, 0);
         Scriptable rgba = Js.obj();
         Js.set(rgba, "r", c >> 16 & 0xFF);
         Js.set(rgba, "g", c >> 8 & 0xFF);
         Js.set(rgba, "b", c & 0xFF);
         Js.set(rgba, "a", c >>> 24);
         return rgba;
      });
      Js.def(t, "toHex", a -> {
         int c = a.color(1, 0);
         return String.format("#%06X%02X", c & 0xFFFFFF, c >>> 24);
      });
      Js.set(t, "WHITE", 0xFFFFFFFF);
      Js.set(t, "BLACK", 0xFF000000);
      Js.set(t, "RED", 0xFFFF5555);
      Js.set(t, "GREEN", 0xFF55FF55);
      Js.set(t, "BLUE", 0xFF5599FF);
      Js.set(t, "YELLOW", 0xFFFFFF55);
      Js.set(t, "GRAY", 0xFFAAAAAA);
      Js.set(t, "TRANSPARENT", 0);
      return t;
   }

   static int mix(int c1, int c2, float k) {
      float t = Math.max(0.0F, Math.min(1.0F, k));
      int a = Math.round((c1 >>> 24) + ((c2 >>> 24) - (c1 >>> 24)) * t);
      int r = Math.round((c1 >> 16 & 0xFF) + ((c2 >> 16 & 0xFF) - (c1 >> 16 & 0xFF)) * t);
      int g = Math.round((c1 >> 8 & 0xFF) + ((c2 >> 8 & 0xFF) - (c1 >> 8 & 0xFF)) * t);
      int b = Math.round((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
      return a << 24 | r << 16 | g << 8 | b;
   }

   private static int scale(int c, float k) {
      int r = Math.round((c >> 16 & 0xFF) * k), g = Math.round((c >> 8 & 0xFF) * k), b = Math.round((c & 0xFF) * k);
      return c & 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
   }
}
