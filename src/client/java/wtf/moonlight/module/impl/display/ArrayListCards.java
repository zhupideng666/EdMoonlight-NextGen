// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display;
import wtf.moonlight.util.render.RenderUtil;

import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.impl.ProgressBarWidget;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.MoonDraw;

/**
 * ArrayList 的两种卡片样式：
 * - Grouped：按分类分组，每组一块玻璃卡片，顶部是分类色点 + 字距加宽的大写分类名 + 组内数量；
 * - Flow：每个模块一枚胶囊，从右往左排满一行换行，换位/换行时胶囊平滑滑到新位置。
 * 动画状态只在正常渲染时推进，模糊/阴影遮罩复用同一帧的几何。
 */
final class ArrayListCards implements InstanceAccess {
   private static final Color INK = new Color(13, 15, 30);
   private static final float SHOW = 0.24F;
   private static final float HIDE = 0.18F;
   private static final float DOT_R = 1.6F;
   private static final float DOT_W = DOT_R * 2.0F + 3.5F;
   private final Map<Module, Item> items = new HashMap<>();
   private final Map<Categor, Float> groupW = new EnumMap<>(Categor.class);
   private long last;
   private float pixel = 0.5F;
   private ArrayListMod mod;
   private FontRenderer font;

   void render(ArrayListMod mod, boolean shadow, ScaledResolution sr) {
      this.mod = mod;
      this.font = mod.fontMode.is("Minecraft") ? null : mod.getFont();
      this.pixel = 1.0F / Math.max(1, sr.getScaleFactor());
      float k = 0.0F;
      if (!shadow) {
         long now = System.nanoTime();
         boolean first = this.last == 0L;
         float dt = first ? 0.0F : Math.min(0.1F, (now - this.last) / 1.0E9F);
         this.last = now;
         k = 1.0F - (float)Math.exp(-14.0F * dt);
         this.advance(dt, first);
      }

      for (Item it : this.items.values()) {
         it.measure(this);
      }

      if (mod.renderMod.is("Flow")) {
         this.flow(shadow, sr, k);
      } else {
         this.grouped(shadow, sr, k);
      }
   }

   private void advance(float dt, boolean first) {
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         boolean on = this.visible(m);
         Item it = this.items.get(m);
         if (it == null) {
            if (!on) {
               continue;
            }

            // 进游戏第一帧已开的模块直接到位
            it = new Item(m);
            it.p = first ? 1.0F : 0.0F;
            this.items.put(m, it);
         }

         it.on = on;
         it.p = on ? Math.min(1.0F, it.p + dt / SHOW) : Math.max(0.0F, it.p - dt / HIDE);
      }

