package wtf.moonlight.gui.click.dropdown.modules.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import wtf.moonlight.util.render.engine.Offscreen;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.LegacyGL;

/**
 * 场景 fx 里画“真实”的方块 / 物品 / 箱子模型（ChestESP、ItemESP、BedPlates、EnchantGlint 预览共用）。
 * Fx3D 的 fx 默认关纹理、关深度写入；画模型前用 {@link #beginSolid} 打开，画完 {@link #endSolid} 还原成 Fx3D 的状态。
 * EdMoonlight 1.21：模型通过原版的特性渲染器画进场景帧缓冲（{@link Offscreen#renderFeatures}），
 * 矩阵取旧 GL 仿真的当前矩阵；光照用原版的 UI 实体光照（固定在镜头一侧）。
 */
final class PreviewModels {
   private static final Identifier CHEST = Identifier.parse("textures/entity/chest/normal.png");
   /** 原版附魔光泽默认色（EnchantGlint 关闭 / 1.7 光泽时 RenderItem 写死的顶点色）。 */
   static final int VANILLA_GLINT = -8372020;
   private static ChestModel chestModel;

   private PreviewModels() {
   }

   private static PoseStack pose() {
      PoseStack pose = new PoseStack();
      pose.last().pose().set(LegacyGL.offscreenMatrix());
      pose.last().normal().set(LegacyGL.offscreenMatrix()).invert().transpose();
      return pose;
   }

   /** 打开深度写入（模型自己的渲染类型决定纹理、混合、光照）。 */
   static void beginSolid(Scene scene) {
      GlStateManager.depthMask(true);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /** 回到 Fx3D 的图元状态（关纹理 / 关深度写入 / 预乘混合）。 */
   static void endSolid() {
      GlStateManager.disableTexture2D();
      GlStateManager.depthMask(false);
      GlStateManager.disableCull();
      GlStateManager.enableBlend();
      Fx3D.normalBlend();
      GL11.glShadeModel(GL11.GL_SMOOTH);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static ItemStackRenderState state(ItemStack stack, ItemDisplayContext context) {
      Minecraft mc = Minecraft.getInstance();
      ItemStackRenderState state = new ItemStackRenderState();
      mc.getItemModelResolver().updateForTopItem(state, stack, context, mc.level, mc.player, 0);
      return state;
   }

   /** 物品模型（在 beginSolid 之后调用），context = 套的显示变换（null = 不套）；stack 带附魔时光泽由原版代码自己画。 */
   static void bakedItem(ItemStack stack, ItemDisplayContext context) {
      ItemStackRenderState state = state(stack, context == null ? ItemDisplayContext.NONE : context);
      PoseStack pose = pose();
      if (context == null) {
         // 1.8 RenderItem.renderItem: half size, centred (NONE only centres)
         pose.scale(0.5F, 0.5F, 0.5F);
      }

      Offscreen.renderFeatures(c -> state.submit(pose, c, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0));
      GlStateManager.enableBlend();
      Fx3D.normalBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /**
    * 地上的掉落物（同 RenderEntityItem：浮动 sin(t/10)*0.1+0.1、按地面变换缩放、3D 方块缩一半、绕 y 自转）。
    * ageTicks = 存在了多少 tick（可带小数），hover = 每个物品不同的相位。
    */
   static void groundItem(ItemStack stack, float x, float y, float z, float ageTicks, float hover) {
      ItemStackRenderState state = state(stack, ItemDisplayContext.GROUND);
      float bob = (float)Math.sin(ageTicks / 10.0F + hover) * 0.1F + 0.1F;
      float groundScale = state.edTransform().scale().y();
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y + bob + 0.25F * groundScale, z);
      GlStateManager.rotate((ageTicks / 20.0F + hover) * (180.0F / (float)Math.PI), 0.0F, 1.0F, 0.0F);
      if (state.usesBlockLight()) {
         GlStateManager.scale(0.5F, 0.5F, 0.5F);
      }

      bakedItem(stack, ItemDisplayContext.GROUND);
      GlStateManager.popMatrix();
   }

   /** 方块模型，方块的 (0,0,0) 角落在 (x, y, z)。 */
   static void block(BlockState state, float x, float y, float z) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, z);
      PoseStack pose = pose();
      Offscreen.renderFeatures(c -> c.submitBlock(pose, state, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0));
      GlStateManager.popMatrix();
   }

   /**
    * 单箱子，与原版箱子渲染同一套变换（朝南：锁扣朝 +z = 镜头）。方块角落在 (x, y, z)；
    * open = 0..1 开盖进度，按原版的 1-(1-f)^3 缓动换算成盖子角度。
    */
   static void chest(float x, float y, float z, float open) {
      if (chestModel == null) {
         chestModel = new ChestModel(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.CHEST));
      }

      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y + 1.0F, z + 1.0F);
      GlStateManager.scale(1.0F, -1.0F, -1.0F);
      float f = 1.0F - open;
      f = 1.0F - f * f * f;
      float lid = f;
      PoseStack pose = pose();
      Offscreen.renderFeatures(c -> c.submitModel(chestModel, lid, pose, RenderTypes.entitySolid(CHEST), LightTexture.FULL_BRIGHT,
         OverlayTexture.NO_OVERLAY, -1, null, 0, null));
      GlStateManager.popMatrix();
   }

   /**
    * 在已画好的物品模型上叠一层附魔光泽。
    * EdMoonlight 1.21：带附魔的物品由原版自己画光泽（颜色由 EnchantGlint 替换的光泽贴图决定），这里不再重复叠加；
    * 1.7 光泽（old）的贴图滚动方式在 1.21 的光泽渲染类型里不可调。
    */
   static void glint(ItemStack stack, int color, boolean old) {
      // EdMoonlight-TODO: 1.7 glint scrolling (old = true) is fixed by the 1.21 glint render type
   }
}
