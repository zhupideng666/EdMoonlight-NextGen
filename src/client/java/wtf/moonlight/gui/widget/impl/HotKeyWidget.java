// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;

import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.ArrayListMod;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

public class HotKeyWidget extends Widget {
   ArrayListMod arrayListMod = Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class);

   public HotKeyWidget() {
      super("HotKeys");
      this.x = 0.2F;
      this.y = 0.5F;
   }

   @Override
   public boolean shouldRender() {
      return Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class).isEnabled()
         && Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class).renderMod.is("Hot Key");
   }

   @Override
   protected void updateSize() {
      FontRenderer font = this.arrayListMod.getFont();
      this.width = 90.0F;
      this.height = this.arrayListMod.hotkeysDisplay.get() ? 24.0F : 2.0F;
      for (Module module : INSTANCE.getModuleManager().getModules()) {
         module.getAnimation().setDirection(module.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
         if (module.isHidden() || this.arrayListMod.importantModules.get()
            && (module.getCategory() == Categor.Visual || module.getCategory() == Categor.Display)) {
            continue;
         }
         float output = (float)module.getAnimation().getOutput();
         if (output <= 0.0F) continue;
         String text = module.getName() + module.getTag();
         float textWidth = this.arrayListMod.fontMode.is("Minecraft") ? mc.font.width(text) : font.getStringWidth(text);
         this.width = Math.max(this.width, textWidth + 112.0F);
         this.height += output * 13.0F * this.arrayListMod.count.getValue();
      }
   }

   @Override
   public void render() {
      this.hotKeyRender(false);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      this.hotKeyRender(true);
   }

   private ArrayList<Module> getModuleArrayList(FontRenderer string) {
      // 每个模块只测一次宽度（原先在比较器里测，约 100 个模块排序时每帧 ~1200 次拼接 + 测宽，且三个 pass 各来一遍）
      boolean minecraft = this.arrayListMod.fontMode.is("Minecraft");
      ArrayList<Module> enabledMods = new ArrayList<>(INSTANCE.getModuleManager().getModules());
      java.util.IdentityHashMap<Module, Integer> widths = new java.util.IdentityHashMap<>(enabledMods.size() * 2);
      for (Module m : enabledMods) {
         String text = m.getName() + m.getTag();
         widths.put(m, minecraft ? mc.font.width(text) : string.getStringWidth(text));
      }

      enabledMods.sort((m1, m2) -> Integer.compare(widths.get(m2), widths.get(m1)));
      return enabledMods;
   }

   public void hotKeyRender(boolean shadow) {
      FontRenderer font = this.arrayListMod.getFont();
      ScaledResolution sr = new ScaledResolution(mc);
      int count = 0;
      int counts = 0;
      float hight = 13.0F;
      boolean flip = this.renderX <= sr.getScaledWidth() / 2.0F;
      int renderx;
      int rendery;
      if (this.arrayListMod.hotkeysDisplay.get()) {
         renderx = (int)this.renderX + (flip ? 60 : 17);
         rendery = (int)this.renderY + 24;
         int xOffset;
         if (flip) {
            xOffset = -43;
         } else {
            xOffset = 0;
         }

         if (!shadow) {
            RoundedUtil.drawRound(
               renderx - 15 + xOffset,
               rendery - 23,
               88.0F,
               13.0F,
               this.arrayListMod.radius.getValue().intValue(),
               this.arrayListMod.bgColor.is("Dark")
                  ? new Color(21, 21, 21, this.arrayListMod.bgAlpha.getValue().intValue())
                  : new Color(this.setting.bgColor(counts))
            );
         } else {
            RoundedUtil.drawRound(
               renderx - 15 + xOffset,
               rendery - 23,
               88.0F,
               13.0F,
               this.arrayListMod.radius.getValue().intValue(),
               this.arrayListMod.bgColor.is("Dark") ? Color.BLACK : new Color(this.setting.bgColor(counts))
            );
         }

         if (!shadow) {
            Fonts.interSemiBold.get(16.0F).drawStringWithShadow("HotKeys", (double)(renderx - 1 + xOffset), rendery - 18.5, -1);
            Fonts.Icon.get(22.0F).drawStringWithShadow("W", (double)(renderx - 14 + xOffset), rendery - 18.5, NeverLose.iconRGB);
         }
      } else {
         renderx = (int)this.renderX + 60;
         rendery = (int)this.renderY + 6;
      }

      for (Module module : this.getModuleArrayList(font)) {
         counts++;
         if (!this.arrayListMod.importantModules.get() || module.getCategory() != Categor.Visual && module.getCategory() != Categor.Display) {
            Animation moduleAnimation = module.getAnimation();
            moduleAnimation.setDirection(module.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
            if ((module.isEnabled() || !moduleAnimation.finished(Direction.BACKWARDS)) && !module.isHidden()) {
               String displayText = module.getName() + module.getTag();
               int x;
               if (flip) {
                  x = renderx - 38;
               } else {
                  int textWidth = this.arrayListMod.fontMode.is("Minecraft")
                     ? mc.font.width(displayText)
                     : font.getStringWidth(displayText);
                  x = renderx - textWidth + 52;
               }

               int y = rendery + count + 13;
               if (flip) {
                  RenderUtil.scaleStart(x, rendery + count + mc.font.lineHeight, (float)moduleAnimation.getOutput());
               } else {
                  RenderUtil.scaleStart(
                     x + (this.arrayListMod.fontMode.is("Minecraft") ? mc.font.width(displayText) : font.getStringWidth(displayText)),
                     rendery + count + mc.font.lineHeight,
                     (float)moduleAnimation.getOutput()
                  );
               }

               int textColor = ColorUtil.swapAlpha(this.setting.color(counts), 255.0F);
               int width = this.arrayListMod.fontMode.is("Minecraft")
                  ? mc.font.width(displayText) + 4
                  : font.getStringWidth(displayText) + 6;
               if (!shadow) {
                  RoundedUtil.drawRound(
                     x - 2,
                     rendery + count - 4,
                     width,
                     hight,
                     this.arrayListMod.radius.getValue().intValue(),
                     this.arrayListMod.bgColor.is("Dark")
                        ? new Color(21, 21, 21, this.arrayListMod.bgAlpha.getValue().intValue())
                        : new Color(this.setting.bgColor(counts))
                  );
               } else {
                  RoundedUtil.drawRound(
                     x - 2,
                     rendery + count - 4,
                     width,
                     hight,
                     this.arrayListMod.radius.getValue().intValue(),
                     this.arrayListMod.bgColor.is("Dark") ? Color.BLACK : new Color(this.setting.bgColor(counts))
                  );
               }

               int x1 = flip ? renderx - 58 : x + width + 2;
               if (!shadow) {
                  RoundedUtil.drawRound(
                     x1,
                     rendery + count - 4,
                     13.0F,
                     hight,
                     this.arrayListMod.radius.getValue().intValue(),
                     this.arrayListMod.bgColor.is("Dark")
                        ? new Color(21, 21, 21, this.arrayListMod.bgAlpha.getValue().intValue())
                        : new Color(this.setting.bgColor(counts))
                  );
               } else {
                  RoundedUtil.drawRound(
                     x1,
                     rendery + count - 4,
                     13.0F,
                     hight,
                     this.arrayListMod.radius.getValue().intValue(),
                     this.arrayListMod.bgColor.is("Dark") ? Color.BLACK : new Color(this.setting.bgColor(counts))
                  );
               }

               Categor category = module.getCategory();
               String icon = category != null ? category.getIcon() : "A";

               float xOffsetx = switch (icon.charAt(0)) {
                  case 'B' -> 2.95F;
                  case 'G' -> 1.0F;
                  default -> 2.0F;
               };
               if (this.arrayListMod.fontMode.is("Minecraft")) {
                  RenderUtil.drawVanillaShadow(mc.font, displayText, x + 1, y - hight - 1.0F, textColor);
                  if (this.arrayListMod.iconStyle.is("Categor")) {
                     Fonts.Icon.get(20.0F).drawStringWithShadow(icon, x1 + xOffsetx, y - hight + 1.0F, textColor);
                  } else {
                     Fonts.Icon.get(20.0F).drawStringWithShadow("X", x1 + 1.8, (double)(y - hight + 1.0F), textColor);
                  }
               } else {
                  float yOffset = 2 + switch (this.arrayListMod.fontSize.getValue().intValue()) {
                     case 10, 11, 12 -> 0;
                     case 13 -> 1;
                     default -> 2;
                     case 21, 22, 23, 24, 25 -> 4;
                  };
                  float textY = y - hight + (hight - this.arrayListMod.fontSize.getValue() + yOffset) / 2.0F;
                  font.drawStringWithShadow(displayText, (float)(x + 1), textY, textColor);
                  float iconY = y - hight + (hight - 10.0F) / 2.0F;
                  if (this.arrayListMod.iconStyle.is("Categor")) {
                     Fonts.Icon.get(20.0F).drawStringWithShadow(icon, x1 + xOffsetx, iconY, textColor);
                  } else {
                     Fonts.Icon.get(20.0F).drawStringWithShadow("X", x1 + 1.8, (double)(iconY - 1.0F), textColor);
                  }
               }

               RenderUtil.scaleEnd();
               count += (int)(moduleAnimation.getOutput() * (hight * this.arrayListMod.count.getValue()));
            }
         }
      }
   }
}
