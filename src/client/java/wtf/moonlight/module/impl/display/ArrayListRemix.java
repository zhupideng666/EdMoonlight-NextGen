package wtf.moonlight.module.impl.display;

import java.awt.Color;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.remix.RemixHud;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * Remix (NTE 1.0-SNAPSHOT) 的 ModuleList，照搬 cn.remix.module.impl.render.ModuleList：
 * Exhibition 20 号字、驼峰名拆成空格 + 灰色后缀，按宽度从长到短，每个模块透明度 0..1 动画并从右侧滑入；
 * 无背景；颜色跟主题色（逐行偏移），开 Remix RGB 时每行 HSB 彩虹（4 秒一圈，行间错 110ms）；行距 = 字高 + Remix Spacing。
 * Important 对应 Remix 的 Only Important（跳过 Visual / Display）。
 */
final class ArrayListRemix implements InstanceAccess {
   private static final Map<Module, float[]> ANIM = new IdentityHashMap<>();
   private static long lastFrame;

   private ArrayListRemix() {
   }

   private static String name(Module m) {
      return m.getName().replaceAll("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ");
   }

   private static String tag(Module m) {
      String tag = m.getTag();
      if (tag == null) {
         return "";
      }

      tag = tag.replaceAll("§.", "").trim();
      return tag.isEmpty() ? "" : " " + tag;
   }

   private static int rgb(int index) {
      long phase = Math.floorMod(System.currentTimeMillis() - index * 110L, 4000L);
      return Color.HSBtoRGB(phase / 4000.0F, 1.0F, 1.0F);
   }

   static void render(ArrayListMod mod, wtf.moonlight.util.render.ScaledResolution sr) {
      FontRenderer font = RemixHud.exhibition(20.0F);
      long now = System.currentTimeMillis();
      float dt = lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - lastFrame) / 1000.0F);
      lastFrame = now;
      List<Module> modules = new ArrayList<>();
      Map<Module, Float> widths = new IdentityHashMap<>();
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         float[] anim = ANIM.computeIfAbsent(m, k -> new float[]{0.0F});
         float target = m.isEnabled() ? 1.0F : 0.0F;
         anim[0] = anim[0] < target ? Math.min(target, anim[0] + dt * 5.0F) : Math.max(target, anim[0] - dt * 5.0F);
         if (m.isHidden() || anim[0] <= 0.01F) {
            continue;
         }

         if (mod.importantModules.get() && (m.getCategory() == Categor.Visual || m.getCategory() == Categor.Display)) {
            continue;
         }

         modules.add(m);
         widths.put(m, (float)font.getStringWidth(name(m) + tag(m)));
      }

      modules.sort((a, b) -> {
         int c = Float.compare(widths.get(b), widths.get(a));
         return c != 0 ? c : a.getName().compareTo(b.getName());
      });
      float maxWidth = 0.0F;
      for (Module m : modules) {
         maxWidth = Math.max(maxWidth, widths.get(m));
      }

      float listWidth = maxWidth + 4.0F;
      float right = sr.getScaledWidth();
      float offsetY = 0.0F;
      float lineHeight = font.getHeight() + mod.remixSpacing.getValue();
      int index = 0;
      for (Module m : modules) {
         float alpha = easeOut(ANIM.get(m)[0]);
         String name = name(m);
         String tag = tag(m);
         float textWidth = widths.get(m);
         float x = right - textWidth + (1.0F - alpha) * (listWidth + 10.0F) - 2.0F;
         int color = mod.remixRgb.get() ? rgb(index) : RemixHud.color(index, 255);
         RemixHud.text(font, name, x, offsetY, RemixHud.alpha(color | 0xFF000000, alpha));
         if (!tag.isEmpty()) {
            RemixHud.text(font, tag, x + font.getStringWidth(name), offsetY, RemixHud.alpha(0xFFAAAAAA, alpha));
         }

         offsetY += lineHeight * alpha;
         index++;
      }

      mod.lastListTop = 0.0F;
      mod.lastListHeight = Math.max(font.getHeight(), offsetY);
      mod.lastListWidth = listWidth;
   }

   private static float easeOut(float t) {
      float inv = 1.0F - t;
      return 1.0F - inv * inv * inv;
   }
}
