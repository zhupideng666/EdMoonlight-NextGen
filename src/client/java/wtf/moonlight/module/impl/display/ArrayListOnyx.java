package wtf.moonlight.module.impl.display;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.m3.M3Color;

/**
 * OpenOnyx（openonyx.features.hud.ArrayListModule）的 ArrayList。
 * 行高 14、名字最长 140、Accent Bar 内边距 4 + 竖条 2、Pills 内边距 5 圆角 8、Text 无内边距；
 * 进出 250/200ms，行位置 100ms 跟随。配色为 Material 3 暗色（surface #141218 / onSurface #E6E0E9），Accent = Interface 主题色。
 * 字体 Google Sans Flex 没随源码提供，用 Inter Medium 11 / Regular 10（Moonlight 字号 22 / 20）。
 * shader=true：只画背景剪影（Text 样式没有背景）。
 */
final class ArrayListOnyx implements InstanceAccess {
   private static final float ROW = 14.0F;
   private static final float MAX_NAME = 140.0F;
   private static final float BAR = 2.0F;
   private static final Color SURFACE = new Color(0x14, 0x12, 0x18);
   private static final Color ON_SURFACE = new Color(0xE6, 0xE0, 0xE9);
   private static final Map<Module, Row> ROWS = new IdentityHashMap<>();
   private static long last;

   private ArrayListOnyx() {
   }

   private static final class Row {
      float alpha;
      float y;
      boolean placed;
      int index;
      float width;
      String name;
      String suffix;
   }

   // Product Sans 是随包字体里最接近 Google Sans 的
   private static FontRenderer nameFont() {
      return Fonts.psBold.get(21.0F);
   }

   private static FontRenderer suffixFont() {
      return Fonts.psRegular.get(20.0F);
   }

   private static boolean shown(ArrayListMod mod, Module module) {
      return module.isEnabled()
         && !module.isHidden()
         && module != mod
         && !(mod.importantModules.get() && (module.getCategory() == Categor.Visual || module.getCategory() == Categor.Display));
   }

   private static String suffix(ArrayListMod mod, Module module) {
      String tag = module.getTag();
      if (tag == null || tag.isEmpty()) {
         return null;
      }

      tag = tag.replace("§7", "").trim();
      if (tag.isEmpty()) {
         return null;
      }

      return mod.onyxLowercase.get() ? tag.toLowerCase(Locale.ROOT) : tag;
   }

   private static String trim(FontRenderer f, String s, float max) {
      if (f.getStringWidth(s) <= max) {
         return s;
      }

      String out = s;
      while (out.length() > 1 && f.getStringWidth(out + "...") > max) {
         out = out.substring(0, out.length() - 1);
      }

      return out + "...";
   }

   private static float pad(ArrayListMod mod) {
      return switch (mod.onyxStyle.getValue()) {
         case "Accent Bar" -> 4.0F;
         case "Pills" -> 5.0F;
         default -> 0.0F;
      };
   }

   private static float barWidth(ArrayListMod mod) {
      return mod.onyxStyle.is("Accent Bar") ? BAR : 0.0F;
   }

   private static float approach(float value, float target, float dt, float tau) {
      return value + (target - value) * (1.0F - (float)Math.exp(-dt / tau));
   }

