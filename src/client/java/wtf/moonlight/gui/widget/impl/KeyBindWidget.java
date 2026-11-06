package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RoundedUtil;

public class KeyBindWidget extends Widget {
   private wtf.moonlight.module.impl.display.KeyBindHud hud() {
      return INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.KeyBindHud.class);
   }

   public KeyBindWidget() {
      super("Key Bind");
      this.x = 0.0F;
      this.y = 0.0F;
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("keybind")) {
         return;
      }

      if (this.hud().mode.is("Type 1")) {
         RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, 4.0F, new Color(this.setting.bgColor(), true));
      }
   }

   @Override
   public void render() {
      // Lua 脚本样式（hud.style("keybind", ...)）
      if (wtf.moonlight.script.HudStyles.drawWidget("keybind", this, wtf.moonlight.script.HudStyleData::keybind)) {
         return;
      }

      if (this.hud().mode.is("Type 1")) {
         float posX = this.renderX;
         float posY = this.renderY;
         float fontSize = 13.0F;
         float padding = 5.0F;
         float iconSizeX = 10.0F;
         String name = "HotKeys";
         RoundedUtil.drawRound(posX, posY, this.width, this.height, 4.0F, new Color(this.setting.bgColor(), true));
         // 标题与下方条目左对齐（原先按 width/2-22 居中，列表变宽时标题会漂移）
         Fonts.interMedium.get(fontSize).drawString(name, posX + padding, posY + padding + 0.5F + 2.0F, -1);
         float imagePosX = posX + this.width - iconSizeX - padding;
         Fonts.nursultan.get(fontSize).drawString("C", imagePosX + 2.0F, posY + 7.0F + 2.0F, this.setting.color());
         posY += Fonts.interMedium.get(fontSize).getHeight() + padding * 2.0F;
         float maxWidth = Fonts.interMedium.get(fontSize).getStringWidth(name) + padding * 2.0F;
         float localHeight = Fonts.interMedium.get(fontSize).getHeight() + padding * 2.0F;
         RoundedUtil.drawRound(posX + 0.5F, posY, this.width - 1.0F, 1.25F, 3.0F, new Color(ColorUtil.darker(this.setting.color(), 0.4F)));
         posY += 3.0F;

         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getAnimation().getOutput() > 0.0 && module.getKeyBind() != 0) {
               String nameText = module.getName();
               float nameWidth = Fonts.interMedium.get(fontSize).getStringWidth(nameText);
               String bindText = "[" + Keyboard.getKeyName(module.getKeyBind()) + "]";
               float bindWidth = Fonts.interMedium.get(fontSize).getStringWidth(bindText);
               float localWidth = nameWidth + bindWidth + padding * 3.0F;
               double rowAlpha = module.getAnimation().getOutput();
               // 字体渲染器把 alpha=0 当作不透明，收起最后几帧跳过文字以免闪烁；按键名用次级灰度，和模块名区分层级
               if (rowAlpha > 0.05) {
                  Fonts.interMedium
                     .get(fontSize)
                     .drawString(nameText, posX + padding, posY + 0.5F + 2.0F, new Color(255, 255, 255, (int)(255.0 * rowAlpha)).getRGB());
                  Fonts.interMedium
                     .get(fontSize)
                     .drawString(
                        bindText, posX + this.width - padding - bindWidth, posY + 0.5F + 2.0F, new Color(255, 255, 255, (int)(150.0 * rowAlpha)).getRGB()
                     );
               }
               if (localWidth > maxWidth) {
                  maxWidth = localWidth;
               }

               posY += (float)((Fonts.interMedium.get(fontSize).getHeight() + padding) * module.getAnimation().getOutput());
               localHeight += (float)((Fonts.interMedium.get(fontSize).getHeight() + padding) * module.getAnimation().getOutput());
            }
         }

         this.width = Math.max(maxWidth, 80.0F);
         this.height = localHeight + 2.5F;
      }
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled();
   }
}
