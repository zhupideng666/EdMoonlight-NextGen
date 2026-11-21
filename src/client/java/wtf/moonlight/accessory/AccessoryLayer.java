package wtf.moonlight.accessory;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.Client;
import wtf.moonlight.accessory.pet.PetInstance;
import wtf.moonlight.accessory.wearable.WearableModel;
import wtf.moonlight.accessory.wearable.WearableRenderer;
import wtf.moonlight.module.impl.accessories.Headwear;
import wtf.moonlight.module.impl.accessories.Pet;
import wtf.moonlight.module.impl.accessories.Wings;

/**
 * 玩家身上的饰品层：头饰、翅膀、肩宠。只画本地玩家（含 ClickGUI 预览里的自己）。
 * <p>
 * 头饰 / 翅膀沿用 1.21 头部物品的变换链：部件 postRender → translate(0,-0.25,0) · rotY(180) · scale(0.625,-0.625,-0.625)
 * → 模型的 display.head；翅膀挂在身体上，先上移 1.5 格（与 Hoplite 原模型的 display 约定一致）。
 * 宠物在 G 系（Bedrock 像素，y 向上，原点在脚底）里画，换到身体部件坐标：translate(0, 1.5, 0) · scale(-1/16, -1/16, 1/16)。
 * <p>
 * 26.2：渲染层只拿得到渲染状态（{@link AvatarRenderState}），实体相关的东西在提取阶段（{@link #extract}，
 * 由 mixin.visual 的 AvatarRendererMixin 调用）记到状态的 Fabric 数据里；几何体经 SubmitNodeCollector 提交，不用裸 GL。
 * 1.8 潜行时额外 translate(0, 0.2, 0)：26.2 的 PlayerModel.setupAnim 已经把头 / 身体按下蹲姿势摆好（同原版头盔 / 头部物品层），不再叠加。
 */