   private static Color alpha(Color c, float a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, (int)(c.getAlpha() * a))));
   }

   private static double seconds() {
      return System.nanoTime() / 1.0E9;
   }

   private static Color rowColor(ArrayListMod mod, Interface ui, Module module, int index, int count) {
      return switch (mod.onyxColors.getValue()) {
         case "Static" -> mod.onyxColor.get();
         case "Fade" -> {
            double phase = seconds() * mod.onyxColorSpeed.getValue() + Math.toRadians(index * mod.onyxColorSpread.getValue());
            yield ColorUtil.interpolateColorC(mod.onyxFirst.get(), mod.onyxSecond.get(), (float)(Math.sin(phase) + 1.0) / 2.0F);
         }
         case "Gradient" -> ColorUtil.interpolateColorC(mod.onyxFirst.get(), mod.onyxSecond.get(), count <= 1 ? 0.0F : (float)index / (count - 1));
         case "Rainbow" -> {
            float hue = (float)((seconds() * 60.0 * mod.onyxColorSpeed.getValue() + index * mod.onyxColorSpread.getValue()) % 360.0);
            yield Color.getHSBColor((hue < 0.0F ? hue + 360.0F : hue) / 360.0F, 0.75F, 1.0F);
         }
         case "Category" -> Color.getHSBColor(module.getCategory().ordinal() * 67.0F % 360.0F / 360.0F, 0.7F, 1.0F);
         default -> new Color(ui.color(index));
      };
   }

   static void render(ArrayListMod mod, boolean shader, ScaledResolution sr) {
      Interface ui = mod.getModule(Interface.class);
      FontRenderer nf = nameFont();
      FontRenderer sf = suffixFont();
      float pad = pad(mod);
      float bar = barWidth(mod);
      float speed = Math.max(0.05F, mod.onyxSpeed.getValue());
      float rowStep = ROW + mod.onyxSpacing.getValue();
      if (!shader) {
         long now = System.currentTimeMillis();
         float dt = last == 0L ? 16.0F : Math.min(now - last, 100L);
         last = now;
         List<Module> visible = new ArrayList<>();
         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            boolean on = shown(mod, module);
            Row row = ROWS.get(module);
            if (on && row == null) {
               row = new Row();
               ROWS.put(module, row);
            }

            if (row == null) {
               continue;
            }

            if (on) {
               String name = mod.onyxLowercase.get() ? module.getName().toLowerCase(Locale.ROOT) : module.getName();
               row.name = trim(nf, name, MAX_NAME);
               row.suffix = suffix(mod, module);
               row.width = nf.getStringWidth(row.name) + (row.suffix == null ? 0.0F : 3.0F + sf.getStringWidth(row.suffix));
               visible.add(module);
            }

            // 进 250ms（ease out）/ 出 200ms
            row.alpha = approach(row.alpha, on ? 1.0F : 0.0F, dt * speed, on ? 70.0F : 55.0F);
            if (on && row.alpha > 0.995F) {
               row.alpha = 1.0F;
            }
         }

         ROWS.entrySet().removeIf(e -> !shown(mod, e.getKey()) && e.getValue().alpha < 0.01F);
         Comparator<Module> order = switch (mod.onyxSort.getValue()) {
            case "Shortest" -> Comparator.<Module>comparingDouble(m -> ROWS.get(m).width).thenComparing(Module::getName);
            case "Alphabetical" -> Comparator.comparing(Module::getName);
            default -> Comparator.<Module>comparingDouble(m -> -ROWS.get(m).width).thenComparing(Module::getName);
         };
         visible.sort(order);
         for (int i = 0; i < visible.size(); i++) {
            Row row = ROWS.get(visible.get(i));
            row.index = i;
            float target = i * rowStep;
            if (!row.placed) {
               row.y = target;
               row.placed = true;
            } else {
               row.y = approach(row.y, target, dt * speed, 30.0F);
            }
         }
      }

      int count = 0;
      for (Row row : ROWS.values()) {
         if (row.alpha > 0.5F) {
            count++;
         }
      }

      float screen = sr.getScaledWidth();
      float maxWidth = 0.0F;
      float bottom = 0.0F;
      boolean text = mod.onyxStyle.is("Text");
      String animation = mod.onyxAnimation.getValue();
      boolean slide = animation.startsWith("Slide");
      boolean fade = animation.endsWith("Fade");
      boolean scale = animation.equals("Scale");
      Iterator<Map.Entry<Module, Row>> it = ROWS.entrySet().iterator();
      while (it.hasNext()) {
         Map.Entry<Module, Row> entry = it.next();
         Row row = entry.getValue();
         if (row.alpha <= 0.001F || row.name == null) {
            continue;
         }

         float w = row.width + pad * 2.0F + bar;
         float x = screen - w;
         float y = row.y;
         float a = fade ? row.alpha : 1.0F;
         maxWidth = Math.max(maxWidth, w);
         bottom = Math.max(bottom, y + ROW);
         GlStateManager.pushMatrix();
         if (slide) {
            GlStateManager.translate((1.0F - row.alpha) * 14.0F, 0.0F, 0.0F);
         }

         if (scale) {
            float s = 0.9F + 0.1F * row.alpha;
            GlStateManager.translate(screen, y + 7.0F, 0.0F);
            GlStateManager.scale(s, s, 1.0F);
            GlStateManager.translate(-screen, -(y + 7.0F), 0.0F);
            a = row.alpha;
         }

         Color color = rowColor(mod, ui, entry.getKey(), row.index, count);
         if (shader) {
            if (!text && mod.backgroundValue.get()) {
               if (mod.onyxStyle.is("Pills")) {
                  RoundedUtil.drawRound(x, y, w, ROW, ROW / 2.0F, Color.BLACK);
               } else {
                  RenderUtil.drawRect(x, y, w, ROW, Color.BLACK.getRGB());
               }
            }
         } else {
            drawRow(mod, row, x, y, w, pad, bar, color, a, nf, sf);
         }

         GlStateManager.popMatrix();
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      mod.lastListTop = 0.0F;
      mod.lastListHeight = bottom;
      mod.lastListWidth = maxWidth;
   }

   private static void drawRow(ArrayListMod mod, Row row, float x, float y, float w, float pad, float bar, Color color, float a, FontRenderer nf, FontRenderer sf) {
      String style = mod.onyxStyle.getValue();
      Color nameColor;
      Color suffixColor;
      switch (style) {
         case "Accent Bar" -> {
            if (mod.backgroundValue.get()) {
               RenderUtil.drawRect(x, y, w, ROW, alpha(SURFACE, 0.55F * a).getRGB());
            }

            // 竖条贴在靠屏幕边的一侧
            RenderUtil.drawRect(x + w - bar, y, bar, ROW, alpha(color, a).getRGB());
            nameColor = ON_SURFACE;
            suffixColor = alpha(ON_SURFACE, 0.6F);
         }
         case "Pills" -> {
            // M3 tonal 容器：行颜色的 secondaryContainer（tone 30）+ onSecondaryContainer（tone 90），全圆角
            int seed = color.getRGB();
            float radius = ROW / 2.0F;
            if (mod.backgroundValue.get()) {
               RoundedUtil.drawRound(x, y, w, ROW, radius, alpha(new Color(M3Color.tone(seed, 30, 0.6)), a));
            }

            if (mod.onyxOutline.get()) {
               RoundedUtil.drawRoundOutline(x, y, w, ROW, radius, 0.5F, new Color(0, 0, 0, 0), alpha(new Color(M3Color.tone(seed, 60, 0.8)), a));
            }

            nameColor = new Color(M3Color.tone(seed, 90, 0.6));
            suffixColor = alpha(nameColor, 0.7F);
         }
         default -> {
            nameColor = color;
            suffixColor = alpha(color, 0.6F);
         }
      }

      if (a < 0.05F) {
         return;
      }

      float tx = x + pad;
      float ny = y + nf.getMiddleOfBox(ROW);
      float sy = y + sf.getMiddleOfBox(ROW);
      float nameWidth = nf.getStringWidth(row.name);
      if (style.equals("Text") && mod.onyxShadow.get()) {
         int shadow = ColorUtil.applyOpacity(new Color(0, 0, 0).getRGB(), 0.3F * a);
         nf.drawString(row.name, tx + 1.0F, ny + 1.0F, shadow);
         if (row.suffix != null) {
            sf.drawString(row.suffix, tx + nameWidth + 3.0F + 1.0F, sy + 1.0F, shadow);
         }
      }

      nf.drawString(row.name, tx, ny, alpha(nameColor, a).getRGB());
      if (row.suffix != null) {
         sf.drawString(row.suffix, tx + nameWidth + 3.0F, sy, alpha(suffixColor, a).getRGB());
      }
   }
}
