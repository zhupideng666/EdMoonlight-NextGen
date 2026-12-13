package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import wtf.moonlight.module.impl.visual.ItemESP;
import wtf.moonlight.util.render.RenderUtil;

/**
 * ItemESP：地上三件掉落物（附魔钻石剑、金苹果 ×3、末影珍珠 ×16），原版掉落物的浮动 + 自转；
 * 脚下是模块的地面柔光（稀有度色径向渐变，同 drawGroundRing 的几何），
 * 头顶是模块自己的胶囊标签（ItemESP.drawPreview：同一套排版 / 推开 / 绘制，Scale、Enchants、Distance、Background、Background Alpha 实时生效）。
 */
final class ItemEspPreview extends PlayerPreview {
   private final ItemESP esp;
   private final ItemStack[] stacks;
   private final int[] counts = {1, 3, 16};
  /** 假距离：近 → 远，决定标签推开的先后和 Distance 文字。 */
   private final float[] distances = {4.0F, 6.0F, 9.0F};
  /** 模型空间位置 {x, z}。 */
   private final float[][] spots = {{-0.05F, 0.35F}, {-1.15F, -0.35F}, {1.1F, -0.25F}};

   ItemEspPreview(ItemESP esp) {
      super(esp, 18.0F);
      this.esp = esp;
      this.scene.player = false;
      this.blockSize = 46.0F;
      this.feetMargin = 30.0F;
      ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      if (mc.level != null) {
         net.minecraft.core.Registry<net.minecraft.world.item.enchantment.Enchantment> enchantments =
            mc.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
         sword.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 3);
         sword.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 2);
      }
      this.stacks = new ItemStack[]{sword, new ItemStack(Items.GOLDEN_APPLE, 3), new ItemStack(Items.ENDER_PEARL, 16)};
   }

   @Override
   public float height() {
      return 170.0F;
   }

   @Override
   public String[] chips() {
      return null;
   }

   @Override
   public String subtitle() {
      return this.esp.filter.getValue();
   }

   @Override
   protected void fx3d(Stage s) {
      float t = this.scene.seconds();
      if (this.esp.groundRing.get()) {
         for (int i = 0; i < this.stacks.length; i++) {
            this.ring(ItemESP.previewTier(this.stacks[i]), this.spots[i][0], this.spots[i][1]);
         }
      }

      PreviewModels.beginSolid(this.scene);
      try {
         for (int i = 0; i < this.stacks.length; i++) {
            PreviewModels.groundItem(this.stacks[i], this.spots[i][0], 0.0F, this.spots[i][1], t * 20.0F, i * 2.1F);
         }
      } finally {
         PreviewModels.endSolid();
      }
   }

  /** 同 ItemESP.drawGroundRing：中心最亮、径向平滑衰减到 0 的一摊贴地柔光。 */
   private void ring(Color c, float x, float z) {
      int rgb = c.getRGB() & 0xFFFFFF;
      float r = 0.42F;
      float y = 0.02F;
      float peak = 0.3F;
      float[] stops = ItemESP.glowStops();
      for (int i = 0; i < stops.length - 1; i++) {
         float t0 = stops[i];
         float t1 = stops[i + 1];
         Fx3D.ring(x, y, z, r * t0, r * t1, a(rgb, peak * ItemESP.glowFalloff(t0)), a(rgb, peak * ItemESP.glowFalloff(t1)));
      }
   }

   private static int a(int rgb, float alpha) {
      return Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F) << 24 | rgb;
   }

   @Override
   protected void overlay(Stage s) {
  // 标签里的物品图标用原生物品渲染，不吃卡片透明度：淡入完成后再画
      if (!s.solid()) {
         return;
      }

      float k = PreviewUtil.hudScale(s.gui);
      float[][] anchors = new float[this.stacks.length][];
      for (int i = 0; i < this.stacks.length; i++) {
  // 锚点 = 物品上方 0.55 格（游戏里同样不跟随浮动）
         float[] p = this.scene.project(this.spots[i][0], 0.55F, this.spots[i][1]);
         anchors[i] = new float[]{(p[0] - s.x) * k, (p[1] - s.y) * k};
      }

      int factor = new ScaledResolution(Minecraft.getInstance()).getScaleFactor();
      float pixel = 1.0F / Math.max(1, factor);
      float maxW = (s.w - 16.0F) * k;
      float maxH = (this.scene.project(0.0F, 0.55F, 0.35F)[1] - s.y - 18.0F) * k;
      s.scissor(s.x, s.y, s.w, s.h);
      try {
         PreviewUtil.inHud(s.gui, s.x, s.y, 1.0F,
            () -> this.esp.drawPreview(this.stacks, this.counts, this.distances, anchors, pixel, maxW, maxH, s.w / 2.0F * k, anchors[0][1]));
      } finally {
         RenderUtil.stopGlScissor();
      }
   }
}
