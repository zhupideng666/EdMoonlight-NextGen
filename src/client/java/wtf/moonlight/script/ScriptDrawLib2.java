package wtf.moonlight.script;

import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.GlStateManager;
import net.minecraft.resources.Identifier;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/** draw.* 第二部分：文字、物品、头像、实体、图片、变换、裁剪、面板/模糊/阴影、鼠标。 */
final class ScriptDrawLib2 {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptDrawLib2() {
   }

   /** ItemStack userdata 或 inventory 返回的物品表（取 .raw）。 */
   static ItemStack stack(LuaValue v) {
      if (v.istable()) {
         v = v.get("raw");
      }

      Object o = v.isuserdata() ? wtf.moonlight.script.raven.Raven.Access.unwrap(v.touserdata()) : null;
      return o instanceof ItemStack s && !s.isEmpty() ? s : null;
   }

   static void install(Script script, LuaTable d) {
      // text(str, x, y, color, [font|size|opts], [size|font]) -> width
      d.set("text", Lua.fn("text", a -> LuaValue.valueOf(
         ScriptFonts.draw(a.checkjstring(1), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.color(a, 4, -1), ScriptFonts.Style.of(a.arg(5), a.arg(6)))
      )));
      d.set("textWidth", Lua.fn("textWidth", a -> {
         ScriptFonts.Style st = ScriptFonts.Style.of(a.arg(2), a.arg(3));
         return LuaValue.valueOf(ScriptFonts.width(st.renderer(), st.size, a.checkjstring(1)));
      }));
      d.set("textHeight", Lua.fn("textHeight", a -> {
         ScriptFonts.Style st = ScriptFonts.Style.of(a.arg(1), a.arg(2));
         return LuaValue.valueOf(ScriptFonts.height(st.renderer(), st.size));
      }));
      // font(name, size) -> {draw(s, x, y, c, opts), width(s), height()}
      d.set("font", Lua.fn("font", a -> {
         String name = Lua.s(a, 1, ScriptFonts.DEFAULT);
         float size = Lua.f(a, 2, ScriptFonts.DEFAULT_SIZE);
         FontRenderer fr = ScriptFonts.resolve(name, size);
         LuaTable h = new LuaTable();
         h.set("name", name);
         h.set("size", LuaValue.valueOf(size));
         h.set("draw", Lua.method(h, "draw", b -> {
            ScriptFonts.Style st = ScriptFonts.Style.of(b.arg(5), LuaValue.NIL);
            st.font = name;
            st.size = size;
            return LuaValue.valueOf(ScriptFonts.draw(b.checkjstring(1), Lua.f(b, 2, 0), Lua.f(b, 3, 0), Lua.color(b, 4, -1), st));
         }));
         h.set("width", Lua.method(h, "width", b -> LuaValue.valueOf(ScriptFonts.width(fr, size, b.checkjstring(1)))));
         h.set("height", Lua.method(h, "height", b -> LuaValue.valueOf(ScriptFonts.height(fr, size))));
         return h;
      }));
      // item(stack, x, y, size=16, overlay=true)
      d.set("item", Lua.proc("item", a -> {
         ItemStack s = stack(a.arg1());
         if (s != null) {
            float size = Lua.f(a, 4, 16);
            RenderUtil.renderItemStack(s, Lua.f(a, 2, 0), Lua.f(a, 3, 0), size / 16.0F);
            GuiGraphicsExtractor g = RenderContext.graphics();
            if (Lua.b(a, 5, true) && g != null) {
               // 1.8 RenderItem.renderItemOverlays：数量 / 耐久条
               g.pose().pushMatrix();
               g.pose().translate(Lua.f(a, 2, 0), Lua.f(a, 3, 0));
               g.pose().scale(size / 16.0F, size / 16.0F);
               g.itemDecorations(mc.font, s, 0, 0);
               g.pose().popMatrix();
            }

            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         }
      }));
      // head(entity | playerName, x, y, size=16, hat=true)
      d.set("head", Lua.proc("head", a -> {
         Identifier skin = skin(a.arg1());
         float x = Lua.f(a, 2, 0), y = Lua.f(a, 3, 0), s = Lua.f(a, 4, 16);
         int color = Math.round(Math.max(0.0F, Math.min(1.0F, Lua.f(a, 6, 1))) * 255.0F) << 24 | 0xFFFFFF;
         RenderUtil.drawHead(skin, x, y, s, s, 0.0F, color, false);
         if (Lua.b(a, 5, true)) {
            RenderUtil.drawHead(skin, x, y, s, s, 0.0F, color, true);
         }
      }));
      // entity(entity, x, y, size=30, lookX, lookY)：x,y 是脚底中心；look 为相对位置，不给时看向鼠标
      d.set("entity", Lua.proc("entity", a -> {
         LivingEntity e = Lua.userdata(a.arg1(), LivingEntity.class, "living entity");
         float x = Lua.f(a, 2, 0), y = Lua.f(a, 3, 0), size = Lua.f(a, 4, 30);
         float[] m = ScriptDraw.mouseLocal();
         float lx = a.arg(5).isnumber() ? Lua.f(a, 5, 0) : x - m[0];
         float ly = a.arg(6).isnumber() ? Lua.f(a, 6, 0) : y - size * 1.6F - m[1];
         RenderUtil.drawEntityOnScreen(x, y, size, lx, ly, e);
      }));
      // image(path|url|resource, x, y, w, h, tint=white) -> 是否画出来了
      d.set("image", Lua.fn("image", a -> LuaValue.valueOf(
         ScriptImages.draw(script, a.checkjstring(1), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 16), Lua.f(a, 5, 16), Lua.color(a, 6, -1))
      )));
      d.set("imageSize", Lua.fn("imageSize", a -> {
         int[] s = ScriptImages.size(script, a.checkjstring(1));
         return s == null ? LuaValue.NIL : LuaValue.varargsOf(LuaValue.valueOf(s[0]), LuaValue.valueOf(s[1]));
      }));
      ScriptDrawLib3.install(script, d);
   }

   static Identifier skin(LuaValue v) {
      Object raw = v.isuserdata() ? wtf.moonlight.script.raven.Raven.Access.unwrap(v.touserdata()) : null;
      if (raw instanceof AbstractClientPlayer p) {
         return p.getSkin().body().texturePath();
      }

      String name = raw instanceof Entity e ? e.getName().getString() : v.optjstring(null);
      if (name != null && mc.getConnection() != null) {
         PlayerInfo info = mc.getConnection().getPlayerInfo(name);
         if (info != null) {
            return info.getSkin().body().texturePath();
         }
      }

      return DefaultPlayerSkin.getDefaultTexture();
   }
}
