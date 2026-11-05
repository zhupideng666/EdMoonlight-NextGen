// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;


import java.awt.Color;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.button.Button;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

public class MenuButton implements Button {
   public final String text;
   private Animation hoverAnimation;
   public float x;
   public float y;
   public float width;
   public float height;
   public Runnable clickAction;

   public MenuButton(String text) {
      this.text = text;
   }

   @Override
   public void initGui() {
      this.hoverAnimation = new SmoothStepAnimation(400, 1.0);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      boolean hovered = MouseUtil.isHovered2(this.x, this.y, this.width, this.height, mouseX, mouseY);
      this.hoverAnimation.setDirection(hovered ? Direction.FORWARDS : Direction.BACKWARDS);
      Color rectColor = new Color(0, 0, 0, 64);
      Color outline = hovered ? new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color()) : new Color(43, 166, 253, 48);
      RoundedUtil.drawRoundOutline(this.x, this.y, this.width, this.height, 8.0F, 0.01F, rectColor, outline);
      Fonts.interBold
         .get(15.0F)
         .drawCenteredString(this.text, this.x + this.width / 2.0F, this.y + Fonts.interBold.get(15.0F).getMiddleOfBox(this.height) + 2.0F, -1);
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int button) {
      boolean hovered = MouseUtil.isHovered2(this.x, this.y, this.width, this.height, mouseX, mouseY);
      if (hovered) {
         this.clickAction.run();
      }
   }
}
