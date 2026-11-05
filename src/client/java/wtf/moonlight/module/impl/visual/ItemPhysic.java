package wtf.moonlight.module.impl.visual;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.cubk.EventTarget;
import java.util.Random;
// EdMoonlight-PORT: 1.8 import net.minecraft.block.material.Material
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.RenderHelper;
// EdMoonlight-PORT: 1.8 import net.minecraft.client.renderer.block.model.ItemCameraTransforms
// EdMoonlight-PORT: 1.8 import net.minecraft.client.renderer.entity.RenderItem
// EdMoonlight-PORT: 1.8 import net.minecraft.client.renderer.entity.RenderManager
// EdMoonlight-PORT: 1.8 import net.minecraft.client.renderer.texture.TextureMap
// EdMoonlight-PORT: 1.8 import net.minecraft.client.resources.model.IBakedModel
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * ItemPhysic Lite 1.3 (CreativeMD) 移植：掉落物平躺在地面，空中/水中翻滚。
 * 原 mod 用 ASM 替换 RenderEntityItem.doRender 与 ItemEntity.setPositionAndRotation2，
 * 这里由这两个方法在模块开启时分发到本类。Forge 的 FluidRegistry 用原版水/岩浆材质代替（密度 1000/3000）。
 */
@ModuleInfo(
   name = "ItemPhysic",
   category = Categor.Visual
)
public class ItemPhysic extends Module {
   private final SliderValue rotateSpeed = new SliderValue("Rotate Speed", 1.0F, 0.0F, 10.0F, 0.1F, this);
   private final Random random = new Random();
   // 原 mod 的 ClientPhysic.tick：每帧结束时记录，渲染时用距上一帧的时间算翻滚角度
   private long tick = System.nanoTime();

   public static ItemPhysic active() {
      ItemPhysic module = Client.INSTANCE.getModuleManager().getModule(ItemPhysic.class);
      return module != null && module.isEnabled() ? module : null;
   }

   @Override
   public void onEnable() {
      this.tick = System.nanoTime();
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      this.tick = System.nanoTime();
   }

   /**
    * Hook (ItemEntityRenderer.submit). Same transforms as 1.8; the model is drawn without the 1.21 GROUND display
    * transform (undone below), like 1.8 rendered the baked model with only its own ground transform (none for items).
    */
   public boolean submit(net.minecraft.client.renderer.entity.state.ItemEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack pose,
                         net.minecraft.client.renderer.SubmitNodeCollector collector) {
      if (!(RenderStates.entity(state) instanceof ItemEntity item)) {
         return false;
      }

      // 防止关闭期间/卡顿后第一帧转出一个巨大的角度
      long elapsed = Math.min(System.nanoTime() - this.tick, 250_000_000L);
      double rotation = elapsed / 2500000.0 * this.rotateSpeed.getValue();
      if (mc.gui.screen() != null || !mc.isWindowActive()) {
         rotation = 0.0;
      }

      ItemStack itemstack = item.getItem();
      this.random.setSeed(state.seed);
      boolean is3D = state.item.usesBlockLight();
      int count = getModelCount(itemstack);
      pose.pushPose();
      if (is3D) {
         pose.scale(0.5F, 0.5F, 0.5F);
      }

      pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90.0F));
      pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(item.getYRot()));
      pose.translate(0.0, 0.0, is3D ? -0.08 : -0.04);
      if (is3D) {
         if (!item.onGround()) {
            double spin = rotation * 2.0;
            int density = getFluidDensity(item, false);
            if (density == 0) {
               density = getFluidDensity(item, true);
            }

            if (density != 0) {
               spin /= density / 1000 * 10;
            }

            item.setXRot((float)(item.getXRot() + spin));
         }
      } else if (!Double.isNaN(item.getX()) && !Double.isNaN(item.getY()) && !Double.isNaN(item.getZ()) && item.level() != null) {
         if (item.onGround()) {
            item.setXRot(0.0F);
         } else {
            double spin = rotation * 2.0;
            int density = getFluidDensity(item, false);
            if (density != 0) {
               spin /= density / 1000 * 10;
            }

            item.setXRot((float)(item.getXRot() + spin));
         }
      }

      pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(item.getXRot()));
      net.minecraft.client.resources.model.cuboid.ItemTransform ground = RenderStates.firstTransform(state.item);

      for (int k = 0; k < count; k++) {
         pose.pushPose();
         if (is3D && k > 0) {
            float f7 = (this.random.nextFloat() * 2.0F - 1.0F) * 0.15F;
            float f9 = (this.random.nextFloat() * 2.0F - 1.0F) * 0.15F;
            float f6 = (this.random.nextFloat() * 2.0F - 1.0F) * 0.15F;
            pose.translate(f7, f9, f6);
         }

         // 1.8 RenderItem.renderItem(stack, model) draws the baked model at half size
         pose.scale(0.5F, 0.5F, 0.5F);
         if (ground != net.minecraft.client.resources.model.cuboid.ItemTransform.NO_TRANSFORM) {
            pose.scale(1.0F / ground.scale().x(), 1.0F / ground.scale().y(), 1.0F / ground.scale().z());
            pose.mulPose(new org.joml.Quaternionf().rotationXYZ(
               (float)Math.toRadians(ground.rotation().x()), (float)Math.toRadians(ground.rotation().y()), (float)Math.toRadians(ground.rotation().z())).invert());
            pose.translate(-ground.translation().x(), -ground.translation().y(), -ground.translation().z());
         }

         state.item.submit(pose, collector, state.lightCoords, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, state.outlineColor);
         pose.popPose();
         if (!is3D) {
            pose.translate(0.0F, 0.0F, 0.05375F);
         }
      }

      pose.popPose();
      return true;
   }

   private static int getModelCount(ItemStack stack) {
      if (stack.getCount() > 48) {
         return 5;
      } else if (stack.getCount() > 32) {
         return 4;
      } else if (stack.getCount() > 16) {
         return 3;
      } else {
         return stack.getCount() > 1 ? 2 : 1;
      }
   }

   /** ServerPhysic.getFluid 的原版版本：返回流体密度，没有流体返回 0。 */
   private static int getFluidDensity(ItemEntity item, boolean below) {
      double d0 = item.getY() + item.getEyeHeight();
      int j = Mth.floor(d0);
      if (below) {
         j--;
      }

      BlockPos pos = new BlockPos(Mth.floor(item.getX()), j, Mth.floor(item.getZ()));
      net.minecraft.world.level.material.FluidState fluid = item.level().getFluidState(pos);
      if (fluid.is(net.minecraft.tags.FluidTags.WATER)) {
         return 1000;
      } else {
         return fluid.is(net.minecraft.tags.FluidTags.LAVA) ? 3000 : 0;
      }
   }
}
