package wtf.moonlight.script;

import java.awt.Color;
import net.minecraft.entity.EntityLivingBase;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.util.render.ColorUtil;

/** color.*：颜色都是 ARGB 整数，绘制函数也接受 "#RRGGBB" / "#RRGGBBAA" 和 {r, g, b, a}。 */
final class ScriptColorLib {
   private ScriptColorLib() {
   }

   static LuaTable create() {
      LuaTable t = new LuaTable();
      t.set("rgb", Lua.fn("rgb", a -> LuaValue.valueOf(Lua.argb(Lua.i(a, 1, 255), Lua.i(a, 2, 255), Lua.i(a, 3, 255), Lua.i(a, 4, 255)))));
      t.set("rgba", t.get("rgb"));
      t.set("hex", Lua.fn("hex", a -> LuaValue.valueOf(Lua.parseHex(a.checkjstring(1)))));
      // hsb(h 0..1, s, b, alpha 0..255)
      t.set("hsb", Lua.fn("hsb", a -> LuaValue.valueOf(
         Color.HSBtoRGB(Lua.f(a, 1, 0), Lua.f(a, 2, 1), Lua.f(a, 3, 1)) & 0xFFFFFF | Math.max(0, Math.min(255, Lua.i(a, 4, 255))) << 24
      )));
      // theme(index=0)：Interface 的主题色（随 Color Mode 变化，index 用于渐变错位）
      t.set("theme", Lua.fn("theme", a -> LuaValue.valueOf(ScriptDraw.ui().color(Lua.i(a, 1, 0)))));
      t.set("theme2", Lua.fn("theme2", a -> LuaValue.valueOf(ScriptDraw.ui().getSecondColor().getRGB())));
      t.set("main", Lua.fn("main", a -> LuaValue.valueOf(ScriptDraw.ui().getMainColor().getRGB())));
      // background([alpha 0..255])：Interface 的 HUD 底色
      t.set("background", Lua.fn("background", a -> {
         int bg = ScriptDraw.ui().bgColor();
         return LuaValue.valueOf(a.arg1().isnumber() ? bg & 0xFFFFFF | Math.max(0, Math.min(255, Lua.i(a, 1, 255))) << 24 : bg);
      }));
      // rainbow(offset=0, speed=1, saturation=0.6, brightness=1)
      t.set("rainbow", Lua.fn("rainbow", a -> {
         double speed = Math.max(0.01, Lua.d(a, 2, 1));
         float hue = (float)((System.currentTimeMillis() * speed / 4000.0 + Lua.d(a, 1, 0) * 0.05) % 1.0);
         return LuaValue.valueOf(Color.HSBtoRGB(hue, Lua.f(a, 3, 0.6F), Lua.f(a, 4, 1.0F)));
      }));
      t.set("astolfo", Lua.fn("astolfo", a -> LuaValue.valueOf(ColorUtil.astolfoRainbow(Lua.i(a, 1, 0), Lua.i(a, 2, 1), Lua.i(a, 3, 1)))));
      // mix(c1, c2, t 0..1)
      t.set("mix", Lua.fn("mix", a -> LuaValue.valueOf(mix(Lua.color(a, 1, 0), Lua.color(a, 2, 0), Lua.f(a, 3, 0.5F)))));
      // fade(c1, c2, speed=1, offset=0)：两色之间来回渐变
      t.set("fade", Lua.fn("fade", a -> {
         double ph = (System.currentTimeMillis() * Lua.d(a, 3, 1) / 1000.0 + Lua.d(a, 4, 0) * 0.1) % 2.0;
         float k = (float)(ph > 1.0 ? 2.0 - ph : ph);
         return LuaValue.valueOf(mix(Lua.color(a, 1, 0), Lua.color(a, 2, 0), k));
      }));
      // alpha(color, alpha 0..255)
      t.set("alpha", Lua.fn("alpha", a -> LuaValue.valueOf(Lua.color(a, 1, 0) & 0xFFFFFF | Math.max(0, Math.min(255, Lua.i(a, 2, 255))) << 24)));
      // opacity(color, 0..1)：在原透明度上乘
      t.set("opacity", Lua.fn("opacity", a -> {
         int c = Lua.color(a, 1, 0);
         int al = Math.round((c >>> 24) * Math.max(0.0F, Math.min(1.0F, Lua.f(a, 2, 1))));
         return LuaValue.valueOf(c & 0xFFFFFF | al << 24);
      }));
      t.set("darker", Lua.fn("darker", a -> LuaValue.valueOf(scale(Lua.color(a, 1, 0), 1.0F - Lua.f(a, 2, 0.3F)))));
      t.set("brighter", Lua.fn("brighter", a -> {
         int c = Lua.color(a, 1, 0);
         return LuaValue.valueOf(mix(c, c | 0xFFFFFF, Lua.f(a, 2, 0.3F)));
      }));
      // health(entity | fraction 0..1)：绿 → 黄 → 红
      t.set("health", Lua.fn("health", a -> {
         float f = a.arg1().isuserdata()
            ? ((EntityLivingBase)Lua.userdata(a.arg1(), EntityLivingBase.class, "living entity")).getHealth()
               / Math.max(1.0F, ((EntityLivingBase)a.arg1().touserdata()).getMaxHealth())
            : Lua.f(a, 1, 1);
         return LuaValue.valueOf(Color.HSBtoRGB(Math.max(0.0F, Math.min(1.0F, f)) / 3.0F, 0.75F, 1.0F));
      }));
      // unpack(color) -> r, g, b, a
      t.set("unpack", Lua.fn("unpack", a -> {
         int c = Lua.color(a, 1, 0);
         return LuaValue.varargsOf(new LuaValue[]{
            LuaValue.valueOf(c >> 16 & 0xFF), LuaValue.valueOf(c >> 8 & 0xFF), LuaValue.valueOf(c & 0xFF), LuaValue.valueOf(c >>> 24)
         });
      }));
      t.set("toHex", Lua.fn("toHex", a -> {
         int c = Lua.color(a, 1, 0);
         return LuaValue.valueOf(String.format("#%06X%02X", c & 0xFFFFFF, c >>> 24));
      }));
      t.set("WHITE", LuaValue.valueOf(0xFFFFFFFF));
      t.set("BLACK", LuaValue.valueOf(0xFF000000));
      t.set("RED", LuaValue.valueOf(0xFFFF5555));
      t.set("GREEN", LuaValue.valueOf(0xFF55FF55));
      t.set("BLUE", LuaValue.valueOf(0xFF5599FF));
      t.set("YELLOW", LuaValue.valueOf(0xFFFFFF55));
      t.set("GRAY", LuaValue.valueOf(0xFFAAAAAA));
      t.set("TRANSPARENT", LuaValue.valueOf(0));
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
