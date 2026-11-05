package wtf.moonlight.util.render.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.RenderContext;

/** EdMoonlight: 1.8 GuiButton (with the out-of-world MenuStyle look) for the client's own screens. */
public class LegacyButton {
   private static final Identifier SPRITE = Identifier.withDefaultNamespace("widget/button");
   private static final Identifier SPRITE_DISABLED = Identifier.withDefaultNamespace("widget/button_disabled");
   private static final Identifier SPRITE_HIGHLIGHTED = Identifier.withDefaultNamespace("widget/button_highlighted");
   protected float width = 200.0F;
   protected float height = 20.0F;
   public float xPosition;
   public float yPosition;
   public String displayString;
   public int id;
   public boolean enabled = true;
   public boolean visible = true;
   protected boolean hovered;
   private float hoverAnim;
   /** 世界外的画法（MenuStyle.STYLE_*）和不透明度：设置页把按钮排到轨道上时每帧设置 */
   public int orbitStyle;
   public float orbitAlpha = 1.0F;
   private long lastHoverFrame;

   public LegacyButton(int buttonId, int x, int y, String buttonText) {
      this(buttonId, x, y, 200.0F, 20.0F, buttonText);
   }

   public LegacyButton(int buttonId, float x, float y, float widthIn, float heightIn, String buttonText) {
      this.id = buttonId;
      this.xPosition = x;
      this.yPosition = y;
      this.width = widthIn;
      this.height = heightIn;
      this.displayString = buttonText;
   }

   protected int getHoverState(boolean mouseOver) {
      int i = 1;
      if (!this.enabled) {
         i = 0;
      } else if (mouseOver) {
         i = 2;
      }

      return i;
   }

   public void drawButton(Minecraft mc, int mouseX, int mouseY) {
      if (this.visible && wtf.moonlight.gui.main.MenuSky.active()) {
         // 世界外：没有框的"点 + 文字"（选项是"名称 … 值"一行），底下一条细线；滑块的旋钮由 mouseDragged 紧接着画在细线上
         this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
         long now = System.nanoTime();
         float dt = this.lastHoverFrame == 0L ? 1.0F : Math.min(0.1F, (now - this.lastHoverFrame) / 1.0E9F);
         this.lastHoverFrame = now;
         float goal = this.hovered && this.enabled ? 1.0F : 0.0F;
         this.hoverAnim += (goal - this.hoverAnim) * (1.0F - (float)Math.exp(-14.0F * dt));
         wtf.moonlight.gui.main.MenuStyle.button(
            this.xPosition,
            this.yPosition,
            this.width,
            this.height,
            this.hoverAnim,
            this.enabled,
            this.displayString,
            wtf.moonlight.gui.main.MenuStyle.isSlider(this),
            this.orbitStyle,
            this.orbitAlpha
         );
         this.mouseDragged(mc, mouseX, mouseY);
         return;
      }

      if (this.visible) {
         GuiGraphicsExtractor g = RenderContext.graphics();
         this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
         if (g != null) {
            Identifier sprite = !this.enabled ? SPRITE_DISABLED : (this.hovered ? SPRITE_HIGHLIGHTED : SPRITE);
            g.pose().pushMatrix();
            g.pose().translate(this.xPosition, this.yPosition);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, 0, 0, Math.round(this.width), Math.round(this.height));
            g.pose().popMatrix();
         }

         this.mouseDragged(mc, mouseX, mouseY);
         int j = 14737632;
         if (!this.enabled) {
            j = 10526880;
         } else if (this.hovered) {
            j = 16777120;
         }

         float tw = mc.font.width(this.displayString);
         RenderUtil.drawVanillaShadow(mc.font, this.displayString, this.xPosition + this.width / 2.0F - tw / 2.0F, this.yPosition + (this.height - 8.0F) / 2.0F, j);
      }
   }

   protected void mouseDragged(Minecraft mc, int mouseX, int mouseY) {
   }

   public void mouseReleased(int mouseX, int mouseY) {
   }

   public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
      return this.enabled
         && this.visible
         && mouseX >= this.xPosition
         && mouseY >= this.yPosition
         && mouseX < this.xPosition + this.width
         && mouseY < this.yPosition + this.height;
   }

   public boolean isMouseOver() {
      return this.hovered;
   }

   public void drawButtonForegroundLayer(int mouseX, int mouseY) {
   }

   public void playPressSound(SoundManager soundHandlerIn) {
      soundHandlerIn.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
   }

   public float getButtonWidth() {
      return this.width;
   }

   public void setWidth(float width) {
      this.width = width;
   }

   public void setHeight(float height) {
      this.height = height;
   }
}
