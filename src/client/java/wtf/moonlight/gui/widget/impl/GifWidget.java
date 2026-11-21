package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import net.minecraft.client.gui.screens.ChatScreen;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.fun.GifRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/** Fun > GifRenderer 的画面：按图片比例缩放到 Width（不超过屏幕），没加载好时只在聊天栏里显示占位框。 */
public class GifWidget extends Widget {
   public GifWidget() {
      super("GifRenderer");
      this.x = 0.42F;
      this.y = 0.2F;
      this.width = 160.0F;
      this.height = 160.0F * GifRenderer.PIG_ASPECT_RATIO;
   }

   private GifRenderer module() {
      return INSTANCE.getModuleManager().getModule(GifRenderer.class);
   }

   @Override
   protected void updateSize() {
      GifRenderer m = this.module();
      float targetWidth = Math.min(m.imageWidth.getValue(), (float)mc.getWindow().getGuiScaledWidth());
      float ratio = m.image.isReady() && m.image.getImageWidth() > 0 ? (float)m.image.getImageHeight() / m.image.getImageWidth() : GifRenderer.PIG_ASPECT_RATIO;
      float targetHeight = targetWidth * ratio;
      float maxHeight = mc.getWindow().getGuiScaledHeight();
      if (targetHeight > maxHeight) {
         targetWidth *= maxHeight / targetHeight;
         targetHeight = maxHeight;
      }

      this.width = Math.max(1.0F, targetWidth);
      this.height = Math.max(1.0F, targetHeight);
   }

   @Override
   public void render() {
      GifRenderer m = this.module();
      m.ensureImageLoaded();
      m.image.update();
      if (m.image.isReady() && m.image.getSetup() != null) {
         Draw2D.texture(m.image.getSetup(), this.renderX, this.renderY, this.width, this.height, -1);
      } else if (mc.gui.screen() instanceof ChatScreen) {
         RenderUtil.drawRect(this.renderX, this.renderY, this.width, this.height, new Color(18, 18, 20, 180).getRGB());
         String status = m.image.isLoading() ? "Loading image..." : (m.image.getError() == null ? "No image selected" : "Image load failed");
         FontRenderer font = Fonts.interMedium.get(16.0F);
         font.drawStringWithShadow(status, this.renderX + (this.width - font.getStringWidth(status)) * 0.5F, this.renderY + (this.height - font.getHeight()) * 0.5F, 0xBEFFFFFF);
      }
   }

   @Override
   public void onShader(Shader2DEvent event) {
   }

   @Override
   public boolean shouldRender() {
      return this.module().isEnabled();
   }
}
