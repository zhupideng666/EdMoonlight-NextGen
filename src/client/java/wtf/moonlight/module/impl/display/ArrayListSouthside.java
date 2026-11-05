package wtf.moonlight.module.impl.display;

import java.awt.Color;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.EnumChatFormatting;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Southside（dev.diona.southside.gui.hud.ArrayListHud）的 ArrayList，逐行照搬绘制。
 * 字号 20×0.3×scale（WQY 微米黑），行高 = 字高 + 10×0.3×scale，背景向左多 7×0.3×scale、颜色 (32,32,32,100)；
 * 每行 x / y 是 BezierUtil(3)：开着的模块排到自己的行，关掉的滑到右边 110×0.3×scale 外并回到顶部。
 * 颜色 Custom/Rainbow/LightRainbow/Astolfo/Weird/Valentine 照搬（maybeY 用行中线）；Custom 的 ChromaJS 色阶按 RGB 插值。
 * No Render Modules 对应 Important（跳过 Visual / Display），Scale 默认取 Southside 默认配置里的 1.5。
 */
final class ArrayListSouthside implements InstanceAccess {
   private static final Map<Module, Row> ROWS = new IdentityHashMap<>();

   private ArrayListSouthside() {
   }

   private static float ease(float t) {
      t = 1.0F - Math.max(0.0F, Math.min(1.0F, t));
      float tt = t * t;
      float ttt = tt * t;
      return 1.0F - (3.0F * 0.01F * ttt - 6.0F * 0.01F * tt + 3.0F * 0.01F * t + ttt);
   }

   private static final class Bezier {
      float from;
      float to;
      long start;

      void update(float target) {
         if (this.to != target) {
            this.from = this.get();
            this.to = target;
            this.start = System.currentTimeMillis();
         }
      }

      void set(float value) {
         this.from = this.to = value;
      }

      float get() {
         return this.from + (this.to - this.from) * ease((System.currentTimeMillis() - this.start) / 1000.0F * 3.0F);
      }
   }

   private static final class Row {
      final Bezier x = new Bezier();
      final Bezier y = new Bezier();
   }

   private static FontRenderer font(float px) {
      return Fonts.wqy.get(Math.max(4.0F, Math.round(px * 4.0F) / 2.0F));
   }

   private static boolean shown(ArrayListMod mod, Module module) {
      return module.isEnabled()
         && !module.isHidden()
         && !(mod.importantModules.get() && (module.getCategory() == Categor.Visual || module.getCategory() == Categor.Display));
   }

   private static String suffix(Module module) {
      String tag = module.getTag();
      return tag == null ? "" : tag.replace("§7", "").trim();
   }

   /** ModuleManager.format：名字 + 灰色后缀。 */
   private static String format(Module module) {
      String s = suffix(module);
      return s.isEmpty() ? module.getName() : module.getName() + " " + EnumChatFormatting.GRAY + s;
   }

   private static String formatRaw(Module module) {
      String s = suffix(module);
      return s.isEmpty() ? module.getName() : module.getName() + " " + s;
   }

   private static double pingPong(double offset) {
      if (offset > 1.0) {
         double left = offset % 1.0;
         long off = (long)offset;
         offset = off % 2L == 0L ? left : 1.0 - left;
      }

      return offset;
   }

   private static int gradient(Color a, Color b, double offset) {
      double t = pingPong(offset);
      double inv = 1.0 - t;
      return new Color((int)(a.getRed() * inv + b.getRed() * t), (int)(a.getGreen() * inv + b.getGreen() * t), (int)(a.getBlue() * inv + b.getBlue() * t)).getRGB();
   }

   private static int rainbow(ArrayListMod mod, int speed, int offset, float s) {
      float hue = (float)((System.currentTimeMillis() / 10L * mod.southsideSpeed.getValue().doubleValue() + offset) % speed);
      return Color.getHSBColor(hue / speed, s, 1.0F).getRGB();
   }

