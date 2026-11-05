// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display;

import net.minecraft.ChatFormatting;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

/**
 * Xylitol（shop.xiaoda.gui.ui.modules.ModuleList）的 ArrayList，逐行照搬绘制。
 * 字体 arial16 = Fonts.xylitol 16；HUD.color(count) → Interface color(count)；
 * HUD 的 Arraylist-* 设置对应 ArrayListMod 里只在 Xylitol 样式显示的值（Important 复用已有开关）。
 * shader=true 对应 Xylitol 的 EventShader（blur）：只画背景剪影。
 */
final class ArrayListXylitol implements InstanceAccess {
   private ArrayListXylitol() {
   }

   private static FontRenderer arial16() {
      return Fonts.xylitol.get(16.0F);
   }

   // Important：Xylitol 跳过 Render 分类，对应这里的 Visual / Display
   private static boolean skip(ArrayListMod mod, Module module) {
      return module.isHidden() || mod.importantModules.get() && (module.getCategory() == Categor.Visual || module.getCategory() == Categor.Display);
   }

   // formatModule：去空格 + 灰色后缀（后缀取 Moonlight 的 tag，去掉 Suffix 样式自带的前缀）
   private static String formatModule(Module module) {
      String name = module.getName().replaceAll(" ", "");
      String suffix = module.getTag();
      if (suffix == null || suffix.isEmpty()) {
         return name;
      }

      suffix = suffix.replace("§7", "").trim();
      return String.format("%s %s%s", name, ChatFormatting.GRAY, suffix);
   }

   static void render(ArrayListMod mod, boolean shader, ScaledResolution sr) {
      FontRenderer font = arial16();
      Interface setting = mod.getModule(Interface.class);
      List<Module> modules = new ArrayList<>(Client.INSTANCE.getModuleManager().getModules());
      // 原版比较器反编译后是常量（只量第一个模块），本意是按宽度从长到短
      modules.sort((a, b) -> Float.compare(font.getStringWidth(formatModule(b)), font.getStringWidth(formatModule(a))));
      double yOffset = 0.0;
      int count = 0;
      float maxWidth = 0.0F;
      boolean scaleIn = mod.xylitolAnimation.is("ScaleIn");

      for (Module module : modules) {
         if (skip(mod, module)) {
            continue;
         }

         Animation moduleAnimation = module.getAnimation();
         if (!shader) {
            moduleAnimation.setDirection(module.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
         }

         if (!module.isEnabled() && moduleAnimation.finished(Direction.BACKWARDS)) {
            continue;
         }

         String displayText = formatModule(module);
         double textWidth = font.getStringWidth(displayText);
         double xValue = sr.getScaledWidth() - 10;
         boolean flip = xValue <= sr.getScaledWidth() / 2.0F;
         double x = flip ? xValue : sr.getScaledWidth() - (textWidth + 3.0);
         float alphaAnimation = 1.0F;
         double y = yOffset + 4.0;
         double heightVal = mod.xylitolHeight.getValue() + 1.0;
         if (mod.xylitolAnimation.is("MoveIn")) {
            if (flip) {
               x -= Math.abs((moduleAnimation.getOutput() - 1.0) * (sr.getScaledWidth() - (2.0 - textWidth)));
            } else {
               x += Math.abs((moduleAnimation.getOutput() - 1.0) * (2.0 + textWidth));
            }
         } else if (scaleIn) {
            RenderUtil.scaleStart(
               (float)(x + font.getStringWidth(displayText) / 2.0F), (float)(y + heightVal / 2.0 - font.getHeight() / 2.0F), (float)moduleAnimation.getOutput()
            );
            alphaAnimation = (float)moduleAnimation.getOutput();
         }

         if (shader) {
            // EventShader：纯黑背景剪影
            if (mod.backgroundValue.get()) {
               Gui.drawRect2((float)(x - 2.0), (float)(y - 3.0), font.getStringWidth(displayText) + 5, (float)heightVal, new Color(0, 0, 0).getRGB());
            }
         } else {
            if (mod.backgroundValue.get()) {
               Gui.drawRect2(
                  (float)(x - 2.0),
                  (float)(y - 3.0),
                  font.getStringWidth(displayText) + 5,
                  (float)heightVal,
                  ColorUtil.applyOpacity(new Color(20, 20, 20), mod.xylitolBgAlpha.getValue() * alphaAnimation).getRGB()
               );
            }

            if (mod.xylitolHLine.get()) {
               Gui.drawRect2(sr.getScaledWidth() - 1.0F, (float)(y - 3.0), 1.0, (float)heightVal, setting.color(count));
            }

            int textcolor = setting.color(count);
            // 字体渲染器把 alpha=0 当作不透明，透明度很低时跳过文字
            if (alphaAnimation >= 0.05F) {
               font.drawStringWithShadow(
                  displayText, (float)x, (float)(y - 1.0 + font.getMiddleOfBox((float)heightVal)), ColorUtil.applyOpacity(textcolor, alphaAnimation)
               );
            }
         }

         if (scaleIn) {
            RenderUtil.scaleEnd();
         }

         maxWidth = Math.max(maxWidth, (float)textWidth);
         yOffset += moduleAnimation.getOutput() * heightVal;
         count++;
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      // HUD 编辑器用的列表范围
      mod.lastListTop = 1.0F;
      mod.lastListHeight = (float)yOffset;
      mod.lastListWidth = maxWidth + 3.0F;
   }
}
