package wtf.moonlight.module.impl.display;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Surge-NG（today.surge.module.impl.render.HUD.onRender2D）的 Arraylist，按同样的绘制顺序实现。
 * 每个模块一个 animationY：开启时以 fontHeight * 9 /s 涨到 fontHeight + gap，关闭时缩回 0；文字用 scissor 裁到当前行高。
 * 背景 = BlurBuffer.blurArea + 黑底（Surge Opacity），右侧 1px 竖线 / 第一行顶线为 HUD 色。
 * Hide Render Modules 对应 Important（跳过 Visual / Display）；Hide Suffixes 对应 Surge Suffix = None。
 * "Hope" 彩蛋（水印名为 Hope 时随机色）没搬。
 */
final class ArrayListSurge implements InstanceAccess {
   private static final Map<Module, float[]> ANIM = new IdentityHashMap<>();

   private ArrayListSurge() {
   }

   private static String start(ArrayListMod mod) {
      return switch (mod.surgeSuffix.getValue()) {
         case "Space" -> " ";
         case "Dash" -> " - ";
         case "Brackets" -> " (";
         case "Parenthesis" -> " [";
         default -> "";
      };
   }

   private static String end(ArrayListMod mod) {
      return switch (mod.surgeSuffix.getValue()) {
         case "Brackets" -> ")";
         case "Parenthesis" -> "]";
         default -> "";
      };
   }

   private static String sub(ArrayListMod mod, Module m) {
      if (mod.surgeSuffix.is("None")) {
         return "";
      }

      String tag = m.getTag();
      if (tag == null) {
         return "";
      }

      tag = tag.replaceAll("§.", "").trim();
      return tag.isEmpty() ? "" : start(mod) + tag + end(mod);
   }

   static void render(ArrayListMod mod, wtf.moonlight.util.render.ScaledResolution sr) {
      SurgeHud.Font font = SurgeHud.font();
      boolean sideLine = mod.surgeSideLine.get();
      boolean topLine = mod.surgeTopLine.get();
      boolean background = mod.backgroundValue.get();
      float height = mod.surgeGap.getValue() / 2.0F;
      float fontHeight = font.height();
      int screenWidth = sr.getScaledWidth();

  // ModuleSortThread：按 "名字 + 后缀" 的宽度从长到短
      List<Module> modules = new ArrayList<>(Client.INSTANCE.getModuleManager().getModules());
      Map<Module, Integer> widths = new IdentityHashMap<>();
      for (Module m : modules) {
         widths.put(m, font.width(m.getName() + sub(mod, m)));
      }

      modules.sort((a, b) -> Integer.compare(widths.get(b), widths.get(a)));
      float posY = 0.0F;
      float widest = 0.0F;
      int count = 0;
      for (Module m : modules) {
         float[] anim = ANIM.computeIfAbsent(m, k -> new float[]{0.0F});
         anim[0] = SurgeHud.approach(anim[0], m.isEnabled() ? fontHeight + height * 2.0F : 0.0F, fontHeight * 9.0F);
         float animationY = anim[0];
         if (!m.isEnabled() && animationY == 0.0F) {
            continue;
         }

         if (mod.importantModules.get() && (m.getCategory() == Categor.Visual || m.getCategory() == Categor.Display)) {
            continue;
         }

         if (m.isHidden()) {
            continue;
         }

         String name = m.getName();
         String sub = sub(mod, m);
         float offset = SurgeHud.smooth() ? -0.5F : 1.0F;
         float topLineOffset = topLine ? 1.0F : 0.0F;
         int color = SurgeHud.color(count);
         float width = font.width(name + sub) + (sideLine ? 4 : 2);
         float posX = screenWidth - width;
         if (background) {
            if (mod.surgeBlur.get()) {
               Draw2D.blur(posX - 1.0F, posY + topLineOffset, width + 1.0F, animationY, 0.0F, 1.0F);
            }

            RenderUtil.drawRect(posX - 1.0F, posY + topLineOffset, width + 1.0F, animationY, (int)mod.surgeOpacity.getValue().floatValue() << 24);
         }

         if (topLine && count == 0) {
            RenderUtil.drawRect(posX, posY, width, 1.0F, color);
         }

         if (sideLine) {
            RenderUtil.drawRect(screenWidth - 1.0F, posY, 1.0F, animationY, color);
         }

         Draw2D.pushClip(posX + offset, posY + topLineOffset, width + 5.0F, animationY, 0.0F);
         font.draw(name, posX + offset, posY + topLineOffset, color, true);
         if (!sub.isEmpty()) {
            font.draw(sub, posX + offset + font.width(name), posY + topLineOffset, mod.surgeSuffixColor.is("White") ? -1 : 0xFFAAAAAA, true);
         }

         Draw2D.popClip();
         widest = Math.max(widest, width + 1.0F);
         count++;
         posY += animationY;
      }

      mod.lastListTop = 0.0F;
      mod.lastListHeight = posY;
      mod.lastListWidth = widest;
   }
}