   private static int color(ArrayListMod mod, float maybeY) {
      double t = Math.abs(System.currentTimeMillis() / 100.0 * mod.southsideSpeed.getValue().doubleValue()) / 100.0 + maybeY / 50.0;
      return switch (mod.southsideColor.getValue()) {
         case "Custom" -> ColorUtil.interpolateColorC(mod.southsideColorA.get(), mod.southsideColorB.get(), (float)Math.max(0.0, Math.min(1.0, pingPong(t)))).getRGB();
         case "LightRainbow" -> rainbow(mod, 6000, (int)(maybeY * 30.0F), 0.55F);
         case "Astolfo" -> gradient(new Color(255, 60, 234), new Color(27, 179, 255), t);
         case "Weird" -> gradient(new Color(128, 171, 255), new Color(160, 72, 255), t);
         case "Valentine" -> gradient(new Color(255, 129, 202), new Color(255, 15, 0), t);
         default -> rainbow(mod, 6000, (int)(maybeY * 30.0F), 0.85F);
      };
   }

   static void render(ArrayListMod mod, boolean shader, ScaledResolution sr) {
      float scale = mod.southsideScale.getValue();
      float k = 0.3F * scale;
      FontRenderer font = font(20.0F * k);
      float fontHeight = font.getHeight();
      float rowHeight = fontHeight + 10.0F * k;
      float pad = 7.0F * k;
      float right = sr.getScaledWidth();
      List<Module> enabled = new ArrayList<>();
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         if (shown(mod, module)) {
            enabled.add(module);
         }
      }

      enabled.sort((a, b) -> Float.compare(font.getStringWidth(formatRaw(b)), font.getStringWidth(formatRaw(a))));
      float moduleY = 0.0F;
      float maxWidth = 0.0F;
      for (Module module : enabled) {
         Row row = ROWS.get(module);
         if (row == null) {
            // 第一次出现：从右边滑进来
            row = new Row();
            row.x.set(110.0F * k);
            row.y.set(moduleY);
            ROWS.put(module, row);
         }

         if (!shader) {
            row.y.update(moduleY);
            row.x.update(0.0F);
         }

         maxWidth = Math.max(maxWidth, draw(mod, module, row, right, font, rowHeight, pad, shader));
         moduleY += rowHeight;
      }

      for (Map.Entry<Module, Row> entry : new ArrayList<>(ROWS.entrySet())) {
         if (shown(mod, entry.getKey())) {
            continue;
         }

         Row row = entry.getValue();
         if (!shader) {
            row.y.update(0.0F);
            row.x.update(110.0F * k);
         }

         if (row.x.get() >= 100.0F * k) {
            if (!shader && row.x.get() >= 110.0F * k - 0.01F) {
               ROWS.remove(entry.getKey());
            }

            continue;
         }

         draw(mod, entry.getKey(), row, right, font, rowHeight, pad, shader);
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      mod.lastListTop = 0.0F;
      mod.lastListHeight = moduleY;
      mod.lastListWidth = maxWidth;
   }

   private static float draw(ArrayListMod mod, Module module, Row row, float right, FontRenderer font, float rowHeight, float pad, boolean shader) {
      float moduleWidth = font.getStringWidth(formatRaw(module));
      float xPos = right + row.x.get() - moduleWidth;
      float yPos = row.y.get();
      if (mod.backgroundValue.get()) {
         RenderUtil.drawRect(xPos - pad, yPos, moduleWidth + pad, rowHeight, shader ? Color.BLACK.getRGB() : new Color(32, 32, 32, 100).getRGB());
      }

      if (!shader) {
         float maybeY = yPos + rowHeight / 2.0F + 0.3F * mod.southsideScale.getValue();
         font.drawString(format(module), xPos - 2.0F * 0.3F * mod.southsideScale.getValue(), maybeY - font.getHeight() / 2.0F, color(mod, maybeY));
      }

      return moduleWidth + pad;
   }
}
