package wtf.moonlight.gui.widget.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.FluxHud;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.display.Watermark;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Flux-NG 的水印（HUD.onRender2D 的 Watermark 部分）和 TabGUI（today.flux.ui.hud.tabgui.TabGUI），逐行照搬。
 * - "Flux"：watermarkFont（arial 25 / 原版字体）在 (2, 2) 画名字，HUD 色带阴影；
 * - "Flux Icon"：(5, 5) 的 52×16 黑底（模糊）+ 顶部 1px HUD 色线 + icon.ttf 的 "k" + verdanab 20 的大写名字；名字更长时框跟着变宽。
 * TabGUI（Watermark → Flux TabGUI）：画在水印下方，方向键上下选分类、右键展开、回车/右键开关、左键收起。
 * 名字用 Interface 的 Client Name；Flux 的 "Hope" 彩蛋没搬。
 */
public final class FluxWatermarks implements InstanceAccess {
   public static final String[] STYLES = {"Flux", "Flux Icon"};
   private static final Categor[] CATEGORIES = {Categor.Combat, Categor.Movement, Categor.Player, Categor.Misc, Categor.Visual, Categor.Accessories, Categor.Display, Categor.Fun};
   private static int current;
   private static int moduleIndex;
   private static boolean expanded;
   private static float selectorAnimation = -1.0F;
   private static float moduleAnimation = -1.0F;
   private static float expandAnimationX = -1.0F;
   private static float expandAnimationY = -1.0F;

   private FluxWatermarks() {
   }

   public static boolean is(String style) {
      return "Flux".equals(style) || "Flux Icon".equals(style);
   }

   private static String name() {
      return Client.INSTANCE.getModuleManager().getModule(Interface.class).clientName.getValue();
   }

   private static boolean tabGui() {
      return Client.INSTANCE.getModuleManager().getModule(Watermark.class).fluxTabGui.get();
   }

   private static float iconWidth() {
      return Math.max(52.0F, 22.0F + FluxHud.verdanab20().getStringWidth(name().toUpperCase(Locale.ROOT)) + 4.0F);
   }

   public static void draw(String style) {
      int color = FluxHud.color(0);
      if (style.equals("Flux Icon")) {
         float w = iconWidth();
         Draw2D.blur(5.0F, 5.0F, w, 16.0F, 0.0F, 1.0F);
         RenderUtil.drawRect(5.0F, 4.0F, w, 1.0F, color);
         RenderUtil.drawRect(5.0F, 5.0F, w, 16.0F, 130 << 24);
         FluxHud.icon(20).drawString("k", 8.0F, 9.0F, 0xFFFFFFFF);
         FluxHud.verdanab20().drawString(name().toUpperCase(Locale.ROOT), 22.0F, 7.0F, 0xFFFFFFFF);
      } else {
         FluxHud.watermarkFont().draw(name(), 2.0F, 2.0F, color, true);
      }

      if (tabGui()) {
         renderTabGui(style.equals("Flux Icon"));
      }
   }

   /** {x, y, w, h}。 */
   public static float[] bounds(String style) {
      float[] box;
      if (style.equals("Flux Icon")) {
         box = new float[]{5.0F, 4.0F, iconWidth(), 17.0F};
      } else {
         FluxHud.Font f = FluxHud.watermarkFont();
         box = new float[]{2.0F, 2.0F, f.width(name()) + 1.0F, f.height()};
      }

      if (tabGui()) {
         float[] tab = tabBox(style.equals("Flux Icon"));
         float l = Math.min(box[0], tab[0]);
         float t = Math.min(box[1], tab[1]);
         float r = Math.max(box[0] + box[2], tab[0] + tab[2]);
         float b = Math.max(box[1] + box[3], tab[1] + tab[3]);
         box = new float[]{l, t, r - l, b - t};
      }

      return box;
   }

   // ---------------------------------------------------------------- TabGUI

   private static float[] start(boolean icon) {
      if (icon) {
         return new float[]{5.0F, 23.0F};
      }

      return FluxHud.smooth() ? new float[]{3.0F, 18.0F} : new float[]{2.0F, 13.0F};
   }

   private static float columnWidth() {
      return FluxHud.smooth() ? 54.0F : 58.0F;
   }

   private static float[] tabBox(boolean icon) {
      float[] s = start(icon);
      return new float[]{s[0], s[1], columnWidth(), CATEGORIES.length * 13.0F};
   }

