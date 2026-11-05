// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.module.impl.visual.NameTags;
import wtf.moonlight.util.render.RenderUtil;

/** NameTags：调用模块自己的 Apple / Modern 绘制，画在玩家投影框上方；标签太宽时整体缩小放进舞台。 */
final class NameTagsPreview extends PlayerPreview {
   private final NameTags tags;

   NameTagsPreview(NameTags tags) {
      super(tags, 0.0F);
      this.tags = tags;
   }

   @Override
   public String subtitle() {
      return this.tags.mode.getValue();
   }

   @Override
   protected void overlay(Stage s) {
      // FontRenderer / 物品不吃卡片整体透明度：淡入接近完成才画，避免先于卡片冒出来
      if (!s.solid()) {
         return;
      }

      LocalPlayer p = Minecraft.getInstance().player;
      float[] box = this.scene.projectBox(0.0F, 0.0F, p.getBbWidth() / 2.0F + 0.1F, -0.1F, p.getBbHeight() + 0.2F);
      s.scissor(s.x, s.y, s.w, s.h);
      try {
         this.tags.drawPreview(p, box, s.w - 16.0F, box[1] - s.y - 14.0F);
      } finally {
         RenderUtil.stopGlScissor();
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         GlStateManager.enableBlend();
      }
   }
}