public final class AccessoryLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
   private static final TextureCache PET_TEXTURES = new TextureCache(16);
   /** 提取阶段记下的本地玩家信息；不是本地玩家时为 null。 */
   public static final RenderStateDataKey<Target> TARGET = RenderStateDataKey.create(() -> "edmoonlight:accessory_target");
   /** Lunar 披风纹理（已就绪时）；没有为 null。 */
   public static final RenderStateDataKey<Identifier> CAPE = RenderStateDataKey.create(() -> "edmoonlight:lunar_cape");

   /** player：本地玩家；preview：在 ClickGUI 预览里画；partialTicks：提取时的插值。 */
   public record Target(AbstractClientPlayer player, boolean preview, float partialTicks) {
   }

   private record LunarCapeAsset(Identifier texturePath) implements net.minecraft.core.ClientAsset.Texture {
      @Override
      public Identifier id() {
         return this.texturePath;
      }
   }

   public AccessoryLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
      super(renderer);
   }

   /** AvatarRenderer.extractRenderState 末尾调用：记录饰品需要的实体信息，并按 1.8 的规则藏起头盔 / 头部方块、换 Lunar 披风。 */
   public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
      state.setData(TARGET, null);
      state.setData(CAPE, null);
      if (Client.INSTANCE.getModuleManager() == null) {
         return;
      }

      // The accessory layer is attached to every AvatarRenderer, but these cosmetics
      // are local-player-only. Avoid module and texture lookups for every remote player.
      if (entity != Minecraft.getInstance().player) {
         return;
      }

      // Lunar 自己画 Lunar 披风 / 肩宠 / 头饰：这里只留 Wings，避免同一件饰品画两份
      boolean lunar = wtf.moonlight.util.LunarCompat.isLunar();

      try {
         if (!lunar && !AccessoryHooks.inPreview() && AccessoryHooks.hideHelmet(entity)) {
            // 1.8 LayerArmorBase(armorSlot 4) 与 LayerCustomHead 都跳过：盔甲头部 + 头部物品 / 头颅
            state.headEquipment = ItemStack.EMPTY;
            state.headItem.clear();
            state.wornHeadType = null;
            state.wornHeadProfile = null;
         }

         StripTexture cape = lunar || AccessoryHooks.inPreview() ? null : AccessoryHooks.cape(entity);
         if (cape != null) {
            Identifier tex = cape.bind();
            state.setData(CAPE, tex);
            if (tex != null && state.skin != null) {
               // vanilla CapeLayer draws state.skin.cape(): swap in the Lunar texture (1.8 bound it before LayerCape)
               state.skin = new net.minecraft.world.entity.player.PlayerSkin(state.skin.body(), new LunarCapeAsset(tex), state.skin.elytra(),
                  state.skin.model(), state.skin.secure());
            }
         }

         if (entity == Minecraft.getInstance().player && entity instanceof AbstractClientPlayer player) {
            state.setData(TARGET, new Target(player, AccessoryHooks.inPreview(), partialTicks));
         }
      } catch (RuntimeException e) {
         AccessoryAssets.LOG.warn("[Accessories] extract failed: {}", e.toString());
      }
   }

   @Override
   public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
      Target target = state.getData(TARGET);
      // ClickGUI 预览里不画饰品：NameTags / ChinaHat 等预览按原版头顶高度画，饰品会挡住它们
      if (target == null || state.isInvisible || target.preview()) {
         return;
      }

      PlayerModel model = this.getParentModel();
      try {
         boolean lunar = wtf.moonlight.util.LunarCompat.isLunar();
         if (!lunar) {
            this.headwear(poseStack, collector, light, model);
         }
         this.wings(poseStack, collector, light, model);
         if (!lunar) {
            this.pet(poseStack, collector, light, model, target);
         }
      } catch (RuntimeException e) {
         AccessoryAssets.LOG.warn("[Accessories] render failed: {}", e.toString());
      }
   }

   private void headwear(PoseStack pose, SubmitNodeCollector collector, int light, PlayerModel model) {
      String path = Client.INSTANCE.getModuleManager().getModule(Headwear.class).modelPath();
      WearableModel m = path == null ? null : WearableRenderer.model(path);
      if (m == null) {
         return;
      }

      pose.pushPose();
      model.root().translateAndRotate(pose);
      model.head.translateAndRotate(pose);
      headItemSpace(pose);
      WearableRenderer.drawHead(m, pose, collector, light);
      pose.popPose();
   }

   private void wings(PoseStack pose, SubmitNodeCollector collector, int light, PlayerModel model) {
      Wings wings = Client.INSTANCE.getModuleManager().getModule(Wings.class);
      String path = wings.modelPath();
      WearableModel m = path == null ? null : WearableRenderer.model(path);
      if (m == null) {
         return;
      }

      pose.pushPose();
      model.root().translateAndRotate(pose);
      model.body.translateAndRotate(pose);
      float s = wings.scale.getValue();
      pose.translate(0.0F, -wings.offsetY.getValue(), 0.0F);
      pose.scale(s, s, s);
      pose.translate(0.0F, -1.5F, 0.0F);
      headItemSpace(pose);
      WearableRenderer.drawHead(m, pose, collector, light);
      pose.popPose();
   }

   /** 1.8 / 1.21 头部物品共同的那段变换。 */
   private static void headItemSpace(PoseStack pose) {
      pose.translate(0.0F, -0.25F, 0.0F);
      pose.mulPose(Axis.YP.rotationDegrees(180.0F));
      pose.scale(0.625F, -0.625F, -0.625F);
   }

   private void pet(PoseStack pose, SubmitNodeCollector collector, int light, PlayerModel model, Target target) {
      Pet pet = Client.INSTANCE.getModuleManager().getModule(Pet.class);
      boolean gui = target.preview();
      PetInstance inst = pet.instance(gui);
      if (inst == null || inst.def.texture == null) {
         return;
      }

      StripTexture tex = PET_TEXTURES.get(inst.def.texture);
      if (tex == null) {
         return;
      }

      inst.update(target.player(), target.partialTicks(), gui);
      float topG = inst.topY();
      if (!gui && !Float.isNaN(topG)) {
         // G 系 y → 部件局部 y：1.5 - y/16（头 / 身体的枢轴都在站姿原点）
         AccessoryHooks.reportPetTop(AccessoryHooks.bodyToWorld(1.5 - topG / 16.0 - pet.offsetY.getValue()));
      }
      boolean left = pet.side.is("Left");
      Identifier texture = tex.bind();
      if (texture == null) {
         return;
      }

      pose.pushPose();
      model.root().translateAndRotate(pose);
      (inst.def.head ? model.head : model.body).translateAndRotate(pose);
      pose.translate(pet.offsetX.getValue() * (left ? -1.0F : 1.0F), -pet.offsetY.getValue(), pet.offsetZ.getValue());
      pose.translate(0.0F, 1.5F, 0.0F);
      // G 系 → 模型像素：x_m = -x_G，y_m = 24 - y_G，z 不变（右肩时行列式为正）；左肩再镜像一次
      pose.scale(left ? 0.0625F : -0.0625F, -0.0625F, 0.0625F);
      // 左肩是镜像（行列式为负）：1.8 用 glFrontFace(GL_CW)，26.2 管线固定绕向，改为倒序输出每个四边形的顶点
      inst.draw(texture, pose, collector, light, left);
      pose.popPose();
   }
}
