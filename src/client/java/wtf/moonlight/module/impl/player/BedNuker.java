package wtf.moonlight.module.impl.player;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.player.InventoryUtil;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.awt.Color;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import wtf.moonlight.util.render.engine.Projection;
import org.joml.Vector3fc;
import wtf.moonlight.Client;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

@ModuleInfo(
   name = "BedNuker",
   category = Categor.Player
)
public class BedNuker extends Module {
   private final BoolValue movefix = new BoolValue("Movement Fix", true, this);
   public final SliderValue breakRange = new SliderValue("Break Range", 4.0F, 1.0F, 5.0F, 1.0F, this);
   public final BoolValue breakSurroundings = new BoolValue("Break Top", true, this);
   public final BoolValue autoTool = new BoolValue("Auto Tool", true, this);
   public final BoolValue progressText = new BoolValue("Progress Text", true, this);
   public final BoolValue progressBar = new BoolValue("Progress Bar", true, this);
   public final BoolValue whitelistOwnBed = new BoolValue("Whitelist Own Bed", true, this);
   public final BoolValue swap = new BoolValue("Swap", false, this);
   public final BoolValue ignoreSlow = new BoolValue("Ignore Slow", false, this, this.swap::get);
   public final BoolValue groundSpoof = new BoolValue("Hypixel Ground Spoof", false, this, this.swap::get);
   public BlockPos bedPos;
   public boolean rotate = false;
   private float breakProgress;
   private int delayTicks;
   private Vec3 home;
   private boolean spoofed;
   private boolean drawProgressText;
   public ContinualAnimation barAnim = new ContinualAnimation();

   @Override
   public void onEnable() {
      this.rotate = false;
      this.bedPos = null;
      this.breakProgress = 0.0F;
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.reset(true);
      super.onDisable();
   }