   private static List<Module> modules(Categor category) {
      List<Module> list = new ArrayList<>(Client.INSTANCE.getModuleManager().getModulesByCategory(category));
      list.sort(Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
      return list;
   }

   private static void renderTabGui(boolean icon) {
      float[] s = start(icon);
      float startX = s[0];
      float startY = s[1];
      boolean mcFont = !FluxHud.smooth();
      float colW = columnWidth();
      selectorAnimation = FluxHud.timer(selectorAnimation, current * 13.0F, true);
      Draw2D.blur(startX, startY, colW, CATEGORIES.length * 13.0F, 0.0F, 1.0F);
      int hudCol = FluxHud.color(0);
      RenderUtil.drawRect(startX, startY, colW, CATEGORIES.length * 13.0F, 140 << 24);
      RenderUtil.drawRect(startX + 1.0F, startY + selectorAnimation + 2.0F, 1.5F, 9.0F, hudCol);
      FluxHud.Font font = FluxHud.font();
      float textX = startX + 3.0F + (mcFont ? 1.0F : 0.0F);
      float textY = startY + 1.0F + (mcFont ? 1.0F : 0.5F);
      for (int i = 0; i < CATEGORIES.length; i++) {
         font.draw("§7" + CATEGORIES[i].getName(), textX, textY + i * 13.0F, -1, true);
      }

      // 选中项：白字只在选择框里露出来
      Draw2D.pushClip(textX, startY + selectorAnimation, 54.0F, font.height() + 2.0F, 0.0F);
      for (int i = 0; i < CATEGORIES.length; i++) {
         font.draw(CATEGORIES[i].getName(), textX, textY + i * 13.0F, -1, true);
      }

      Draw2D.popClip();
      List<Module> modules = modules(CATEGORIES[current]);
      if (modules.isEmpty()) {
         return;
      }

      int width = 0;
      for (Module module : modules) {
         width = Math.max(font.width(module.getName()) + 5, width);
      }

      expandAnimationX = FluxHud.timer(expandAnimationX, width, expanded);
      expandAnimationY = FluxHud.timer(expandAnimationY, modules.size() * 13.0F, expanded);
      float x = startX + colW;
      float y = startY + current * 13.0F;
      float ex = Math.max(0.0F, expandAnimationX);
      float ey = Math.max(0.0F, expandAnimationY);
      if (ex <= 0.0F || ey <= 0.0F) {
         return;
      }

      Draw2D.blur(x, y, ex, ey, 0.0F, 1.0F);
      // StencilUtils：只在展开动画的矩形里画
      Draw2D.pushClip(x, y, ex, ey, 0.0F);
      RenderUtil.drawRect(x, y, width, modules.size() * 13.0F, 180 << 24);
      moduleAnimation = FluxHud.timer(moduleAnimation, moduleIndex * 13.0F, true);
      RenderUtil.drawRect(x, y + moduleAnimation, width, 12.0F, 120 << 24);
      for (int i = 0; i < modules.size(); i++) {
         Module m = modules.get(i);
         font.draw(m.getName(), x, y + i * 13.0F + 1.5F, m.isEnabled() ? 0xFFFFFFFF : 0xFFC0C0C0, true);
      }

      Draw2D.popClip();
   }

   /** TabGUI.onKey。返回 true 表示按键被 TabGUI 用掉。 */
   public static void onKey(int code) {
      List<Module> moduleList = modules(CATEGORIES[current]);
      if (!expanded) {
         if (code == GLFW.GLFW_KEY_DOWN && current < CATEGORIES.length - 1) {
            current++;
            expandAnimationX = 0.0F;
            expandAnimationY = 0.0F;
         }

         if (code == GLFW.GLFW_KEY_UP && current > 0) {
            current--;
            expandAnimationX = 0.0F;
            expandAnimationY = 0.0F;
         }

         if (code == GLFW.GLFW_KEY_RIGHT) {
            expanded = true;
            moduleIndex = 0;
            return;
         }
      }

      if (expanded) {
         if (code == GLFW.GLFW_KEY_DOWN && moduleList.size() > moduleIndex + 1) {
            moduleIndex++;
         }

         if (code == GLFW.GLFW_KEY_UP && moduleIndex > 0) {
            moduleIndex--;
         }

         if (code == GLFW.GLFW_KEY_LEFT) {
            expanded = false;
            moduleIndex = 0;
            return;
         }

         if ((code == GLFW.GLFW_KEY_RIGHT || code == GLFW.GLFW_KEY_ENTER) && moduleIndex < moduleList.size()) {
            moduleList.get(moduleIndex).toggle();
         }
      }
   }
}
