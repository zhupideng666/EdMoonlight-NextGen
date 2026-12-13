package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import wtf.moonlight.util.ProtocolUtil;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.HashSet;
import java.util.Set;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.impl.movement.speed.GrimSpeed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RotationUtil;

/**
 * PrimeGrim 礼包 GrimVelocity，逻辑未改，仅适配 Moonlight API。
 * 混淆包名映射：z = ClientboundTeleportEntityPacket，ad = ClientboundSetEntityDataPacket；
 * 玩家字段：Zl = ticksSinceTeleport，tR = offGroundTicks，cqL = onGroundTicks，pl = rotationYaw。
 */
public final class GrimVelocity extends Mode<Velocity> {
   private final BoolValue smartCombatForHighPing = this.bool("Smart Combat (for High Ping)", false);
   private final BoolValue rotations = this.bool("Rotate", true);
   private final Set<BlockPos> placedBlocks = new HashSet<>();
   private boolean movementFrozen = false;
   public static boolean dk;
   public static boolean dj = false;
   public static boolean flushing;
   public static boolean rotating = false;
   public static float strafe;
   public static float forward;
   public static int velocityTicks;
   private final ConcurrentLinkedQueue<Packet<?>> heldPackets = new ConcurrentLinkedQueue<>();
   private boolean motionSaved;
   private double savedMotionX;
   private double savedMotionY;
   private double savedMotionZ;
   private int ug;

   public GrimVelocity(String name, Velocity velocity) {
      super(name, velocity);
   }

   private boolean grimSpeedFastFall() {
      Speed speed = this.getModule(Speed.class);
      return speed.isEnabled() && speed.getRiseMode() instanceof GrimSpeed grimSpeed && grimSpeed.fastFall.get();
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      boolean flag = this.grimSpeedFastFall();
      if (!flushing && mc.player.ed().ticksSinceTeleport >= 7 && !mc.player.isInWeb() && !flag) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ClientboundSetEntityMotionPacket s12packetentityvelocity && s12packetentityvelocity.id() == mc.player.getId()) {
  // Grim 2.3.65：地面击退原本走“冻结移动 + 脚下 C08”，但 T2 应答后 likelyKB 必须在下一个带坐标的
  // 移动包里体现（KnockbackHandler.java:198-206），冻结只会推迟到解冻时立即回弹 → 地面击退交给原版处理。
  // 空中击退仍按原逻辑连同之后的 S32 等一起暂存到落地起跳时释放（在 Grim 看来只是延迟）。
            if (!mc.player.onGround()) {
               this.heldPackets.add(s12packetentityvelocity);
               dj = true;
               event.setCancelled(true);
            }
         }

         if (packet instanceof ClientboundPingPacket s32packetconfirmtransaction && dj) {
            this.heldPackets.add(s32packetconfirmtransaction);
            event.setCancelled(true);
         }

         if (packet instanceof ClientboundTeleportEntityPacket z1 && dj) {
            this.heldPackets.add(z1);
            event.setCancelled(true);
         }

         if (packet instanceof ClientboundMoveEntityPacket s14packetentity && dj) {
            this.heldPackets.add(s14packetentity);
            event.setCancelled(true);
         }

         if (packet instanceof ClientboundSetEntityDataPacket ad1 && dj) {
            this.heldPackets.add(ad1);
            event.setCancelled(true);
         }

         if (packet instanceof ClientboundPlayerPositionPacket s08packetplayerposlook && dj) {
            this.heldPackets.add(s08packetplayerposlook);
            event.setCancelled(true);
         }

