package wtf.moonlight.script;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.legacy.GlStateManager;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;

/**
 * 字体：客户端自带的 TTF（Fonts 枚举，字号按 FontRenderer 的约定，16 ≈ 8 像素高）或 "minecraft" 原版字体。
 * 字体名不区分大小写，另有别名 inter / bold / semibold / regular / product / museo。
 */
final class ScriptFonts {
   static final String DEFAULT = "interMedium";
   static final float DEFAULT_SIZE = 16.0F;

   private ScriptFonts() {
   }

   /** null = 原版字体。 */
   static FontRenderer resolve(String name, float size) {
      String n = name == null ? DEFAULT : name;
      if (n.equalsIgnoreCase("minecraft") || n.equalsIgnoreCase("mc") || n.equalsIgnoreCase("vanilla")) {
         return null;
      }

      Fonts f = byName(n);
      float s = Math.max(4.0F, Math.min(80.0F, Math.round(size * 2.0F) / 2.0F));
      return f.get(s);
   }

   static Fonts byName(String name) {
      switch (name.toLowerCase(Locale.ROOT)) {
         case "inter":
         case "medium":
            return Fonts.interMedium;
         case "bold":
            return Fonts.interBold;
         case "semibold":
            return Fonts.interSemiBold;
         case "regular":
            return Fonts.interRegular;
         case "product":
         case "productsans":
            return Fonts.psRegular;
         case "museo":
            return Fonts.MuseMedium;
         default:
            for (Fonts f : Fonts.values()) {
               if (f.name().equalsIgnoreCase(name)) {
                  return f;
               }
            }

            throw new LuaError("unknown font '" + name + "'. Fonts: minecraft, " + names());
      }
   }

   static String names() {
      StringBuilder sb = new StringBuilder();
      for (Fonts f : Fonts.values()) {
         if (sb.length() > 0) {
            sb.append(", ");
         }

         sb.append(f.name());
      }

      return sb.toString();
   }

   /** 文字选项：字体、字号、阴影、水平对齐（left/center/right）、垂直对齐（top/middle/bottom）。 */
   static final class Style {
      String font = DEFAULT;
      float size = DEFAULT_SIZE;
      boolean shadow;
      String align = "left";
      String valign = "top";

      /** 第 5 个参数起：选项表 / 字体句柄 / 字号 / 字体名，可以混用：draw.text(s, x, y, c, "interBold", 18)。 */
      static Style of(LuaValue a, LuaValue b) {
         Style s = new Style();
         s.apply(a);
         s.apply(b);
         return s;
      }

      private void apply(LuaValue v) {
         if (v.isnil()) {
            return;
         }

         if (v.type() == LuaValue.TNUMBER) {
            this.size = (float)v.todouble();
         } else if (v.type() == LuaValue.TSTRING) {
            this.font = v.tojstring();
         } else if (v.istable()) {
            LuaTable t = (LuaTable)v;
            this.font = Lua.s(t, "font", this.font);
            this.size = Lua.f(t, "size", this.size);
            this.shadow = Lua.b(t, "shadow", this.shadow);
            this.align = Lua.s(t, "align", this.align);
            this.valign = Lua.s(t, "valign", this.valign);
         }
      }

      FontRenderer renderer() {
         return resolve(this.font, this.size);
      }
   }

   static float width(FontRenderer f, float size, String text) {
      if (f == null) {
         return Minecraft.getInstance().font.width(text) * (size / DEFAULT_SIZE);
      }

      return f.getStringWidth(text);
   }

   static float height(FontRenderer f, float size) {
      return f == null ? 8.0F * (size / DEFAULT_SIZE) : f.getHeight();
   }

   /** 画文字，返回宽度。 */
   static float draw(String text, float x, float y, int color, Style st) {
      FontRenderer f = st.renderer();
      float w = width(f, st.size, text);
      float h = height(f, st.size);
      float dx = st.align.equalsIgnoreCase("center") ? -w / 2.0F : st.align.equalsIgnoreCase("right") ? -w : 0.0F;
      float dy = st.valign.equalsIgnoreCase("middle") ? -h / 2.0F : st.valign.equalsIgnoreCase("bottom") ? -h : 0.0F;
      if (f == null) {
         float k = st.size / DEFAULT_SIZE;
         GlStateManager.pushMatrix();
         GlStateManager.translate(x + dx, y + dy, 0.0F);
         GlStateManager.scale(k, k, 1.0F);
         wtf.moonlight.util.render.RenderUtil.drawVanillaString(Minecraft.getInstance().font, text, 0.0F, 0.0F, color, st.shadow);
         GlStateManager.popMatrix();
      } else if (st.shadow) {
         f.drawStringWithShadow(text, x + dx, y + dy, color);
      } else {
         f.drawString(text, x + dx, y + dy, color);
      }

      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      return w;
   }
}