   @EventTarget
   public void onTeleport(TeleportEvent event) {
      if (this.whitelistOwnBed.get()) {
         double distance = mc.player.distanceToSqr(event.getPosX(), event.getPosY(), event.getPosZ());
         if (distance > 40.0) {
            this.home = new Vec3(event.getPosX(), event.getPosY(), event.getPosZ());
         }
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.swap.get() ? "Swap" : "Vanilla");
      if (Client.INSTANCE.getModuleManager().getModule(Scaffold.class).isEnabled()
         && Client.INSTANCE.getModuleManager().getModule(Scaffold.class).data == null
         && InventoryUtil.isBlock(mc.player.getMainHandItem())) {
         this.reset(true);
      } else {
         this.getBedPos();
         if (this.bedPos != null) {
            if (this.rotate) {
               float[] rot = RotationUtil.getRotations(this.bedPos);
               RotationUtil.setRotation(rot, this.movefix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF);
               this.rotate = false;
            }

            this.mine(this.bedPos);
         } else {
            this.reset(true);
         }
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPost()) {
         if (this.bedPos != null && this.groundSpoof.canDisplay() && this.groundSpoof.get() && !mc.player.onGround()) {
            if (mc.player.tickCount % 2 == 0) {
               GameTimer.setSpeed(0.5F);
               mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
               this.spoofed = true;
            } else {
               GameTimer.setSpeed(1.0F);
               this.spoofed = false;
            }
         } else if (this.spoofed) {
            GameTimer.setSpeed(1.0F);
            this.spoofed = false;
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.progressText.get() && this.bedPos != null) {
         RenderUtil.renderBlock(this.bedPos, this.getModule(Interface.class).color(), true, true);
         if (this.breakProgress == 0.0F) {
            return;
         }

         // 1.8 drew the percentage as a camera-facing billboard here (translate to the block centre, rotate by the
         // view angles, scale -0.02266667). 1.21 has no 3D text in the world pass, so the same billboard is drawn
         // in onRender2D from the projected block centre with the equivalent on-screen scale.
         this.drawProgressText = true;
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.drawProgressText) {
         this.drawProgressText = false;
         if (this.progressText.get() && this.bedPos != null && this.breakProgress != 0.0F) {
            this.renderProgressBillboard();
         }
      }

      if (this.progressBar.get() && this.bedPos != null) {
         if (this.breakProgress == 0.0F) {
            return;
         }

         ScaledResolution resolution = event.scaledResolution();
         int x = resolution.getScaledWidth() / 2;
         int y = resolution.getScaledHeight() - 70;
         float thickness = 6.0F;
         int width = resolution.getScaledWidth() / 4;
         int half = width / 2;
         this.barAnim.animate(width * this.breakProgress, 40);
         RoundedUtil.drawRound(x - half, y, width, 6.0F, 3.0F, new Color(this.getModule(Interface.class).bgColor(), true));
         RoundedUtil.drawGradientHorizontal(
            x - half,
            y,
            this.barAnim.getOutput(),
            6.0F,
            3.0F,
            new Color(this.getModule(Interface.class).color(0)),
            new Color(this.getModule(Interface.class).color(90))
         );
         String progressStr = (int)(100.0 * (this.breakProgress / 1.0)) + "%";
         Fonts.interRegular.get(12.0F).drawCenteredStringWithShadow(progressStr, x, y + 1, -1);
      }
   }

   private void renderProgressBillboard() {
      double cx = this.bedPos.getX() + 0.5;
      double cy = this.bedPos.getY() + 0.5;
      double cz = this.bedPos.getZ() + 0.5;
      float[] center = Projection.project2D(cx, cy, cz);
      Vector3fc up = mc.gameRenderer.mainCamera().upVector();
      double unit = 0.02266667;
      float[] above = Projection.project2D(cx + up.x() * unit, cy + up.y() * unit, cz + up.z() * unit);
      if (center == null || above == null) {
         return;
      }

      // GUI pixels per 1.8 text pixel at the block's distance
      float scale = (float)Math.hypot(above[0] - center[0], above[1] - center[1]);
      String progressStr = (int)(100.0 * (this.breakProgress / 1.0)) + "%";
      net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
      g.pose().pushMatrix();
      g.pose().translate(center[0], center[1]);
      g.pose().scale(scale, scale);
      RenderUtil.drawVanillaString(mc.font, progressStr, -mc.font.width(progressStr) / 2, -3.0F, -1, true);
      g.pose().popMatrix();
   }

   private void getBedPos() {
      if (this.home == null || !(mc.player.distanceToSqr(this.home.x, this.home.y, this.home.z) < 1225.0) || !this.whitelistOwnBed.get()) {
         this.bedPos = null;
         double range = this.breakRange.getValue().floatValue();

         for (double x = mc.player.getX() - range; x <= mc.player.getX() + range; x++) {
            for (double y = mc.player.getY() + mc.player.getEyeHeight() - range; y <= mc.player.getY() + mc.player.getEyeHeight() + range; y++) {
               for (double z = mc.player.getZ() - range; z <= mc.player.getZ() + range; z++) {
                  BlockPos pos = new BlockPos((int)x, (int)y, (int)z);
                  if (mc.level.getBlockState(pos).getBlock() instanceof BedBlock
                     && mc.level.getBlockState(pos).getValue(BedBlock.PART) == BedPart.HEAD) {
                     if (this.breakSurroundings.get() && this.isBedCovered(pos)) {
                        this.bedPos = pos.add(0, 1, 0);
                        break;
                     }

                     this.bedPos = pos;
                     break;
                  }
               }
            }
         }
      }
   }

   private void mine(BlockPos blockPos) {
      if (this.delayTicks > 0) {
         this.delayTicks--;
      } else {
         BlockState blockState = mc.level.getBlockState(blockPos);
         if (!(blockState.getBlock() instanceof AirBlock)) {
            if (this.breakProgress == 0.0F) {
               this.rotate = true;
               if (this.autoTool.get() && !this.swap.get()) {
                  this.doAutoTool(blockPos);
               }

               mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
               this.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, this.bedPos, Direction.UP));
            } else {
               if (this.breakProgress >= 1.0F) {
                  this.rotate = true;
                  if (this.autoTool.get() && this.swap.get()) {
                     this.doAutoTool(blockPos);
                  }

                  mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                  this.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, this.bedPos, Direction.UP));
                  this.reset(false);
                  return;
               }

               if (!this.swap.get()) {
                  this.rotate = true;
               }

               if (this.autoTool.get() && !this.swap.get()) {
                  this.doAutoTool(blockPos);
               }

               mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }

            if (this.swap.get()) {
               this.breakProgress = this.breakProgress
                  + getBlockHardness(
                     this.bedPos,
                     PlayerUtil.findTool(this.bedPos) != -1
                        ? mc.player.getInventory().getItem(PlayerUtil.findTool(this.bedPos))
                        : mc.player.getMainHandItem(),
                     this.ignoreSlow.get(),
                     this.groundSpoof.get()
                  );
            } else {
               this.breakProgress = this.breakProgress
                  + mc.level.getBlockState(this.bedPos).getDestroyProgress(mc.player, mc.level, this.bedPos);
            }

