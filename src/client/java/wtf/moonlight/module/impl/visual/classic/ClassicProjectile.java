package wtf.moonlight.module.impl.visual.classic;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * Classic的弹道，按同样的绘制顺序实现：
 * 紫色折线 + 落点十字 + 半径 0.5 的线圈（GLU Cylinder GLU_LINE，高度 0 时 28 层圈完全重合，这里画一圈），
 * 珍珠落在顶面 / 命中实体时变黄。朝向用 EventMotion pre 的 yaw/pitch。
 * enableRender3D / disableRender3D 里的缓存类开关改走 GlStateManager。
 */
public final class ClassicProjectile implements InstanceAccess {
   private float yaw;
   private float pitch;

   public void onPreMotion(float yaw, float pitch) {
      this.yaw = yaw;
      this.pitch = pitch;
   }

   public void onRender3D() {
      boolean isBow = false;
      float pitchDifference = 0.0F;
      float motionFactor = 1.5F;
      float motionSlowdown = 0.99F;
      if (mc.player.getMainHandItem() == null) {
         return;
      }

      Item heldItem = mc.player.getMainHandItem().getItem();
      float gravity;
      float size;
      if (heldItem instanceof BowItem) {
         isBow = true;
         gravity = 0.05F;
         size = 0.3F;
         float power = mc.player.getTicksUsingItem() / 20.0F;
         power = (power * power + power * 2.0F) / 3.0F;
         if (power < 0.1) {
            return;
         }

         if (power > 1.0F) {
            power = 1.0F;
         }

         motionFactor = power * 3.0F;
      } else if (heldItem instanceof FishingRodItem) {
         gravity = 0.04F;
         size = 0.25F;
         motionSlowdown = 0.92F;
      } else if (mc.player.getMainHandItem().is(Items.SPLASH_POTION)) {
         gravity = 0.05F;
         size = 0.25F;
         pitchDifference = -20.0F;
         motionFactor = 0.5F;
      } else {
         if (!(heldItem instanceof SnowballItem) && !(heldItem instanceof EnderpearlItem) && !(heldItem instanceof EggItem) && !heldItem.equals(Items.TNT) /* 1.8 Item.getItemById(46) = tnt */) {
            return;
         }

         gravity = 0.03F;
         size = 0.25F;
      }

  // 1.8 renderPosX/Y/Z = 插值后的玩家脚下位置（1.21 的 Draw3D.cameraPos() 是相机/眼睛位置，不能直接用）
      Vec3 renderPos = mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
      double posX = renderPos.x - Mth.cos(this.yaw / 180.0F * (float)Math.PI) * 0.16F;
      double posY = renderPos.y + mc.player.getEyeHeight() - 0.1F;
      double posZ = renderPos.z - Mth.sin(this.yaw / 180.0F * (float)Math.PI) * 0.16F;
      double motionX = -Mth.sin(this.yaw / 180.0F * (float)Math.PI) * Mth.cos(this.pitch / 180.0F * (float)Math.PI) * (isBow ? 1.0 : 0.4);
      double motionY = -Mth.sin((this.pitch + pitchDifference) / 180.0F * (float)Math.PI) * (isBow ? 1.0 : 0.4);
      double motionZ = Mth.cos(this.yaw / 180.0F * (float)Math.PI) * Mth.cos(this.pitch / 180.0F * (float)Math.PI) * (isBow ? 1.0 : 0.4);
      float distance = Mth.sqrt((float)(motionX * motionX + motionY * motionY + motionZ * motionZ));
      motionX /= distance;
      motionY /= distance;
      motionZ /= distance;
      motionX *= motionFactor;
      motionY *= motionFactor;
      motionZ *= motionFactor;
      BlockHitResult landingPosition = null;
      boolean hasLanded = false;
      boolean hitEntity = false;
      enableRender3D();
      glColor(new Color(206, 89, 255, 255).getRGB());
      GL11.glLineWidth(2.0F);
      GL11.glBegin(3);

      while (!hasLanded && posY > 0.0) {
         Vec3 posBefore = new Vec3(posX, posY, posZ);
         Vec3 posAfter = new Vec3(posX + motionX, posY + motionY, posZ + motionZ);
  // 1.8 rayTraceBlocks(a, b, stopOnLiquid=false, ignoreBlockWithoutBoundingBox=true, false)，未命中返回 null
         landingPosition = mc.level.clip(new ClipContext(posBefore, posAfter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
         if (landingPosition.getType() == HitResult.Type.MISS) {
            landingPosition = null;
         }

         posBefore = new Vec3(posX, posY, posZ);
         posAfter = new Vec3(posX + motionX, posY + motionY, posZ + motionZ);
         if (landingPosition != null) {
            hasLanded = true;
            posAfter = new Vec3(landingPosition.getLocation().x, landingPosition.getLocation().y, landingPosition.getLocation().z);
         }

         AABB arrowBox = new AABB(posX - size, posY - size, posZ - size, posX + size, posY + size, posZ + size);
         List<Entity> entityList = this.getEntitiesWithinAABB(arrowBox.expandTowards(motionX, motionY, motionZ).inflate(1.0, 1.0, 1.0));

         for (Entity var18 : entityList) {
            if (var18.isPickable() && var18 != mc.player) {
               AABB var19 = var18.getBoundingBox().inflate(size, size, size);
  // 1.8 calculateIntercept 带命中面：用 AABB.clip(boxes, from, to, BlockPos.ZERO) 得到同样的面
               BlockHitResult possibleEntityLanding = AABB.clip(List.of(var19), posBefore, posAfter, BlockPos.ZERO);
               if (possibleEntityLanding != null) {
                  hitEntity = true;
                  hasLanded = true;
                  landingPosition = possibleEntityLanding;
               }
            }
         }

         posX += motionX;
         posY += motionY;
         posZ += motionZ;
         BlockPos var20 = BlockPos.containing(posX, posY, posZ);
         Block var21 = mc.level.getBlockState(var20).getBlock();
         if (var21 == Blocks.WATER) {
            motionX *= 0.6;
            motionY *= 0.6;
            motionZ *= 0.6;
         } else {
            motionX *= motionSlowdown;
            motionY *= motionSlowdown;
            motionZ *= motionSlowdown;
         }

         motionY -= gravity;
         GL11.glVertex3d(posX - Draw3D.cameraPos().x, posY - Draw3D.cameraPos().y, posZ - Draw3D.cameraPos().z);
      }

      GL11.glEnd();
      GlStateManager.pushMatrix();
      GlStateManager.translate(posX - Draw3D.cameraPos().x, posY - Draw3D.cameraPos().y, posZ - Draw3D.cameraPos().z);
      if (landingPosition != null && landingPosition.getDirection() != null) {
         int side = landingPosition.getDirection().get3DDataValue();
         if (side == 1 && heldItem instanceof EnderpearlItem) {
            glColor(new Color(255, 248, 0, 255).getRGB());
         } else if (side == 2) {
            GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
         } else if (side == 3) {
            GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
         } else if (side == 4) {
            GlStateManager.rotate(90.0F, 0.0F, 0.0F, 1.0F);
         } else if (side == 5) {
            GlStateManager.rotate(90.0F, 0.0F, 0.0F, 1.0F);
         }

         if (hitEntity) {
            glColor(new Color(255, 248, 0, 255).getRGB());
         }
      }

      this.renderPoint();
      GlStateManager.popMatrix();
      disableRender3D();
   }

   private void renderPoint() {
      GL11.glBegin(1);
      GL11.glVertex3d(-0.5, 0.0, 0.0);
      GL11.glVertex3d(0.0, 0.0, 0.0);
      GL11.glVertex3d(0.0, 0.0, -0.5);
      GL11.glVertex3d(0.0, 0.0, 0.0);
      GL11.glVertex3d(0.5, 0.0, 0.0);
      GL11.glVertex3d(0.0, 0.0, 0.0);
      GL11.glVertex3d(0.0, 0.0, 0.5);
      GL11.glVertex3d(0.0, 0.0, 0.0);
      GL11.glEnd();
      GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
  // Cylinder(GLU_LINE).draw(0.5, 0.5, 0, 256, 27)：高度 0，所有层的圈重合，等价于一圈 256 段的线环
      float da = (float)(Math.PI * 2.0 / 256.0);
      GL11.glBegin(2);

      for (int i = 0; i < 256; i++) {
         GL11.glVertex3f((float)Math.cos(i * da) * 0.5F, (float)Math.sin(i * da) * 0.5F, 0.0F);
      }

      GL11.glEnd();
   }

   private List<Entity> getEntitiesWithinAABB(AABB axisalignedBB) {
  // 1.8 按区块遍历 getEntitiesWithinAABBForEntity(mc.thePlayer, ...)；1.21 的 getEntities 同样排除玩家自己
      return new ArrayList<>(mc.level.getEntities(mc.player, axisalignedBB));
   }

   private static void enableRender3D() {
      GlStateManager.depthMask(false);
      GlStateManager.disableDepth();
      GlStateManager.disableAlpha();
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.blendFunc(770, 771);
      GL11.glEnable(2848);
      GL11.glHint(3154, 4354);
      GL11.glLineWidth(1.0F);
   }

   private static void disableRender3D() {
      GlStateManager.depthMask(true);
      GlStateManager.enableDepth();
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
      GlStateManager.enableAlpha();
      GL11.glDisable(2848);
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  // RenderUtil.color(int)：glColor4ub；走 GlStateManager 以免缓存颜色失步
   private static void glColor(int color) {
      GlStateManager.color((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >> 24 & 0xFF) / 255.0F);
   }
}
