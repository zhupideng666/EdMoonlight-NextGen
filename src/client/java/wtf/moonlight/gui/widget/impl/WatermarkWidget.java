// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;

import net.minecraft.client.Minecraft;

import java.awt.Color;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.display.Watermark;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RoundedUtil;

public class WatermarkWidget extends Widget {
   private final DateFormat dateFormat = new SimpleDateFormat("hh:mm a");

   public WatermarkWidget() {
      super("Watermark");
      this.x = 2.0F;
      this.y = 4.0F;
   }

   @Override
   public void render() {
      this.renderWatermark(false);
      String clientName = this.setting.clientName.getValue();
      FontRenderer titleFont = Fonts.MuseBold.get(20.0F);
      FontRenderer info = Fonts.interSemiBold.get(16.0F);
      FontRenderer iconfont = Fonts.nursultan.get(18.0F);
      Watermark watermarkModule = Client.INSTANCE.getModuleManager().getModule(Watermark.class);
      boolean showUser = watermarkModule.nlOptions.isEnabled("User");
      boolean showFPS = watermarkModule.nlOptions.isEnabled("FPS");
      boolean showTime = watermarkModule.nlOptions.isEnabled("Time");
      float totalWidth = 2 + titleFont.getStringWidth(clientName) + 8;
      boolean hasInfoSection = showUser || showFPS || showTime;
      if (hasInfoSection) {
         totalWidth += 6.0F;
         float infoSectionWidth = 0.0F;
         if (showUser) {
            infoSectionWidth += iconfont.getStringWidth("W ") + info.getStringWidth(mc.player.getName().getString());
         }

         if (showFPS) {
            if (showUser) {
               infoSectionWidth += 6.0F;
            }

            infoSectionWidth += iconfont.getStringWidth("X ") + info.getStringWidth(mc.getFps() + "fps");
         }

         if (showTime) {
            if (showUser || showFPS) {
               infoSectionWidth += 6.0F;
            }

            infoSectionWidth += iconfont.getStringWidth("V ") + info.getStringWidth(this.dateFormat.format(new Date()));
         }

         totalWidth += infoSectionWidth + 6.0F;
      }

      this.width = totalWidth;
      this.height = Fonts.interRegular.get(20.0F).getHeight() + 3;
   }

   @Override
   public void onShader(Shader2DEvent event) {
      this.renderWatermark(true);
   }