            mc.level.destroyBlockProgress(mc.player.getId(), this.bedPos, (int)(this.breakProgress * 10.0F));
         }
      }
   }

   private void reset(boolean resetRotate) {
      if (this.bedPos != null) {
         mc.level.destroyBlockProgress(mc.player.getId(), this.bedPos, -1);
      }

      this.breakProgress = 0.0F;
      this.delayTicks = 5;
      this.bedPos = null;
      this.rotate = !resetRotate;
   }

   private void doAutoTool(BlockPos pos) {
      if (PlayerUtil.findTool(pos) != -1) {
         mc.player.getInventory().setSelectedSlot(PlayerUtil.findTool(pos));
      }
   }

   private boolean isBedCovered(BlockPos headBlockBedPos) {
      BlockPos headBlockBedPosOffSet1 = headBlockBedPos.add(1, 0, 0);
      BlockPos headBlockBedPosOffSet2 = headBlockBedPos.add(-1, 0, 0);
      BlockPos headBlockBedPosOffSet3 = headBlockBedPos.add(0, 0, 1);
      BlockPos headBlockBedPosOffSet4 = headBlockBedPos.add(0, 0, -1);
      if (!this.isBlockCovered(headBlockBedPos)) {
         return false;
      } else if (mc.level.getBlockState(headBlockBedPosOffSet1).getBlock() instanceof BedBlock
         && mc.level.getBlockState(headBlockBedPosOffSet1).getValue(BedBlock.PART) == BedPart.FOOT) {
         return this.isBlockCovered(headBlockBedPosOffSet1);
      } else if (mc.level.getBlockState(headBlockBedPosOffSet2).getBlock() instanceof BedBlock
         && mc.level.getBlockState(headBlockBedPosOffSet2).getValue(BedBlock.PART) == BedPart.FOOT) {
         return this.isBlockCovered(headBlockBedPosOffSet2);
      } else if (mc.level.getBlockState(headBlockBedPosOffSet3).getBlock() instanceof BedBlock
         && mc.level.getBlockState(headBlockBedPosOffSet3).getValue(BedBlock.PART) == BedPart.FOOT) {
         return this.isBlockCovered(headBlockBedPosOffSet3);
      } else {
         return mc.level.getBlockState(headBlockBedPosOffSet4).getBlock() instanceof BedBlock
               && mc.level.getBlockState(headBlockBedPosOffSet4).getValue(BedBlock.PART) == BedPart.FOOT
            ? this.isBlockCovered(headBlockBedPosOffSet4)
            : false;
      }
   }

   private boolean isBlockCovered(BlockPos blockPos) {
      BlockPos[] directions = new BlockPos[]{
         blockPos.add(0, 1, 0), blockPos.add(1, 0, 0), blockPos.add(-1, 0, 0), blockPos.add(0, 0, 1), blockPos.add(0, 0, -1)
      };

      for (BlockPos pos : directions) {
         Block block = mc.level.getBlockState(pos).getBlock();
         if (block instanceof AirBlock || block instanceof LiquidBlock) {
            return false;
         }
      }

      return true;
   }

   public static float getBlockHardness(BlockPos blockPos, ItemStack itemStack, boolean ignoreSlow, boolean ignoreGround) {
      BlockState state = mc.level.getBlockState(blockPos);
      Block block = state.getBlock();
      float getBlockHardness = state.getDestroySpeed(mc.level, blockPos);
      if (getBlockHardness < 0.0F) {
         return 0.0F;
      } else {
         return state.requiresCorrectToolForDrops() && (itemStack == null || !itemStack.isCorrectToolForDrops(state))
            ? getToolDigEfficiency(itemStack, block, ignoreSlow, ignoreGround) / getBlockHardness / 100.0F
            : getToolDigEfficiency(itemStack, block, ignoreSlow, ignoreGround) / getBlockHardness / 30.0F;
      }
   }

   public static float getToolDigEfficiency(ItemStack itemStack, Block block, boolean ignoreSlow, boolean ignoreGround) {
      float n = itemStack == null ? 1.0F : itemStack.getDestroySpeed(block.defaultBlockState());
      if (n > 1.0F) {
         int getEnchantmentLevel = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(32), itemStack);
         if (getEnchantmentLevel > 0 && itemStack != null) {
            n += getEnchantmentLevel * getEnchantmentLevel + 1;
         }
      }

      if (mc.player.hasEffect(MobEffects.HASTE)) {
         n *= 1.0F + (mc.player.getEffect(MobEffects.HASTE).getAmplifier() + 1) * 0.2F;
      }

      if (!ignoreSlow) {
         if (mc.player.hasEffect(MobEffects.MINING_FATIGUE)) {
            n *= switch (mc.player.getEffect(MobEffects.MINING_FATIGUE).getAmplifier()) {
               case 0 -> 0.3F;
               case 1 -> 0.09F;
               case 2 -> 0.0027F;
               default -> 8.1E-4F;
            };
         }

         if (mc.player.isEyeInFluid(FluidTags.WATER) && !hasAquaAffinity()) {
            n /= 5.0F;
         }

         if (!mc.player.onGround() && !ignoreGround) {
            n /= 5.0F;
         }
      }

      return n;
   }

   // 1.8 EnchantmentHelper.getAquaAffinityModifier: aqua affinity on any armour piece
   private static boolean hasAquaAffinity() {
      for (ItemStack armor : InventoryUtil.armor(mc.player)) {
         if (armor != null && !armor.isEmpty() && InventoryUtil.enchantLevel(Enchantments.AQUA_AFFINITY, armor) > 0) {
            return true;
         }
      }

      return false;
   }
}
