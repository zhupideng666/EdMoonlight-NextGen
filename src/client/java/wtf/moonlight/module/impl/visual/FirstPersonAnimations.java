package wtf.moonlight.module.impl.visual;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import wtf.moonlight.Client;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.module.impl.combat.KillAura;

/**
 * EdMoonlight 1.21: the first-person item transforms of the 1.8 ItemRenderer (Animations block / swing modes,
 * 1.7 blockhit / punching, KillAura blocking display), copied 1:1 and applied to the 1.21 PoseStack.
 * Generated from the 1.8 source by _kimi/port_firstperson.py, then reviewed; see {@link #render}.
 */
final class FirstPersonAnimations {
   private final Minecraft mc = Minecraft.getInstance();
   ItemStack itemToRender;
   float equippedProgress;
   float prevEquippedProgress;
   private float nightXSpinAngle;
   private long nightXSpinLastTime = System.currentTimeMillis();

  /**
  * 1.8 renderItemInFirstPerson for the main hand, minus the parts 1.21 does itself (camera / arm-lag rotations,
  * lightmap, the arm and maps). {@code equipProgress} = 1 - lerped hand height, {@code rawHeight} = 1.8 equippedProgress.
  * Applies the 1.8 transforms to {@code pose} and returns true, or returns false to leave the hand to vanilla
  * (module off and not showing a block). The caller then draws the item with the 1.8 display transform.
  */
  /** ClickGUI preview: forces the 1.8 path and the blocking state (null = normal game logic). */
   static Boolean previewBlocking;

   boolean apply(PoseStack pose, ItemStack stack, float partialTicks, float equipProgress, float rawHeight, float swingProgress) {
      this.itemToRender = stack.isEmpty() ? null : stack;
      this.equippedProgress = rawHeight;
      this.prevEquippedProgress = rawHeight;
      T.pose = pose;
      {
         KillAura aura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
         Animations animations = Client.INSTANCE.getModuleManager().getModule(Animations.class);
  // ArmorBreaker Spoof 模式下手部被覆盖渲染成最好的剑：真实 AutoBlock 实际处于防砍状态时
  // （isBlocking，即发完 C08 到发 C07 解防之间）才渲染防砍，攻击间隙（解防窗口）正常挥剑。
  // Fake 单独使用本地显示条件，不设置实际格挡状态。
         boolean fakeBlock = aura.isFakeBlocking();
         boolean spoofBlock0 = SpoofSlotComponent.hasVisualOverride()
            && aura.isEnabled()
            && !aura.autoBlock.is("None")
            && aura.target != null
            && (aura.autoBlock.is("Fake") ? fakeBlock : aura.isBlocking);
         boolean spoofBlock = spoofBlock0;
         net.minecraft.client.player.LocalPlayer abstractclientplayer = mc.player;
         float var9 = Mth.sin(Mth.sqrt(swingProgress) * Mth.PI);
         boolean anim = animations.isEnabled();
  // Only legacy sword use, KillAura, and visual spoofing select BLOCK; modern offhand use keeps the normal main-hand pose.
         boolean sword = this.itemToRender != null && wtf.moonlight.util.player.InventoryUtil.isSword(this.itemToRender);
         boolean auraBlock = previewBlocking == null && aura.isHoldingSword()
            && (aura.autoBlock.is("Fake") ? fakeBlock
               : aura.forceDisplayBlocking.get() && aura.renderBlocking || !aura.forceDisplayBlocking.get() && aura.isBlocking);
         boolean using = previewBlocking != null ? previewBlocking : abstractclientplayer.getUseItemRemainingTicks() > 0;
         boolean legacySwordBlock = sword && (previewBlocking != null ? previewBlocking
            : wtf.moonlight.util.LegacyCombat.isSwordBlocking(abstractclientplayer, this.itemToRender));
         if (previewBlocking != null) {
            spoofBlock = false;
         }
         if (this.itemToRender == null || this.itemToRender.is(net.minecraft.world.item.Items.FILLED_MAP)) {
            return false;
         }

         if (previewBlocking == null && !anim && !auraBlock && !spoofBlock && !legacySwordBlock) {
            return false;
         }

         if (anim && !mc.player.getMainHandItem().isEmpty()) {
            T.translate(
               animations.itemXValue.getValue().floatValue(), animations.itemYValue.getValue().floatValue(), animations.itemZValue.getValue().floatValue()
            );
         }

         float var15 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
  // Legacy CancelEquip：防砍时总是取消切换动画；非防砍仅在关闭 BlockingOnly 时取消
         float rawEquipProgress = equipProgress;
         boolean cancelEquip = animations.isEnabled() && animations.cancelEquip.get();
         float blockEquipProgress = cancelEquip ? 0.0F : equipProgress;
         if (cancelEquip && !animations.cancelEquipBlockingOnly.get()) {
            equipProgress = 0.0F;
         }

         {
            if (using || auraBlock || spoofBlock) {
               ItemUseAnimation enumaction = auraBlock || spoofBlock || legacySwordBlock ? ItemUseAnimation.BLOCK : this.itemToRender.getUseAnimation();
               label134:
               switch (enumaction) {
                  case NONE:
                     this.transformFirstPersonItem(equipProgress, anim ? 0.0F : swingProgress);
                     break;
                  case EAT:
                  case DRINK:
  // Orange punching：吃东西/喝药等使用物品时的挥动，独立开关
                     this.performDrinking(abstractclientplayer, partialTicks);
                     this.transformFirstPersonItem(equipProgress, !animations.punching.get() ? 0.0F : swingProgress);
                     break;
                  case BLOCK:
                     equipProgress = blockEquipProgress;
  // Orange blockhit：关闭时防砍不渲染挥动，不影响 punching
                     if (!animations.blockhit.get()) {
                        swingProgress = 0.0F;
                        var9 = 0.0F;
                        var15 = 0.0F;
                     }
  // Animations 模块关闭时完全回退原版 1.8 防砍，不套用任何自定义模式/偏移
                     if (!anim) {
                        this.transformFirstPersonItem(equipProgress, swingProgress);
                        this.doBlockTransformations();
                        break;
                     }
                     if (!mc.player.getMainHandItem().isEmpty()) {
                        T.translate(
                           animations.blockXValue.getValue().floatValue(),
                           animations.blockYValue.getValue().floatValue(),
                           animations.blockZValue.getValue().floatValue()
                        );
                     }

                     float var151 = Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI));
                     String var13 = animations.type.getValue();
                     switch (var13) {
                        case "Lunar":
                           this.transformFirstPersonItemLunar(swingProgress);
                           this.doBlockTransformations();
                           T.translate(-0.5, 0.2, 0.0);
                           break label134;
                        case "Jigsaw":
                           this.transformFirstPersonItem(0.1F, swingProgress);
                           this.doBlockTransformations();
                           T.translate(-0.5, 0.0, 0.0);
                           break label134;
                        case "Debug":
                           this.transformFirstPersonItem(0.2F, swingProgress);
                           this.doBlockTransformations();
                           T.translate(-0.5, 0.2, 0.0);
                           break label134;
                        case "Push":
                           this.transformFirstPersonItem(this.equippedProgress, swingProgress);
                           this.doBlockTransformations();
                           T.rotate(-Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI)) * 35.0F, -8.0F, -0.0F, 9.0F);
                           T.rotate(-Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI)) * 10.0F, 1.0F, -0.4F, -0.5F);
                           break label134;
                        case "1.7":
                           this.transformFirstPersonItem(equipProgress, swingProgress);
                           this.doBlockTransformations();
                           break label134;
                        case "Exhibition":
                           this.renderExhibitionBlock(equipProgress, swingProgress, animations);
                           break label134;
                        case "Swing":
                           T.translate(0.015F, 0.12F, 0.0);
                           T.translate(0.015F, var15 * 0.055, 0.015F);
                           this.transformFirstPersonItem(equipProgress, swingProgress);
                           T.rotate(var15 * 14.0F, -6.0F, -var15 / 20.0F, 0.0F);
                           T.rotate(var15 * 21.0F, 2.0F, -var15 / 4.0F, 0.0F);
                           T.translate(0.015F, var15 * 0.05, 0.015F);
                           this.doBlockTransformations();
                           break label134;
                        case "Swong":
                           T.translate(-0.03, var151 * 0.062F, var151 * 0.0F);
                           T.translate(0.025, 0.09615, 0.0);
                           this.transformFirstPersonItem(equipProgress / 3.0F, swingProgress);
                           T.rotate(-var151 * 9.0F, -var151 / 20.0F, -var151 / 20.0F, 1.0F);
                           T.rotate(-var151 * 55.0F, 1.2F, var151 / 4.0F, 0.36F);
                           if (mc.player.isShiftKeyDown()) {
                              T.translate(-0.05, -0.05, 0.0);
                           }

