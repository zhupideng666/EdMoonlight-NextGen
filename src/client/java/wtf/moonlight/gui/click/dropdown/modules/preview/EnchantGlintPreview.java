// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.module.impl.visual.Animations;
import wtf.moonlight.module.impl.visual.EnchantGlint;

/**
 * EnchantGlint：一把放大的钻石剑悬在舞台中央缓慢摆动，表面是附魔光泽（与 RenderItem.renderEffect 同样的两层滚动 + 深度相等 + 加色），
 * 光泽色 = Color 或 Sync Color 的主题色；剑下方一片同色的柔光。
 * Animations 的 1.7 Enchant Glint 开着时游戏里走的是旧光泽路径，那条路径的顶点色写死原版紫色（模块颜色不生效），预览照实显示并在标题注明。
 */
final class EnchantGlintPreview extends PlayerPreview {
   /** 不带附魔的剑：光泽由预览自己按模块颜色叠，避免原版再画一层默认色。 */
   private final ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
   private final EnchantGlint glint;

   EnchantGlintPreview(EnchantGlint glint) {
      super(glint, 0.0F);
      this.glint = glint;
      this.scene.player = false;
      this.scene.floor = false;
      this.blockSize = 50.0F;
      this.feetMargin = 30.0F;
   }

   @Override
   public float height() {
      return 140.0F;
   }

   @Override
   public String[] chips() {
      return null;
   }

   @Override
   public String subtitle() {
      if (this.old()) {
         return "1.7 Glint";
      }

      return this.glint.syncColor.get() ? "Sync Color" : null;
   }

   private boolean old() {
      Animations animations = PreviewUtil.module(Animations.class);
      return animations != null && animations.oldEnchantGlint.get();
   }

   private int color() {
      return this.glint.syncColor.get() ? PreviewUtil.theme(0) : this.glint.color.getValue().getRGB();
   }

   @Override
   protected void fx3d(Stage s) {
      int c = (this.old() ? PreviewModels.VANILLA_GLINT : this.color()) & 0xFFFFFF;
      float t = this.scene.seconds();
      // 剑后面一圈正对镜头的柔光（加色，淡淡一层；被剑身挡住的部分不画）
      Fx3D.additiveBlend();
      Fx3D.billboard(0.0F, 0.9F, -0.3F);
      GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
      Fx3D.disc(0.0F, 0.0F, 0.0F, 1.05F, 0x40000000 | c, c);
      Fx3D.endBillboard();
      Fx3D.normalBlend();
      PreviewModels.beginSolid(this.scene);
      try {
         GlStateManager.pushMatrix();
         // 剑中心在腰部高度（视角的转轴），缓慢左右摆动、上下轻浮
         GlStateManager.translate(0.0F, 0.9F + (float)Math.sin(t * 1.3F) * 0.04F, 0.0F);
         GlStateManager.rotate((float)Math.sin(t * 0.7F) * 28.0F, 0.0F, 1.0F, 0.0F);
         // 贴图里剑尖在右上：转 45° 让剑竖起来（剑尖朝上）
         GlStateManager.rotate(45.0F, 0.0F, 0.0F, 1.0F);
         GlStateManager.scale(2.1F, 2.1F, 2.1F);
         PreviewModels.bakedItem(this.sword, null);
         PreviewModels.glint(this.sword, c, this.old());
         GlStateManager.popMatrix();
      } finally {
         PreviewModels.endSolid();
      }
   }
}
