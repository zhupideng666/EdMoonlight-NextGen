// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget;

import wtf.moonlight.util.render.ScaledResolution;

import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;
import java.awt.Color;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

public abstract class Widget implements InstanceAccess {
   @Expose
   @SerializedName("name")
   public String name;
   @Expose
   @SerializedName("x")
   public float x;
   @Expose
   @SerializedName("y")
   public float y;
   protected float renderX;
   protected float renderY;
   public float width;
   public float height;
   public boolean dragging;
   private int dragX;
   private int dragY;
   public int align;
   protected ScaledResolution sr;
   protected Interface setting = INSTANCE.getModuleManager().getModule(Interface.class);
   public Animation hoverAnimation = new DecelerateAnimation(250, 1.0, Direction.BACKWARDS);

   public Widget(String name) {
      this.name = name;
      this.x = 0.0F;
      this.y = 0.0F;
      this.width = 100.0F;
      this.height = 100.0F;
      this.align = 5;
   }

   public Widget(String name, int align) {
      this(name);
      this.align = align;
   }

   public abstract void render();

   public abstract void onShader(Shader2DEvent var1);

   public abstract boolean shouldRender();

  /** Measure before alignment, clamping, drawing, or editor hit testing. */
   protected void updateSize() {
   }

   public void updatePos() {
      this.sr = new ScaledResolution(mc);
      this.updateSize();
      float scale = this.getScale();
      float scaledWidth = this.width * scale;
      float scaledHeight = this.height * scale;
      this.renderX = this.x * this.sr.getScaledWidth();
      this.renderY = this.y * this.sr.getScaledHeight();
      if (this.align != 5) {
         if ((this.align & 2) != 0) {
            this.renderX = this.renderX - scaledWidth;
         } else if ((this.align & 16) != 0) {
            this.renderX = this.renderX - scaledWidth / 2.0F;
         }

         if ((this.align & 8) != 0) {
            this.renderY = this.renderY - scaledHeight;
         } else if ((this.align & 32) != 0) {
            this.renderY = this.renderY - scaledHeight / 2.0F;
         }
      }

  // 缩放以左上角为原点，屏幕内限制按缩放后的尺寸算
      if (this.renderX < 0.0F) {
         this.renderX = 0.0F;
      } else if (this.renderX > this.sr.getScaledWidth() - this.width * scale) {
         this.renderX = Math.max(0.0F, this.sr.getScaledWidth() - this.width * scale);
      }

      if (this.renderY < 0.0F) {
         this.renderY = 0.0F;
      } else if (this.renderY > this.sr.getScaledHeight() - this.height * scale) {
         this.renderY = Math.max(0.0F, this.sr.getScaledHeight() - this.height * scale);
      }

  // x/y store the alignment anchor. Preserve it while a panel changes size;
  // writing the clamped top-left here caused drift on every aligned frame.
   }

  /** HUD 编辑器里的“Scale”设置；随 elements.json 保存。 */
   public final wtf.moonlight.module.values.impl.SliderValue scaleValue = new wtf.moonlight.module.values.impl.SliderValue(
      "Scale", 1.0F, 0.5F, 2.0F, 0.05F, null
   );

   public float getScale() {
      return this.scaleValue.getValue();
   }

   public float getRenderX() {
      return this.renderX;
   }

   public float getRenderY() {
      return this.renderY;
   }

  /** HUD 编辑器用：把左上角移到 (left, top)（ScaledResolution 坐标），按对齐方式换回归一化坐标。 */
   public void moveTo(float left, float top) {
      ScaledResolution res = new ScaledResolution(mc);
      float ax = left;
      float ay = top;
      float scale = this.getScale();
      if (this.align != 5) {
         if ((this.align & 2) != 0) {
            ax += this.width * scale;
         } else if ((this.align & 16) != 0) {
            ax += this.width * scale / 2.0F;
         }

         if ((this.align & 8) != 0) {
            ay += this.height * scale;
         } else if ((this.align & 32) != 0) {
            ay += this.height * scale / 2.0F;
         }
      }

      this.x = ax / res.getScaledWidth();
      this.y = ay / res.getScaledHeight();
      this.updatePos();
   }

   public final void onChatGUI(int mouseX, int mouseY, boolean drag) {
      boolean hovering = MouseUtil.isHovered2(this.renderX, this.renderY, this.width, this.height, mouseX, mouseY);
      this.hoverAnimation.setDirection(hovering ? Direction.FORWARDS : Direction.BACKWARDS);
      if (!this.hoverAnimation.isDone() || this.hoverAnimation.finished(Direction.FORWARDS)) {
         RoundedUtil.drawRoundOutline(
  // 四周等距 3px（原先左 2/上 4/右 4/下 2，框和控件对不齐）
            this.renderX - 3.0F,
            this.renderY - 3.0F,
            this.width + 6.0F,
            this.height + 6.0F,
            2.0F,
            0.05F,
            ColorUtil.applyOpacity(Color.WHITE, 0.0F),
            ColorUtil.applyOpacity(Color.WHITE, (float)this.hoverAnimation.getOutput())
         );
      }

      if (hovering && Mouse.isButtonDown(0) && !this.dragging && drag) {
         this.dragging = true;
         this.dragX = mouseX;
         this.dragY = mouseY;
      }

      if (!Mouse.isButtonDown(0)) {
         this.dragging = false;
      }

      if (this.dragging) {
         float deltaX = (float)(mouseX - this.dragX) / this.sr.getScaledWidth();
         float deltaY = (float)(mouseY - this.dragY) / this.sr.getScaledHeight();
         this.x += deltaX;
         this.y += deltaY;
         this.dragX = mouseX;
         this.dragY = mouseY;
      }
   }
}