   public void renderWatermark(boolean shadow) {
      String clientName = this.setting.clientName.getValue();
      String displayName = clientName.isEmpty() ? "NL" : clientName;
      Watermark watermarkModule = Client.INSTANCE.getModuleManager().getModule(Watermark.class);
      boolean showUser = watermarkModule.nlOptions.isEnabled("User");
      boolean showFPS = watermarkModule.nlOptions.isEnabled("FPS");
      boolean showTime = watermarkModule.nlOptions.isEnabled("Time");
      FontRenderer titleFont = Fonts.MuseBold.get(20.0F);
      FontRenderer info = Fonts.interSemiBold.get(16.0F);
      FontRenderer iconfont = Fonts.nursultan.get(18.0F);
      String userIcon = "W ";
      String fpsIcon = "X ";
      String timeIcon = "V ";
      int bgY = (int)(this.renderY + 0.5);
      int textY = (int)(this.renderY + 5.5);
      float clientNameWidth = titleFont.getStringWidth(displayName) + 8;
      float infoSectionWidth = 0.0F;
      boolean hasInfoSection = showUser || showFPS || showTime;
      if (hasInfoSection) {
         if (showUser) {
            infoSectionWidth += iconfont.getStringWidth(userIcon) + info.getStringWidth(mc.player.getName().getString());
         }

         if (showFPS) {
            if (showUser) {
               infoSectionWidth += 6.0F;
            }

            infoSectionWidth += iconfont.getStringWidth(fpsIcon) + info.getStringWidth(mc.getFps() + "fps");
         }

         if (showTime) {
            if (showUser || showFPS) {
               infoSectionWidth += 6.0F;
            }

            infoSectionWidth += iconfont.getStringWidth(timeIcon) + info.getStringWidth(this.dateFormat.format(new Date()));
         }

         infoSectionWidth += 6.0F;
      }

      if (!shadow) {
         RoundedUtil.drawRound(
            this.renderX + 2.0F, bgY, clientNameWidth, Fonts.interRegular.get(20.0F).getHeight() + 2, 4.0F, ColorUtil.applyOpacity(NeverLose.bgColor, 1.0F)
         );
         titleFont.drawOutlinedString(displayName, this.renderX + 6.0F, textY - 1, NeverLose.textRGB, NeverLose.outlineTextRGB);
         if (hasInfoSection) {
            RoundedUtil.drawRound(
               this.renderX + 2.0F + clientNameWidth + 6.0F,
               bgY,
               infoSectionWidth,
               Fonts.interRegular.get(20.0F).getHeight() + 2,
               4.0F,
               ColorUtil.applyOpacity(NeverLose.bgColor, 1.0F)
            );
            float currentX = this.renderX + 2.0F + clientNameWidth + 6.0F + 6.0F;
            if (showUser) {
               iconfont.drawString(userIcon, (double)currentX, textY + 0.5, NeverLose.iconRGB);
               info.drawString(mc.player.getName(), currentX + iconfont.getStringWidth(userIcon) - 6.0F, (float)textY, NeverLose.textRGB);
               currentX += iconfont.getStringWidth(userIcon) + info.getStringWidth(mc.player.getName().getString());
            }

            if (showFPS) {
               if (showUser) {
                  currentX += 6.0F;
               }

               iconfont.drawString(fpsIcon, (double)currentX, textY + 0.5, NeverLose.iconRGB);
               info.drawString(mc.getFps() + "fps", currentX + iconfont.getStringWidth(fpsIcon) - 6.0F, (float)textY, NeverLose.textRGB);
               currentX += iconfont.getStringWidth(fpsIcon) + info.getStringWidth(mc.getFps() + "fps");
            }

            if (showTime) {
               if (showUser || showFPS) {
                  currentX += 6.0F;
               }

               String times = this.dateFormat.format(new Date());
               iconfont.drawString(timeIcon, (double)currentX, textY + 0.5, NeverLose.iconRGB);
               info.drawString(times, currentX + iconfont.getStringWidth(timeIcon) - 6.0F, (float)textY, NeverLose.textRGB);
            }
         }
      } else {
         RoundedUtil.drawRound(
            this.renderX + 2.0F, bgY, clientNameWidth, Fonts.interRegular.get(20.0F).getHeight() + 2, 4.0F, ColorUtil.applyOpacity(Color.BLACK, 1.0F)
         );
         if (hasInfoSection) {
            RoundedUtil.drawRound(
               this.renderX + 2.0F + clientNameWidth + 6.0F,
               bgY,
               infoSectionWidth,
               Fonts.interRegular.get(20.0F).getHeight() + 2,
               4.0F,
               ColorUtil.applyOpacity(Color.BLACK, 1.0F)
            );
         }
      }
   }

   /** 水印改由 HUD 编辑器的 Watermark 实例绘制（样式 NeverLose 时调用 drawAt），这里不再自己渲染。 */
   @Override
   public boolean shouldRender() {
      return false;
   }

   /** 在 (x, y) 处绘制 NeverLose 样式；返回尺寸 {w, h}。renderX/Y 只在这次绘制中使用。 */
   public float[] drawAt(float x, float y, boolean shadow) {
      this.renderX = x - 2.0F;
      this.renderY = y - 0.5F;
      if (shadow) {
         this.renderWatermark(true);
      } else {
         this.render();
      }

      return new float[]{this.width, this.height};
   }

   /** 测量尺寸（不绘制）。 */
   public float[] measure() {
      return new float[]{Math.max(20.0F, this.width), Math.max(10.0F, this.height)};
   }
}