      this.items.values().removeIf(it -> !it.on && it.p <= 0.0F);
   }

   private boolean visible(Module m) {
      return m.isEnabled()
         && !m.isHidden()
         && (!this.mod.importantModules.get() || m.getCategory() != Categor.Visual && m.getCategory() != Categor.Display);
   }

   // ---------------------------------------------------------------- Grouped

   private void grouped(boolean shadow, ScaledResolution sr, float k) {
      Interface ui = this.mod.getModule(Interface.class);
      float offset = this.mod.positionOffset.getValue();
      float rowH = this.lineH() + this.mod.textHeight.getValue();
      float padX = 6.0F;
      boolean headers = this.mod.groupHeaders.get();
      float headH = headers ? 11.0F : 3.0F;
      float bottomPad = 3.0F;
      float right = sr.getScaledWidth() - 4.0F - offset;
      float top = 4.0F + offset;
      float y = top;
      float maxW = 0.0F;
      int count = 1;
      FontRenderer capFont = Fonts.interSemiBold.get(10.0F);
      for (Categor cat : Categor.values()) {
         List<Item> rows = new ArrayList<>();
         for (Item it : this.items.values()) {
            if (it.module.getCategory() == cat && it.p > 0.0F) {
               rows.add(it);
            }
         }

         if (rows.isEmpty()) {
            this.groupW.remove(cat);
            continue;
         }

         rows.sort((a, b) -> Float.compare(b.w, a.w));
         float sum = 0.0F;
         float widest = 0.0F;
         int live = 0;
         for (Item it : rows) {
            sum += smooth(it.p);
            widest = Math.max(widest, it.w + (headers || !this.mod.categoryDots.get() ? 0.0F : DOT_W));
            if (it.on) {
               live++;
            }
         }

         String title = cat.getName().toUpperCase();
         String cnt = String.valueOf(live);
         float headerW = headers
            ? capsWidth(capFont, title) + (this.mod.groupCount.get() ? 4.0F + capFont.getStringWidth(cnt) : 0.0F) + (this.mod.categoryDots.get() ? DOT_W : 0.0F)
            : 0.0F;
         float target = Math.max(headerW, widest) + padX * 2.0F;
         Float prev = this.groupW.get(cat);
         float gw = prev == null ? target : (shadow ? prev : approach(prev, target, k));
         this.groupW.put(cat, gw);
         maxW = Math.max(maxW, gw);
         float appear = Math.min(1.0F, sum);
         float ch = (headH + bottomPad) * appear + rowH * sum;
         float gx = right - gw;
         this.glass(gx, y, gw, ch, Math.min(this.mod.cardRadius.getValue(), ch / 2.0F), appear, shadow);
         int dot = this.dotColor(cat, ui, count);
         if (!shadow && headers && appear > 0.5F) {
            float ha = (appear - 0.5F) * 2.0F;
            float cy = y + 6.5F;
            float hx = right - padX;
            if (this.mod.groupCount.get()) {
               capFont.drawString(cnt, hx - capFont.getStringWidth(cnt), cy + MoonDraw.textOffset(10.0F), ColorUtil.swapAlpha(-1, 110.0F * ha));
               hx -= capFont.getStringWidth(cnt) + 4.0F;
            }

            float capW = capsWidth(capFont, title);
            drawCaps(capFont, title, hx - capW, cy + MoonDraw.textOffset(10.0F), ColorUtil.swapAlpha(-1, 125.0F * ha));
            if (this.mod.categoryDots.get()) {
               MoonDraw.disc(hx - capW - 3.5F - DOT_R, cy, DOT_R, new Color(ColorUtil.swapAlpha(dot, 255.0F * ha), true), this.pixel);
            }
         }

         float ry = y + headH * appear;
         for (Item it : rows) {
            float e = smooth(it.p);
            float cy = ry + rowH * e / 2.0F;
            float ta = clamp01((e - 0.5F) / 0.5F);
            if (!shadow && ta > 0.08F) {
               float textRight = right - padX;
               this.drawItem(it, textRight - it.w, cy, ta);
               if (!headers && this.mod.categoryDots.get()) {
                  MoonDraw.disc(textRight - it.w - 3.5F - DOT_R, cy, DOT_R, new Color(ColorUtil.swapAlpha(dot, 255.0F * ta), true), this.pixel);
               }
            }

            ry += rowH * e;
         }

         y += ch + this.mod.groupGap.getValue() * appear;
         count -= 2;
      }

      this.mod.lastListTop = top;
      this.mod.lastListHeight = Math.max(0.0F, y - top);
      this.mod.lastListWidth = maxW + 3.0F;
   }

   // ---------------------------------------------------------------- Flow

   private void flow(boolean shadow, ScaledResolution sr, float k) {
      Interface ui = this.mod.getModule(Interface.class);
      float offset = this.mod.positionOffset.getValue();
      float h = this.lineH() + this.mod.textHeight.getValue();
      float gap = this.mod.chipGap.getValue();
      float padX = 5.0F;
      float maxW = this.mod.flowWidth.getValue();
      float right = sr.getScaledWidth() - 4.0F - offset;
      float top = 4.0F + offset;
      boolean dots = this.mod.categoryDots.get();
      List<Item> live = new ArrayList<>();
      for (Item it : this.items.values()) {
         if (it.on) {
            live.add(it);
         }
      }

      // 同一分类排在一起，颜色成片；分类内按名字
      live.sort((a, b) -> {
         int c = Integer.compare(a.module.getCategory().ordinal(), b.module.getCategory().ordinal());
         return c != 0 ? c : a.module.getName().compareToIgnoreCase(b.module.getName());
      });
      float x = right;
      float y = top;
      float used = 0.0F;
      for (Item it : live) {
         float w = padX * 2.0F + (dots ? DOT_W : 0.0F) + it.w;
         if (x < right && right - x + w > maxW) {
            x = right;
            y += h + gap;
         }

         x -= w;
         it.cw = w;
         if (!it.placed) {
            it.x = x;
            it.y = y;
            it.placed = true;
         } else if (!shadow) {
            it.x = approach(it.x, x, k);
            it.y = approach(it.y, y, k);
         }

         used = Math.max(used, right - x);
         x -= gap;
      }

      float bottom = live.isEmpty() ? top : y + h;
      int count = 1;
      for (Item it : this.items.values()) {
         if (!it.placed || it.p <= 0.0F) {
            continue;
         }

         float a = smooth(it.p);
         this.glass(it.x, it.y, it.cw, h, Math.min(this.mod.cardRadius.getValue(), h / 2.0F), a, shadow);
         if (!shadow && a > 0.1F) {
            float cy = it.y + h / 2.0F;
            float tx = it.x + padX;
            if (dots) {
               int dot = this.dotColor(it.module.getCategory(), ui, count);
               MoonDraw.disc(tx + DOT_R, cy, DOT_R, new Color(ColorUtil.swapAlpha(dot, 255.0F * a), true), this.pixel);
               tx += DOT_W;
            }

            this.drawItem(it, tx, cy, a);
         }

         count -= 2;
      }

      this.mod.lastListTop = top;
      this.mod.lastListHeight = Math.max(0.0F, bottom - top);
      this.mod.lastListWidth = Math.max(used, 0.0F) + 3.0F;
   }

   // ---------------------------------------------------------------- 公共

   private void glass(float x, float y, float w, float h, float r, float a, boolean shadow) {
      if (!this.mod.backgroundValue.get() || a < 0.03F || w <= 0.5F || h <= 0.5F) {
         return;
      }

      Color c = shadow ? Color.BLACK : new Color(INK.getRed(), INK.getGreen(), INK.getBlue(), (int)(this.mod.glassAlpha.getValue() * a));
      ProgressBarWidget.fillRound(x, y, w, h, r, this.pixel, c, null, Float.MAX_VALUE);
   }

   private void drawItem(Item it, float x, float cy, float a) {
      boolean shadow = !this.mod.backgroundValue.get();
      float ty = cy + this.textOffset();
      this.draw(it.module.getName(), x, ty, ColorUtil.swapAlpha(-1, 255.0F * a), shadow);
      if (!it.tag.isEmpty()) {
         this.draw(it.tag, x + it.nameW + 3.5F, ty, ColorUtil.swapAlpha(-1, 120.0F * a), shadow);
      }
   }

   private int dotColor(Categor cat, Interface ui, int count) {
      if (this.mod.dotColor.is("Theme")) {
         return ColorUtil.swapAlpha(ui.color(count), 255.0F);
      }

      return switch (cat) {
         case Combat -> new Color(255, 120, 130).getRGB();
         case Movement -> new Color(120, 200, 255).getRGB();
         case Player -> new Color(160, 230, 150).getRGB();
         case Misc -> new Color(240, 200, 120).getRGB();
         case Visual -> new Color(200, 160, 255).getRGB();
         case Performance -> new Color(120, 230, 210).getRGB();
         default -> new Color(170, 180, 200).getRGB();
      };
   }

   float width(String s) {
      return this.font != null ? this.font.getStringWidth(s) : mc.font.width(s);
   }

   private float lineH() {
      return this.font != null ? this.font.getHeight() : mc.font.lineHeight;
   }

   private float textOffset() {
      return this.font != null ? MoonDraw.textOffset(this.mod.fontSize.getValue()) : -3.5F;
   }

   private void draw(String s, float x, float y, int color, boolean shadow) {
      if (this.font == null) {
         RenderUtil.drawVanillaString(mc.font, s, x, y, color, shadow);
      } else if (shadow) {
         this.font.drawStringWithShadow(s, x, y, color);
      } else {
         this.font.drawString(s, x, y, color);
      }
   }

   private static final float TRACK = 1.1F;

   private static float capsWidth(FontRenderer f, String s) {
      float w = 0.0F;
      for (int i = 0; i < s.length(); i++) {
         w += f.getStringWidth(String.valueOf(s.charAt(i))) + TRACK;
      }

      return Math.max(0.0F, w - TRACK);
   }

   /** 字距加宽的大写标题，逐字绘制。 */
   private static void drawCaps(FontRenderer f, String s, float x, float y, int color) {
      for (int i = 0; i < s.length(); i++) {
         String ch = String.valueOf(s.charAt(i));
         f.drawString(ch, x, y, color);
         x += f.getStringWidth(ch) + TRACK;
      }
   }

   private static float smooth(float t) {
      t = clamp01(t);
      return t * t * (3.0F - 2.0F * t);
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float approach(float cur, float target, float k) {
      float next = cur + (target - cur) * k;
      return Math.abs(target - next) < 0.05F ? target : next;
   }

   private static final class Item {
      final Module module;
      float p;
      boolean on;
      String tag = "";
      float nameW;
      float w;
      float x;
      float y;
      float cw;
      boolean placed;

      Item(Module module) {
         this.module = module;
      }

      private String rawTag;
      private Object measuredFont = this;

      void measure(ArrayListCards owner) {
         // 每帧三个 pass 都会调用：标签和字体都没变就沿用上次的结果（原先每次都 replaceAll 编译正则 + 测两次宽）
         String raw = this.module.getTag();
         Object font = owner.font == null ? (Object)mc.font : owner.font;
         if (raw != null && raw.equals(this.rawTag) && font == this.measuredFont) {
            return;
         }

         this.rawTag = raw;
         this.measuredFont = font;
         this.tag = raw == null ? "" : stripFormatting(raw).trim();
         this.nameW = owner.width(this.module.getName());
         this.w = this.nameW + (this.tag.isEmpty() ? 0.0F : 3.5F + owner.width(this.tag));
      }

      private static String stripFormatting(String s) {
         if (s.indexOf('§') < 0) {
            return s;
         }

         StringBuilder out = new StringBuilder(s.length());
         for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' && i + 1 < s.length()) {
               i++;
            } else {
               out.append(c);
            }
         }

         return out.toString();
      }
   }
}