                           this.doBlockTransformations();
                           break label134;
                        case "Swonk":
                           float f7 = Mth.sin((float)(Mth.sqrt(swingProgress) * 3.1));
                           T.translate(0.0, 0.12, 0.0);
                           T.translate(0.0, f7 * 0.05, 0.0);
                           this.transformFirstPersonItem(equipProgress / 2.0F, swingProgress);
                           T.rotate(-f7 * 51.0F / 10.0F, -1.0F, 0.0F, 0.0F);
                           T.rotate(-f7 * 51.0F / 5.0F, f7 / 5.0F, -2.0F, 0.0F);
                           T.rotate(-f7 * 51.0F / 3.0F, 1.0F, f7 / 2.0F, -1.0F);
                           T.rotate(-f7 * 51.0F / 30.0F, 0.0F, -1.0F, 0.0F);
                           this.doBlockTransformations();
                           if (mc.player.isShiftKeyDown()) {
                              T.translate(0.0, 0.15, 0.0);
                           }
                           break label134;
                        case "Swung":
                           float smooth = swingProgress * 0.8F - swingProgress * swingProgress * 0.8F;
                           T.translate(0.56F, -0.52F, -0.71999997F);
                           T.translate(0.0F, equipProgress * -0.15F, 0.0F);
                           T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
                           T.rotate(smooth * -90.0F, 0.0F, 1.0F, 0.0F);
                           T.scale(0.37F, 0.37F, 0.37F);
                           this.doBlockTransformations();
                           break label134;
                        case "Swang":
                           float var16 = Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI));
                           T.translate(0.015F, 0.12F, 0.0);
                           T.translate(0.015F, var16 * 0.0666, 0.015F);
                           this.transformFirstPersonItem(equipProgress / 2.0F, swingProgress);
                           T.rotate(var16 * 14.0F, 2.0F, -var16 / 10.0F, 6.0F);
                           T.rotate(var16 * 35.0F, 0.98F, -var16 / 1.5F, 0.0F);
                           this.doBlockTransformations();
                           T.translate(0.015F, var16 * 0.05, 0.015F);
                           break label134;
                        case "Swank":
                           T.translate(-0.1F, 0.15F, 0.0);
                           this.transformFirstPersonItem(equipProgress / 2.0F, swingProgress);
                           float var14 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
                           T.rotate(var14 * 30.0F, -var14, -0.0F, 9.0F);
                           T.rotate(var14 * 40.0F, 1.0F, -var14, -0.0F);
                           this.doBlockTransformations();
                           break label134;
                        case "Swack":
                           float sw0ng = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
                           this.transformFirstPersonItem(equipProgress, swingProgress);
                           T.scale(0.7, 0.7, 0.7);
                           T.translate(-0.9, 0.7, 0.1);
                           T.rotate(-sw0ng * 29.0F, 7.0F, -0.6F, -0.0F);
                           T.rotate(-sw0ng * 10.0F / 2.0F, -12.0F, 0.0F, 9.0F);
                           T.rotate(-sw0ng * 17.0F, -1.0F, -0.6F, -0.7F);
                           T.translate(sw0ng / 2.5F, 0.1F, sw0ng / 2.5F);
                           this.doBlockTransformations();
                           break label134;
                        case "Leaked":
                           float swingscale = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI) * 0.05F;
                           this.transformFirstPersonItem(equipProgress, swingProgress);
                           this.doBlockTransformations();
                           T.scale(1.0F + swingscale, 1.0F + swingscale, 1.0F + swingscale);
                           T.rotate(-Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI)) * 20.0F, 0.0F, 1.2F, -0.8F);
                           T.rotate(-Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI)) * 30.0F, 1.0F, 0.0F, 0.0F);
                           break label134;
                        case "Jello":
                           T.translate(0.56F, -0.52F, -0.71999997F);
                           T.translate(0.0F, -0.0F, 0.0F);
                           T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
                           float var3 = Mth.sin(0.0F);
                           float var4 = Mth.sin((float)(Mth.sqrt(0.0F) * Math.PI));
                           T.rotate(var3 * -20.0F, 0.0F, 1.0F, 0.0F);
                           T.rotate(var4 * -20.0F, 0.0F, 0.0F, 1.0F);
                           T.rotate(var4 * -80.0F, 1.0F, 0.0F, 0.0F);
                           T.scale(0.4F, 0.4F, 0.4F);
                           T.translate(-0.5F, 0.2F, 0.0F);
                           T.rotate(30.0F, 0.0F, 1.0F, 0.0F);
                           T.rotate(-80.0F, 1.0F, 0.0F, 0.0F);
                           T.rotate(60.0F, 0.0F, 1.0F, 0.0F);
                           int alpha = (int)Math.min(
                              255L,
                              (
                                    System.currentTimeMillis() % 255L > 127L
                                       ? Math.abs(Math.abs(System.currentTimeMillis()) % 255L - 255L)
                                       : System.currentTimeMillis() % 255L
                                 )
  * 2L
                           );
                           T.translate(0.3F, -0.0F, 0.4F);
                           T.rotate(0.0F, 0.0F, 0.0F, 1.0F);
                           T.translate(0.0F, 0.5F, 0.0F);
                           T.rotate(90.0F, 1.0F, 0.0F, -1.0F);
                           T.translate(0.6F, 0.5F, 0.0F);
                           T.rotate(-90.0F, 1.0F, 0.0F, -1.0F);
                           T.rotate(-10.0F, 1.0F, 0.0F, -1.0F);
                           T.rotate(mc.player.swinging ? -alpha / 5.0F : 1.0F, 1.0F, -0.0F, 1.0F);
                           break label134;
                        case "Smooth":
                           this.transformFirstPersonItem(equipProgress / 1.5F, swingProgress);
                           this.doBlockTransformations();
                           T.translate(-0.05F, 0.3F, 0.3F);
                           T.rotate(-var9 * 140.0F, 8.0F, 0.0F, 8.0F);
                           T.rotate(var9 * 90.0F, 8.0F, 0.0F, 8.0F);
                           break label134;
                        case "Ethereal":
                           this.transformFirstPersonItem(equipProgress, swingProgress);
                           this.doBlockTransformations();
                           T.translate(-0.05F, 0.2F, 0.2F);
                           T.rotate(-var9 * 70.0F / 2.0F, -8.0F, -0.0F, 9.0F);
                           T.rotate(-var9 * 70.0F, 1.0F, -0.4F, -0.0F);
                           break label134;
                        case "E":
                           float f8 = Mth.sin((float)(Mth.sqrt(swingProgress) * Math.PI));
                           T.translate(0.05, f8 * 0.062F, f8 * 0.0F);
                           T.translate(0.025, 0.1115, 0.0);
                           this.transformFirstPersonItem(equipProgress / 2.0F, swingProgress);
                           T.rotate(-f8 * -2.0F, -f8 / 20.0F, -f8 / -20.0F, 1.0F);
                           T.rotate(-f8 * 25.0F, 10.0F, f8 / 10.0F, 0.15F);
                           if (mc.player.isShiftKeyDown()) {
                              T.translate(0.0, 0.15, 0.0);
                           }

                           this.doBlockTransformations();
                           break label134;
                        case "1.8 Loser":
                           T.translate(0.0, 0.12, 0.0);
  // 传真实 swingProgress（与原版 1.8 BLOCK 分支一致），否则 1.7 Blockhit 的挥剑被吃光
                           this.transformFirstPersonItem(equipProgress, swingProgress);
                           this.doBlockTransformations();
                           break label134;
                        default:
                           this.renderLegacyBlock(var13, equipProgress, rawEquipProgress, cancelEquip, swingProgress, animations);
                           break label134;
                     }
                  case BOW:
                     this.transformFirstPersonItem(equipProgress, swingProgress);
                     this.doBowTransformations(partialTicks, abstractclientplayer);
                     break;
                  default:
  // 1.21-only use animations (trident, crossbow, spyglass …): vanilla
                     if (!anim) {
                        return false;
                     }

                     this.transformFirstPersonItem(equipProgress, swingProgress);
               }
            } else if (anim) {
               this.renderLegacySwing(animations.swingAnim.getValue(), equipProgress, swingProgress);
            } else {
               this.doItemUsedTransformations(swingProgress);
               this.transformFirstPersonItem(equipProgress, swingProgress);
            }
         }

         return true;
      }
   }

   void performDrinking(net.minecraft.client.player.AbstractClientPlayer clientPlayer, float partialTicks) {
      float f = clientPlayer.getUseItemRemainingTicks() - partialTicks + 1.0F;
      float f2 = f / this.itemToRender.getUseDuration(mc.player);
      float f3 = Mth.abs(Mth.cos(f / 4.0F * (float) Math.PI) * 0.1F);
      if (f2 >= 0.8F) {
         f3 = 0.0F;
      }

      T.translate(0.0F, f3, 0.0F);
      float f4 = 1.0F - (float)Math.pow(f2, 27.0);
      T.translate(f4 * 0.6F, f4 * -0.5F, f4 * 0.0F);
      T.rotate(f4 * 90.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(f4 * 10.0F, 1.0F, 0.0F, 0.0F);
      T.rotate(f4 * 30.0F, 0.0F, 0.0F, 1.0F);
   }

   void transformFirstPersonItem(float equipProgress, float swingProgress) {
      Animations animations = Client.INSTANCE.getModuleManager().getModule(Animations.class);
      boolean rod = animations.oldRod.get()
         && this.itemToRender != null
         && this.itemToRender.getItem() instanceof net.minecraft.world.item.FishingRodItem;
      double size = (rod ? 0.3 : 0.4) + (animations.isEnabled() ? animations.scaleValue.getValue().floatValue() * 0.01 : 0.0);
      T.translate(rod ? 0.4F : 0.56F, rod ? -0.42F : -0.52F, -0.71999997F);
      T.translate(0.0F, equipProgress * -0.6F, 0.0F);
      T.rotate(rod ? 50.0F : 45.0F, 0.0F, 1.0F, 0.0F);
      float f = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
      float f1 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
      T.rotate(f * -20.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(f1 * -20.0F, 0.0F, 0.0F, 1.0F);
      T.rotate(f1 * -80.0F, 1.0F, 0.0F, 0.0F);
      T.scale(size, size, size);
   }

   void doBowTransformations(float partialTicks, net.minecraft.client.player.AbstractClientPlayer clientPlayer) {
      T.rotate(-18.0F, 0.0F, 0.0F, 1.0F);
      T.rotate(-12.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(-8.0F, 1.0F, 0.0F, 0.0F);
      T.translate(-0.9F, 0.2F, 0.0F);
      float f = this.itemToRender.getUseDuration(mc.player) - (clientPlayer.getUseItemRemainingTicks() - partialTicks + 1.0F);
      float f2 = f / 20.0F;
      f2 = (f2 * f2 + f2 * 2.0F) / 3.0F;
      if (f2 > 1.0F) {
         f2 = 1.0F;
      }

      if (f2 > 0.1F) {
         float f3 = Mth.sin((f - 0.1F) * 1.3F);
         float f4 = f2 - 0.1F;
         float f5 = f3 * f4;
         T.translate(f5 * 0.0F, f5 * 0.01F, f5 * 0.0F);
      }

      T.translate(f2 * 0.0F, f2 * 0.0F, f2 * 0.1F);
      T.scale(1.0F, 1.0F, 1.0F + f2 * 0.2F);
   }

   void doBlockTransformations() {
      T.translate(-0.5F, 0.2F, 0.0F);
      T.rotate(30.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(-80.0F, 1.0F, 0.0F, 0.0F);
      T.rotate(60.0F, 0.0F, 1.0F, 0.0F);
   }

   void renderExhibitionBlock(float equipProgress, float swingProgress, Animations animations) {
      float sine = Mth.sin(Mth.sqrt(swingProgress) * (float)Math.PI);
      T.translate(0.56F, -0.52F + equipProgress * -0.6F, -0.72F);
      T.translate(0.0F, -0.1F, 0.0F);
      T.translate(0.1F, 0.4F, -0.1F);
  // Exhibition replaces the swing rotations, but still needs the legacy held-item and block poses.
      T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
      Quaternionf rotation = new Quaternionf().rotationAxis(
         (float)Math.toRadians(-sine * 30.0F), sine / 2.0F, 0.0F, 9.0F
      ).rotateAxis(
         (float)Math.toRadians(-sine * 50.0F), 0.8F, sine / 2.0F, 0.0F
      );
      T.pose.mulPose(rotation);
      T.translate(0.0F, animations.exhibitionY.getValue() - 0.2F, 0.0F);
      double size = 0.4 + animations.scaleValue.getValue() * 0.01;
      T.scale(size, size, size);
      this.doBlockTransformations();
   }

   void transformFirstPersonItemLunar(float swingProgress) {
      T.translate(0.07F, -0.14F, -0.11F);
      T.translate(0.56F, -0.52F, -0.71999997F);
      T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
      float f = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
      float f1 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
      T.rotate(f * -20.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(f1 * -20.0F, 0.0F, 0.0F, 1.0F);
      T.rotate(f1 * -80.0F, 1.0F, 0.0F, 0.0F);
      T.scale(0.4F, 0.4F, 0.4F);
   }

   public void attemptSwing() {
      Animations animations = Client.INSTANCE.getModuleManager().getModule(Animations.class);
  // Orange：重新触发挥动由 punching 控制（任意使用中的物品，含防砍），blockhit 只管防砍时的渲染
      if (!animations.punching.get()) {
         return;
      }

      net.minecraft.client.player.LocalPlayer player = mc.player;
      if (player == null || player.getUseItemRemainingTicks() <= 0) {
         return;
      }

      if (!this.mc.options.keyAttack.isDown() || !this.mc.options.keyUse.isDown()) {
         return;
      }

      net.minecraft.world.phys.HitResult mouseOver = this.mc.hitResult;
      if (mouseOver == null || mouseOver.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
         return;
      }

      this.swingItem(player);
   }

   void swingItem(net.minecraft.client.player.LocalPlayer player) {
      int swingAnimationEnd = player.hasEffect(net.minecraft.world.effect.MobEffects.HASTE)
         ? 6 - (1 + player.getEffect(net.minecraft.world.effect.MobEffects.HASTE).getAmplifier())
         : (player.hasEffect(net.minecraft.world.effect.MobEffects.MINING_FATIGUE) ? 6 + (1 + player.getEffect(net.minecraft.world.effect.MobEffects.MINING_FATIGUE).getAmplifier()) * 2 : 6);
      if (!player.swinging || player.swingTime >= swingAnimationEnd / 2 || player.swingTime < 0) {
         player.swingTime = -1;
         player.swinging = true;
      }
   }

   void doItemUsedTransformations(float swingProgress) {
      float f = -0.4F * Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
      float f1 = 0.2F * Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI * 2.0F);
      float f2 = -0.2F * Mth.sin(swingProgress * (float) Math.PI);
      T.translate(f, f1, f2);
   }

   void renderLegacySwing(String mode, float equipProgress, float swingProgress) {
      switch (mode) {
         case "1.7":
            if (swingProgress != 0.0F) {
               T.scale(0.85F, 0.85F, 0.85F);
               T.translate(-0.06F, 0.003F, 0.05F);
            }

            this.doItemUsedTransformations(swingProgress);
            this.transformFirstPersonItem(equipProgress, swingProgress);
            break;
         case "Surge":
            this.transformFirstPersonItem(equipProgress, swingProgress);
            break;
         case "Smooth":
            this.transformFirstPersonItem(equipProgress, swingProgress);
            this.doItemUsedTransformations(swingProgress);
            break;
         case "Dash":
            this.doItemUsedTransformations(swingProgress);
            this.transformFirstPersonItem(equipProgress, 0.0F);
            this.doItemUsedTransformations(swingProgress);
            break;
         default:
            this.doItemUsedTransformations(swingProgress);
            this.transformFirstPersonItem(equipProgress, swingProgress);
      }
   }

   void renderLegacyBlock(String mode, float ep, float rawEp, boolean cancelEquip, float sp, Animations animations) {
      float sq = Mth.sin(Mth.sqrt(sp) * (float) Math.PI);
      float sqr = Mth.sin(sp * sp * (float) Math.PI);
      switch (mode) {
         case "1.8 (Legacy)":
  // 原版传 0.0F 会吃掉 1.7 Blockhit 的挥剑；传真实 sp，静止时与原版一致
            this.transformFirstPersonItem(ep, sp);
            this.doBlockTransformations();
            break;
         case "Swing (Legacy)":
            this.transformFirstPersonItem(ep, sp);
            this.doBlockTransformations();
            break;
         case "Hide":
            this.renderLegacySwing(animations.swingAnim.getValue(), ep, sp);
            break;
         case "Old":
            T.translate(0.08, -0.14, -0.05);
            this.transformFirstPersonItem(ep, sp);
            this.doBlockTransformations();
            T.translate(-0.35F, 0.2F, 0.0F);
            break;
         case "Push (Legacy)":
            this.transformFirstPersonItem(ep / 2.5F, sp);
            T.rotate(-sq * 40.0F / 2.0F, sq / 2.0F, 1.0F, 4.0F);
            T.rotate(-sq * 30.0F, 1.0F, sq / 3.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Dash":
            this.transformFirstPersonItem(ep / 2.4F, sp);
            T.rotate(-sq * 22.0F, sq / 2.0F, 0.0, 9.0);
            T.rotate(-sq * 50.0F, 0.8F, sq / 2.0F, 0.0);
            this.doBlockTransformations();
            break;
         case "Slash":
            T.translate(0.08, 0.08, 0.0);
            this.transformFirstPersonItem(ep / 1.4F, sp);
            this.doBlockTransformations();
            T.rotate(-sq * 70.0F, 5.0F, 13.0F, 50.0F);
            break;
         case "Slide":
            T.translate(0.08, -0.11, -0.07);
            this.transformFirstPersonItem(ep / 1.5F, sp);
            this.doBlockTransformations();
            T.translate(-0.4F, 0.28F, 0.0F);
            T.rotate(-sq * 35.0F, -8.0F, -0.0F, 9.0F);
            T.rotate(-sq * 70.0F, 1.0F, -0.4F, -0.0F);
            break;
         case "Scale":
  // 原版此模式无挥动旋转（绕零轴旋转为空操作，已省略）；补回标准挥剑旋转，否则 1.7 Blockhit 挥剑不可见
            T.translate(0.84, -0.77, -1.1);
            T.translate(0.56F, -0.52F, -0.71999997F);
            T.translate(0.0F, ep / 0.8F * -0.8F, 0.0F);
            T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
            float scaleF = Mth.sin(sp * sp * (float) Math.PI);
            float scaleF1 = Mth.sin(Mth.sqrt(sp) * (float) Math.PI);
            T.rotate(scaleF * -20.0F, 0.0F, 1.0F, 0.0F);
            T.rotate(scaleF1 * -20.0F, 0.0F, 0.0F, 1.0F);
            T.rotate(scaleF1 * -80.0F, 1.0F, 0.0F, 0.0F);
            this.doBlockTransformations();
            break;
         case "Swank (Legacy)":
            this.transformFirstPersonItem(ep / 2.0F, sp);
            T.rotate(sq * 30.0F / 2.0F, -sq, -0.0F, 9.0F);
            T.rotate(sq * 40.0F, 1.0F, -sq / 2.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Swang (Legacy)":
            T.translate(0.0, 0.03, 0.0);
            this.transformFirstPersonItem(ep / 2.5F, sp);
            T.rotate(-sq * 74.0F / 2.0F, sq / 2.0F, 1.0F, 4.0F);
            T.rotate(-sq * 52.0F, 1.0F, sq / 3.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Swonk (Legacy)":
            T.translate(0.0, 0.03, 0.0);
            this.transformFirstPersonItem(ep / 1.8F, sp);
            T.rotate(-sq * -30.0F / 2.0F, sq / 2.0F, 1.0, 4.0);
            T.rotate(-sq * 7.5F, 1.0, sq / 3.0F, -0.0);
            this.doBlockTransformations();
            break;
         case "Stella":
            this.transformFirstPersonItem(cancelEquip ? -0.1F : rawEp - 0.08333333F, sp);
            T.translate(-0.5F, 0.3F, -0.2F);
            T.rotate(32.0F, 0.0F, 1.0F, 0.0F);
            T.rotate(-70.0F, 1.0F, 0.0F, 0.0F);
            T.rotate(40.0F, 0.0F, 1.0F, 0.0F);
            break;
         case "Small":
            T.translate(-0.01, 0.03, -0.24);
            this.transformFirstPersonItem(ep, sp);
            this.doBlockTransformations();
            break;
         case "Edit":
            T.translate(-0.04, 0.06, 0.0);
            this.transformFirstPersonItem(ep / 1.4F, sp);
            T.rotate(sq * 16.0F / 2.0F, -sq, -0.0F, 2.0F);
            T.rotate(sq * 22.0F, 1.0F, -sq / 3.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Rhys":
            T.translate(0.0, 0.19, 0.0);
            this.transformFirstPersonItem(ep / 1.4F, sp);
            T.translate(0.41F, -0.25F, -0.5555557F);
            T.rotate(35.0F, 0.0F, 1.5F, 0.0F);
            T.rotate(sq * -12.0F, 0.0F, 0.0F, 1.0F);
            T.rotate(sq * -65.0F, 1.0F, 0.0F, 0.0F);
            this.doBlockTransformations();
            break;
         case "Stab":
            T.translate(-0.25, 0.45, 0.8);
            this.transformFirstPersonItem(ep / 1.5F, sp);
            T.translate(0.6F, 0.3F, -0.6F + -sq * 0.7);
            T.rotate(6090.0F, 0.0F, 0.0F, 0.1F);
            T.rotate(6085.0F, 0.0F, 0.1F, 0.0F);
            T.rotate(6110.0F, 0.1F, 0.0F, 0.0F);
            this.transformFirstPersonItem(0.0F, 0.0F);
            this.doBlockTransformations();
            break;
         case "Float":
            this.transformFirstPersonItem(ep / 2.0F, sp);
            T.rotate(-sqr * 40.0F / 2.0F, sqr / 2.0F, -0.0F, 9.0F);
            T.rotate(-sqr * 30.0F, 1.0F, sqr / 2.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Modern":
            this.transformFirstPersonItem(ep / 1.4F, sp);
            this.doBlockTransformations();
            T.rotate(0.0F, -2.0F, 0.0F, 10.0F);
            T.rotate(-sq * 25.0F, 0.5F, 0.0F, 1.0F);
            break;
         case "Avatar":
            this.nightXAvatar(ep / 2.5F, sp);
            this.doBlockTransformations();
            break;
         case "Xiv":
            this.transformFirstPersonItem(ep / 1.5F, sp);
            this.doBlockTransformations();
            T.rotate(-sqr * 20.0F, 0.0F, 1.0F, 0.0F);
            T.rotate(-sq * 20.0F, 0.0F, 0.0F, 1.0F);
            T.rotate(-sq * 80.0F, 1.0F, 0.0F, 0.0F);
            break;
         case "Winter":
            T.translate(0.0, -0.16, 0.0);
            this.transformFirstPersonItem(ep / 1.5F, sp);
            this.doBlockTransformations();
            T.translate(-0.35F, 0.1F, 0.0F);
            T.translate(-0.05F, -0.1F, 0.1F);
            break;
         case "Yamato":
            this.transformFirstPersonItem(ep / 2.5F, sp);
            this.doBlockTransformations();
            T.rotate(-sq * 200.0F / 2.0F, -9.0F, 5.0F, 9.0F);
            break;
         case "Slide Swing":
            this.nightXSlideSwing(ep, sp);
            this.doBlockTransformations();
            break;
         case "Small Push":
            this.nightXSmallPush(ep / 1.8F, sp);
            this.doBlockTransformations();
            break;
         case "Reverse":
            T.translate(0.0, 0.1, -0.12);
            this.transformFirstPersonItem(ep / 1.2F, sp);
            this.doBlockTransformations();
            T.translate(0.08, -0.1, -0.3);
            break;
         case "Invent":
            T.rotate(-sq * 30.0F, -8.0F, -0.2F, 9.0F);
            this.transformFirstPersonItem(ep / 1.8F, sp);
            this.doBlockTransformations();
            break;
         case "Leaked (Legacy)":
            T.translate(0.08, 0.02, 0.0);
            this.transformFirstPersonItem(ep / 1.4F, sp);
            this.doBlockTransformations();
            T.rotate(-sq * 41.0F, 1.1F, 0.8F, -0.3F);
            break;
         case "Aqua":
            this.transformFirstPersonItem(ep / 6.0F, sp);
            T.rotate(-sq * 17.0F / 2.0F, sq / 2.0F, 1.0F, 4.0F);
            T.rotate(-sq * 6.0F, 1.0F, sq / 3.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Astro":
            this.transformFirstPersonItem(ep / 2.3F, sp);
            T.rotate(sq * 50.0F / 9.0F, -sq, -0.0F, 90.0F);
            T.rotate(sq * 50.0F, 200.0F, -sq / 2.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Fadeaway":
  // 原来传 -0.3F：sqrt(负数)=NaN，旋转矩阵变 NaN，物品直接不渲染；改为真实 sp
            this.transformFirstPersonItem(ep / 1.4F, sp);
            this.doBlockTransformations();
            T.rotate(-sqr * 45.0F, 0.0F, 0.0F, 1.0F);
            break;
         case "Astolfo":
            this.transformFirstPersonItem(ep / 2.5F, sp);
            T.rotate(-sq * 58.0F / 2.0F, sq / 2.0F, 1.0F, 0.5F);
            T.rotate(-sq * 43.0F, 1.0F, sq / 3.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Astolfo Spin":
            T.rotate(this.nightXSpinAngle, 0.0F, 0.0F, -0.1F);
            this.transformFirstPersonItem(ep / 1.5F, sp);
            long now = System.currentTimeMillis();
  // 约 850ms 转一圈（原版每 1ms 累加一次经过时间，等价于直接累加）
            this.nightXSpinAngle = (float)(this.nightXSpinAngle + (now - this.nightXSpinLastTime) * 360.0 / 850.0);
            this.nightXSpinLastTime = now;
            if (this.nightXSpinAngle > 360.0F) {
               this.nightXSpinAngle = 0.0F;
            }

            this.doBlockTransformations();
            break;
         case "Moon":
            T.translate(-0.08, 0.12, 0.0);
            this.transformFirstPersonItem(ep / 1.4F, sp);
            T.rotate(-sq * 65.0F / 2.0F, sq / 2.0F, 1.0F, 4.0F);
            T.rotate(-sq * 60.0F, 1.0F, sq / 3.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Moon Push":
            this.transformFirstPersonItem(ep / 1.5F, sp);
            this.doBlockTransformations();
            T.translate(-0.2F, 0.45F, 0.25F);
            T.rotate(-sq * 20.0F, -5.0F, -5.0F, 9.0F);
            break;
         case "Smooth (Legacy)":
            T.translate(0.14, -0.1, -0.24);
            this.transformFirstPersonItem(ep / 1.4F, sp);
            this.doBlockTransformations();
            T.translate(-0.36F, 0.25F, -0.06F);
            T.rotate(-sq * 35.0F, -8.0F, -0.0F, 9.0F);
            T.rotate(-sq * 70.0F, 1.0F, 0.4F, -0.0F);
            break;
         case "Jigsaw (Legacy)":
            T.translate(0.0, -0.18, -0.1);
            this.transformFirstPersonItem(ep, sp);
            this.doBlockTransformations();
            T.translate(-0.5, 0.0, 0.0);
            break;
         case "Tap 1":
            this.nightXTap1(ep, sp);
            this.doBlockTransformations();
            break;
         case "Tap 2":
            T.translate(0.0, -0.1F, 0.0);
            this.nightXTap2(ep, sp);
            this.doBlockTransformations();
            break;
         case "Sigma 3":
            T.translate(0.02, 0.02, 0.0);
            this.transformFirstPersonItem(ep / 2.0F, sp);
            T.translate(0.4, -0.06, -0.46);
            T.rotate(sq * 25.0F / 2.0F, -sq, -0.0F, 9.0F);
            T.rotate(sq * 15.0F, 1.0F, -sq / 2.0F, -0.0F);
            this.doBlockTransformations();
            break;
         case "Sigma 4":
            T.translate(-0.6, -0.17, 0.11);
            this.transformFirstPersonItem(ep / 1.8F, sp);
            T.rotate(-sq * 55.0F / 2.0F, -8.0F, -0.0F, 9.0F);
            T.rotate(-sq * 45.0F, 1.0F, sq / 2.0F, 0.0F);
            this.doBlockTransformations();
            T.translate(-0.08, -1.25, 1.25);
            break;
         default:
  // 未知 / 旧配置残留的模式名：退回 1.7
            this.transformFirstPersonItem(ep, sp);
            this.doBlockTransformations();
      }
   }

   void nightXTap1(float equipProgress, float swingProgress) {
      T.translate(0.56F, -0.52F, -0.71999997F);
      T.translate(0.0F, equipProgress * -0.15F, 0.0F);
      T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
      T.rotate((swingProgress * 0.8F - swingProgress * swingProgress * 0.8F) * -90.0F, 0.0F, 1.0F, 0.0F);
      T.scale(0.37F, 0.37F, 0.37F);
   }

   void nightXTap2(float equipProgress, float swingProgress) {
      T.translate(0.56F, -0.42F, -0.71999997F);
      T.translate(0.0F, equipProgress * -0.15F, 0.0F);
      T.rotate(30.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI) * -30.0F, 0.0F, 1.0F, 0.0F);
      T.scale(0.4F, 0.4F, 0.4F);
   }

   void nightXSlideSwing(float equipProgress, float swingProgress) {
      T.translate(0.56F, -0.52F, -0.72F);
      T.translate(0.0F, equipProgress * -0.6F, 0.0F);
      T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
      float f1 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
      T.rotate(f1 * -80.0F, 1.0F, 0.0F, 0.0F);
      T.scale(0.4F, 0.4F, 0.4F);
   }

   void nightXAvatar(float equipProgress, float swingProgress) {
      T.translate(0.56F, -0.52F, -0.72F);
      T.translate(0.0F, equipProgress * -0.6F, 0.0F);
      T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
      float f = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
      float f1 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
      T.rotate(f * -20.0F, 0.0F, 1.0F, 0.0F);
      T.rotate(f1 * -20.0F, 0.0F, 0.0F, 1.0F);
      T.rotate(f1 * -40.0F, 1.0F, 0.0F, 0.0F);
      T.scale(0.4F, 0.4F, 0.4F);
   }

   void nightXSmallPush(float equipProgress, float swingProgress) {
      T.translate(0.56F, -0.52F, -0.72F);
      T.translate(0.0F, equipProgress * -0.6F, 0.0F);
      T.rotate(45.0F, 0.0F, 1.0F, 0.0F);
      float f = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
      float f1 = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
      T.rotate(f * -10.0F, 1.0F, 1.0F, 1.0F);
      T.rotate(f1 * -10.0F, 1.0F, 1.0F, 1.0F);
      T.rotate(f1 * -10.0F, 1.0F, 1.0F, 1.0F);
      T.scale(0.4F, 0.4F, 0.4F);
   }

  /** 1.8 GL matrix calls on the current PoseStack. */
   static final class T {
      static PoseStack pose;

      static void translate(double x, double y, double z) {
         pose.translate((float)x, (float)y, (float)z);
      }

  /** glRotatef(angle, x, y, z): degrees around an (unnormalised) axis; a zero axis is a no-op like in GL. */
      static void rotate(double angle, double x, double y, double z) {
         Vector3f axis = new Vector3f((float)x, (float)y, (float)z);
         if (axis.lengthSquared() < 1.0E-12F) {
            return;
         }
         axis.normalize();
         pose.mulPose(new Quaternionf().rotateAxis((float)Math.toRadians(angle), axis));
      }

      static void scale(double x, double y, double z) {
         pose.scale((float)x, (float)y, (float)z);
      }
   }
}