         if (packet instanceof ClientboundBlockUpdatePacket s23packetblockchange) {
            BlockPos blockpos = s23packetblockchange.getPos();
            if (this.placedBlocks.remove(blockpos) && this.placedBlocks.isEmpty()) {
               this.movementFrozen = false;
               this.ug = 0;
            }
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      boolean flag = this.grimSpeedFastFall();
      if (mc.player.ed().ticksSinceTeleport >= 7 && !mc.player.isInWeb() && !flag || !mc.player.onGround()) {
         if (this.movementFrozen) {
            event.setCancelled(true);
         }

         if (mc.player.ed().offGroundTicks > 25 && dj) {
            dj = false;
            flushing = true;
            for (Packet<?> p; (p = this.heldPackets.poll()) != null; ) PacketUtils.receive(p);
            this.heldPackets.clear();
            flushing = false;
         }
      } else if (!this.heldPackets.isEmpty() || this.movementFrozen || dj) {
         flushing = true;
         this.ug = 0;
         this.movementFrozen = false;
         this.placedBlocks.clear();
         dj = false;
         this.motionSaved = false;
         for (Packet<?> p; (p = this.heldPackets.poll()) != null; ) PacketUtils.receive(p);
         this.heldPackets.clear();
         flushing = false;
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (mc.player.ed().ticksSinceTeleport >= 7 && !mc.player.isInWeb()) {
         if (mc.player.ed().onGroundTicks > 3 && mc.player.onGround() && dj) {
            mc.player.jumpFromGround();
         }

         if (this.movementFrozen) {
            if (!this.motionSaved) {
               this.savedMotionX = mc.player.getDeltaMovement().x;
               this.savedMotionY = mc.player.getDeltaMovement().y;
               this.savedMotionZ = mc.player.getDeltaMovement().z;
               this.motionSaved = true;
            }
         } else if (this.motionSaved) {
            mc.player.setDeltaMovement(this.savedMotionX, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, this.savedMotionY, mc.player.getDeltaMovement().z);
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, this.savedMotionZ);
            this.motionSaved = false;
         }
      }
   }

   @EventTarget
   public void onJump(JumpEvent event) {
      boolean flag = this.grimSpeedFastFall();
      if (mc.player.ed().ticksSinceTeleport >= 7 && !mc.player.isInWeb() && !flag && mc.player.onGround() && dj) {
  // 原逻辑释放后把速度还原成释放前（丢弃击退）并进入冻结，Grim 下必然 AntiKB 回弹。
  // 改为：释放 → 击退被应用 → 随后 jump() 设 motionY / +0.2，与原版“受击同 tick 起跳”的顺序一致（jump reset）
         dj = false;
         flushing = true;
         BlinkComponent.dispatch();
         for (Packet<?> p; (p = this.heldPackets.poll()) != null; ) PacketUtils.receive(p);
         this.heldPackets.clear();
         flushing = false;
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      boolean flag = this.grimSpeedFastFall();
      if (this.movementFrozen && !flag) {
         BlockPos blockpos = wtf.moonlight.core.ext.BlockPosExt.of(mc.player);
         if (this.rotations.get()) {
            rotating = true;
            if (!this.smartCombatForHighPing.get()) {
               RotationUtil.setRotation(new float[]{mc.player.yRot, (float)(90.0 - Math.random() * 0.1)}, MovementCorrection.SILENT);
            }
         } else {
            rotating = false;
         }

         Direction enumfacing = Direction.UP;
         float f = (float)(mc.player.getX() - blockpos.getX());
         float f1 = 1.0F;
         float f2 = (float)(mc.player.getZ() - blockpos.getZ());
         BlockPos blockpos1 = blockpos.below();
         net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
            new net.minecraft.world.phys.Vec3(blockpos1.getX() + f, blockpos1.getY() + f1, blockpos1.getZ() + f2), enumfacing, blockpos1, false
         );
         if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_19)) {
            PacketUtils.useItemOn(net.minecraft.world.InteractionHand.MAIN_HAND, hit);
         } else {
            PacketUtils.useItemOn(net.minecraft.world.InteractionHand.MAIN_HAND, hit);
         }

         this.placedBlocks.add(blockpos1);
      } else {
         rotating = false;
      }
   }

   @Override
   public void onDisable() {
      dk = false;
      rotating = false;
      for (Packet<?> p; (p = this.heldPackets.poll()) != null; ) PacketUtils.receive(p);
      this.heldPackets.clear();
      dj = false;
   }

   @Override
   public void onEnable() {
      dk = false;
      rotating = false;
      for (Packet<?> p; (p = this.heldPackets.poll()) != null; ) PacketUtils.receive(p);
      this.heldPackets.clear();
      dj = false;
      this.movementFrozen = false;
      this.placedBlocks.clear();
   }
}
