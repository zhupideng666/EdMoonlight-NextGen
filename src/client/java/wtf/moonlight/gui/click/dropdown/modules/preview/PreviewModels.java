package wtf.moonlight.gui.click.dropdown.modules.preview;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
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
 * Fx3D 的 fx 默认关纹理、关深度写入、关 alpha 测试；画模型前用 {@link #beginSolid} 打开，画完 {@link #endSolid} 还原成 Fx3D 的状态。
 * 光照：两盏灯固定在镜头一侧（同 ScenePose），拖动转的是模型而不是灯。
 * EdMoonlight 26.2：模型通过原版的特性渲染器画进场景帧缓冲（{@link Offscreen#renderFeatures}），
 * 矩阵取旧 GL 仿真的当前矩阵；光照用原版的 UI 实体光照。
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

  /**
  * 打开深度写入与光照（模型自己的渲染类型决定纹理、混合）。
  * 1.8 先撤掉视角旋转再按 ScenePose 的 135° 设两盏标准物品灯，灯固定在镜头一侧；26.2 的 UI 实体光照（与 ScenePose 画玩家时同一套）
  * 的灯方向本来就在镜头系，拖动转的是模型而不是灯，scene 的视角不用再撤。
  */
   static void beginSolid(Scene scene) {
      GlStateManager.depthMask(true);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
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

      Offscreen.renderFeatures(c -> state.submit(pose, c, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0));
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
      float groundScale = wtf.moonlight.module.impl.visual.RenderStates.firstTransform(state).scale().y();
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y + bob + 0.25F * groundScale, z);
      GlStateManager.rotate((ageTicks / 20.0F + hover) * (180.0F / (float)Math.PI), 0.0F, 1.0F, 0.0F);
      if (state.usesBlockLight()) {
         GlStateManager.scale(0.5F, 0.5F, 0.5F);
      }

      bakedItem(stack, ItemDisplayContext.GROUND);
      GlStateManager.popMatrix();
   }

   private static final net.minecraft.client.renderer.block.BlockModelRenderState BLOCK_STATE = new net.minecraft.client.renderer.block.BlockModelRenderState();
   private static final net.minecraft.client.renderer.block.model.BlockDisplayContext BLOCK_CONTEXT = net.minecraft.client.renderer.block.model.BlockDisplayContext.create();

  /** 方块模型，方块的 (0,0,0) 角落在 (x, y, z)。 */
   static void block(BlockState state, float x, float y, float z) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, z);
      PoseStack pose = pose();
  // 26.2: blocks are submitted through a BlockModelRenderState resolved from the block state
      BLOCK_STATE.clear();
      new net.minecraft.client.renderer.block.BlockModelResolver(net.minecraft.client.Minecraft.getInstance().getModelManager()).update(BLOCK_STATE, state, BLOCK_CONTEXT);
      Offscreen.renderFeatures(c -> BLOCK_STATE.submit(pose, c, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0));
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
  // 26.2 ChestModel is y-up with the latch at +z (1.8's was y-down: translate(0,1,1) · scale(1,-1,-1))
      GlStateManager.translate(x, y, z);
      float f = 1.0F - open;
      f = 1.0F - f * f * f;
      float lid = f;
      PoseStack pose = pose();
      Offscreen.renderFeatures(c -> c.submitModel(chestModel, lid, pose, RenderTypes.entitySolid(CHEST), LightCoordsUtil.FULL_BRIGHT,
         OverlayTexture.NO_OVERLAY, -1, null, 0, null));
      GlStateManager.popMatrix();
   }

  /**
  * 在已画好的物品模型上叠一层附魔光泽（1.8：深度相等测试 + 加色，同 RenderItem.renderEffect）。
  * 必须在与 bakedItem 完全相同的矩阵下调用。
  * EdMoonlight 26.2：光泽是物品渲染类型自带的一遍（贴图滚动由原版光泽渲染类型决定），这里用强制带光泽的副本在同一矩阵下
  * 再画一次（几何完全一样，深度相等处覆盖）；颜色来自 EnchantGlint 替换后的光泽贴图（模块开启时），
  * 1.7 光泽（old）的贴图缩放 / 顶点色在 26.2 的光泽渲染类型里不可调，见 port/notes/gui.md。
  */
   static void glint(ItemStack stack, int color, boolean old) {
      ItemStack foil = stack.copy();
      foil.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, Boolean.TRUE);
      bakedItem(foil, null);
   }
}
