package wtf.moonlight.mixin.visual;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.module.impl.fun.ItemSpin;

/**
 * Fun &gt; Item Spin（物品旋转）：第一人称物品的矩阵上多乘一次旋转。
 * <p>
 * 选 renderItem 而不是 submitArmWithItem：这个点的 pose 已经平移/旋转到物品挂手的位置，
 * 原版的吃、喝、拉弓手势也都算完了，绕当前原点转就是“东西在手里转”。第三人称和 GUI 里的
 * 物品走别的路径，ItemSpin 按 ItemDisplayContext 自己挡掉。
 * <p>
 * HEAD 里 pushPose、RETURN 里 popPose，成对出现，矩阵不会漏出去。
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemSpinMixin {
   @Unique
   private boolean ed$spinPushed;

   @Inject(method = "renderItem", at = @At("HEAD"))
   private void ed$spinBegin(LivingEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
      this.ed$spinPushed = false;
      try {
         this.ed$spinPushed = ItemSpin.push(pose, entity, context, stack);
      } catch (Throwable ignored) {
         // 玩具坏了不能吃掉一帧
      }
   }

   @Inject(method = "renderItem", at = @At("RETURN"))
   private void ed$spinEnd(LivingEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack pose,
                           SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
      ItemSpin.pop(pose, this.ed$spinPushed);
      this.ed$spinPushed = false;
   }
}
