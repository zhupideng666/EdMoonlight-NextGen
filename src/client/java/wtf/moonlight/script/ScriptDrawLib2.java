package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.GlStateManager;

/** draw.* 第二部分：文字、物品、头像、实体、图片、变换、裁剪、面板/模糊/阴影、鼠标。 */
final class ScriptDrawLib2 {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptDrawLib2() {
   }

  /** ItemStack Java 对象或 inventory 返回的物品对象（取 .raw）。 */
   static ItemStack stack(Object v) {
      if (Js.isObj(v)) {
         v = Js.get(v, "raw");
      }

      Object o = wtf.moonlight.script.brisk.Brisk.Access.unwrap(Js.java(v));
      return o instanceof ItemStack s && !s.isEmpty() ? s : null;
   }

   static void install(Script script, Scriptable d) {
  // text(str, x, y, color, [font|size|opts], [size|font]) -> width
      Js.def(d, "text", a -> ScriptFonts.draw(a.str(1), a.f(2, 0), a.f(3, 0), a.color(4, -1), ScriptFonts.Style.of(a.arg(5), a.arg(6))));
      Js.def(d, "textWidth", a -> {
         ScriptFonts.Style st = ScriptFonts.Style.of(a.arg(2), a.arg(3));
         return ScriptFonts.width(st.renderer(), st.size, a.str(1));
      });
      Js.def(d, "textHeight", a -> {
         ScriptFonts.Style st = ScriptFonts.Style.of(a.arg(1), a.arg(2));
         return ScriptFonts.height(st.renderer(), st.size);
      });
  // font(name, size) -> {draw(s, x, y, c, opts), width(s), height()}
      Js.def(d, "font", a -> {
         String name = a.s(1, ScriptFonts.DEFAULT);
         float size = a.f(2, ScriptFonts.DEFAULT_SIZE);
         FontRenderer fr = ScriptFonts.resolve(name, size);
         Scriptable h = Js.obj();
         Js.set(h, "name", name);
         Js.set(h, "size", size);
         Js.def(h, "draw", b -> {
            ScriptFonts.Style st = ScriptFonts.Style.of(b.arg(5), null);
            st.font = name;
            st.size = size;
            return ScriptFonts.draw(b.str(1), b.f(2, 0), b.f(3, 0), b.color(4, -1), st);
         });
         Js.def(h, "width", b -> ScriptFonts.width(fr, size, b.str(1)));
         Js.def(h, "height", b -> ScriptFonts.height(fr, size));
         return h;
      });
  // item(stack, x, y, size=16, overlay=true)
      Js.defProc(d, "item", a -> {
         ItemStack s = stack(a.arg1());
         if (s != null) {
            float size = a.f(4, 16);
            RenderUtil.renderItemStack(s, a.f(2, 0), a.f(3, 0), size / 16.0F);
            GuiGraphicsExtractor g = RenderContext.graphics();
            if (a.b(5, true) && g != null) {
  // 1.8 RenderItem.renderItemOverlays：数量 / 耐久条
               g.pose().pushMatrix();
               g.pose().translate(a.f(2, 0), a.f(3, 0));
               g.pose().scale(size / 16.0F, size / 16.0F);
               g.itemDecorations(mc.font, s, 0, 0);
               g.pose().popMatrix();
            }

            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         }
      });
  // head(entity | playerName, x, y, size=16, hat=true)
      Js.defProc(d, "head", a -> {
         Identifier skin = skin(a.arg1());
         float x = a.f(2, 0), y = a.f(3, 0), s = a.f(4, 16);
         int color = Math.round(Math.max(0.0F, Math.min(1.0F, a.f(6, 1))) * 255.0F) << 24 | 0xFFFFFF;
         RenderUtil.drawHead(skin, x, y, s, s, 0.0F, color, false);
         if (a.b(5, true)) {
            RenderUtil.drawHead(skin, x, y, s, s, 0.0F, color, true);
         }
      });
  // entity(entity, x, y, size=30, lookX, lookY)：x,y 是脚底中心；look 为相对位置，不给时看向鼠标
      Js.defProc(d, "entity", a -> {
         LivingEntity e = a.java(1, LivingEntity.class, "living entity");
         float x = a.f(2, 0), y = a.f(3, 0), size = a.f(4, 30);
         float[] m = ScriptDraw.mouseLocal();
         float lx = a.isNum(5) ? a.f(5, 0) : x - m[0];
         float ly = a.isNum(6) ? a.f(6, 0) : y - size * 1.6F - m[1];
         RenderUtil.drawEntityOnScreen(x, y, size, lx, ly, e);
      });
  // image(path|url|resource, x, y, w, h, tint=white) -> 是否画出来了
      Js.def(d, "image", a -> ScriptImages.draw(script, a.str(1), a.f(2, 0), a.f(3, 0), a.f(4, 16), a.f(5, 16), a.color(6, -1)));
      Js.def(d, "imageSize", a -> {
         int[] s = ScriptImages.size(script, a.str(1));
         if (s == null) {
            return null;
         }

         Scriptable size = Js.obj();
         Js.set(size, "width", s[0]);
         Js.set(size, "height", s[1]);
         return size;
      });
      ScriptDrawLib3.install(script, d);
   }

   static Identifier skin(Object v) {
      Object raw = wtf.moonlight.script.brisk.Brisk.Access.unwrap(Js.java(v));
      if (raw instanceof AbstractClientPlayer p) {
         return p.getSkin().body().texturePath();
      }

      String name = raw instanceof Entity e ? e.getName().getString() : Js.isStr(v) ? Js.str(v) : null;
      if (name != null && mc.getConnection() != null) {
         PlayerInfo info = mc.getConnection().getPlayerInfo(name);
         if (info != null) {
            return info.getSkin().body().texturePath();
         }
      }

      return DefaultPlayerSkin.getDefaultTexture();
   }
}
