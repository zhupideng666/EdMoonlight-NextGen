package wtf.moonlight.accessory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import org.lwjgl.opengl.GL11;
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
 */
public final class AccessoryLayer implements LayerRenderer<AbstractClientPlayer> {
   private static final TextureCache PET_TEXTURES = new TextureCache(16);
   private final RenderPlayer renderer;

   public AccessoryLayer(RenderPlayer renderer) {
      this.renderer = renderer;
   }

   @Override
   public void doRenderLayer(AbstractClientPlayer player, float limbSwing, float limbAmount, float partialTicks, float age, float headYaw, float headPitch, float scale) {
      if (player != Minecraft.getMinecraft().thePlayer || player.isInvisible()) {
         return;
      }

      ModelPlayer model = this.renderer.getMainModel();
      try {
         this.headwear(player, model);
         this.wings(player, model);
         this.pet(player, model, partialTicks);
      } catch (RuntimeException e) {
         AccessoryAssets.LOG.warn("[Accessories] render failed: {}", e.toString());
      }

      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private void headwear(AbstractClientPlayer player, ModelPlayer model) {
      String path = Client.INSTANCE.getModuleManager().getModule(Headwear.class).modelPath();
      WearableModel m = path == null ? null : WearableRenderer.model(path);
      if (m == null) {
         return;
      }

      GlStateManager.pushMatrix();
      if (player.isSneaking()) {
         GlStateManager.translate(0.0F, 0.2F, 0.0F);
      }

      model.bipedHead.postRender(0.0625F);
      headItemSpace();
      WearableRenderer.drawHead(m);
      GlStateManager.popMatrix();
   }

   private void wings(AbstractClientPlayer player, ModelPlayer model) {
      Wings wings = Client.INSTANCE.getModuleManager().getModule(Wings.class);
      String path = wings.modelPath();
      WearableModel m = path == null ? null : WearableRenderer.model(path);
      if (m == null) {
         return;
      }

      GlStateManager.pushMatrix();
      if (player.isSneaking()) {
         GlStateManager.translate(0.0F, 0.2F, 0.0F);
      }

      model.bipedBody.postRender(0.0625F);
      float s = wings.scale.getValue();
      GlStateManager.translate(0.0F, -wings.offsetY.getValue(), 0.0F);
      GlStateManager.scale(s, s, s);
      GlStateManager.translate(0.0F, -1.5F, 0.0F);
      headItemSpace();
      WearableRenderer.drawHead(m);
      GlStateManager.popMatrix();
   }

   /** 1.8 / 1.21 头部物品共同的那段变换。 */
   private static void headItemSpace() {
      GlStateManager.translate(0.0F, -0.25F, 0.0F);
      GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
      GlStateManager.scale(0.625F, -0.625F, -0.625F);
   }

   private void pet(AbstractClientPlayer player, ModelPlayer model, float partialTicks) {
      Pet pet = Client.INSTANCE.getModuleManager().getModule(Pet.class);
      boolean gui = AccessoryHooks.inPreview();
      PetInstance inst = pet.instance(gui);
      if (inst == null || inst.def.texture == null) {
         return;
      }

      StripTexture tex = PET_TEXTURES.get(inst.def.texture);
      if (tex == null) {
         return;
      }

      inst.update(player, partialTicks, gui);
      float topG = inst.topY();
      if (!gui && !Float.isNaN(topG)) {
         // G 系 y → 部件局部 y：1.5 - y/16（头 / 身体的枢轴都在站姿原点）
         AccessoryHooks.reportPetTop(AccessoryHooks.bodyToWorld(1.5 - topG / 16.0 - pet.offsetY.getValue()));
      }
      boolean left = pet.side.is("Left");
      GlStateManager.pushMatrix();
      if (player.isSneaking()) {
         GlStateManager.translate(0.0F, 0.2F, 0.0F);
      }

      (inst.def.head ? model.bipedHead : model.bipedBody).postRender(0.0625F);
      GlStateManager.translate(pet.offsetX.getValue() * (left ? -1.0F : 1.0F), -pet.offsetY.getValue(), pet.offsetZ.getValue());
      GlStateManager.translate(0.0F, 1.5F, 0.0F);
      // G 系 → 模型像素：x_m = -x_G，y_m = 24 - y_G，z 不变（右肩时行列式为正）；左肩再镜像一次
      GlStateManager.scale(left ? 0.0625F : -0.0625F, -0.0625F, 0.0625F);
      boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
      GL11.glEnable(GL11.GL_CULL_FACE);
      // 左肩是镜像（行列式为负），绕向反过来
      GL11.glFrontFace(left ? GL11.GL_CW : GL11.GL_CCW);
      GlStateManager.enableRescaleNormal();
      GL11.glEnable(GL11.GL_NORMALIZE);
      GlStateManager.enableAlpha();
      GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      inst.draw(tex);
      GL11.glFrontFace(GL11.GL_CCW);
      GL11.glDisable(GL11.GL_NORMALIZE);
      if (!blend) {
         GlStateManager.disableBlend();
      }

      if (!cull) {
         GL11.glDisable(GL11.GL_CULL_FACE);
      }

      GlStateManager.popMatrix();
   }

   @Override
   public boolean shouldCombineTextures() {
      return false;
   }
}
