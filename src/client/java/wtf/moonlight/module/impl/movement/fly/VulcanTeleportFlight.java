package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AfterJumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * LiquidBounce FlyVulcan286Teleport（Vulcan 2.8.6，1.8 服务端）：
 * 原地跳 3 次且移动包一直报“不在地面”，攒够 3 格摔落距离吃一次摔伤；
 * 受伤后 Vulcan 对移动/传送放宽，发一个 Y-0.1 的包故意被拉回关掉更多检测，
 * 然后朝视线方向连续传送 3 次、每次 9 格（第 4 次会被标记），完成后自动关闭。头顶要有空间。
 */
public class VulcanTeleportFlight extends Mode<Fly> {
   private static final int JUMPING = 0;
   private static final int WAIT_HURT = 1;
   private static final int WAIT_FLAG = 2;
   private static final int DONE = 3;
   private int stage;
   private int jumps;
   private boolean airborne;
   private volatile boolean flagged;

   public VulcanTeleportFlight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.stage = JUMPING;
      this.jumps = 0;
      this.airborne = false;
      this.flagged = false;
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.stage == JUMPING && this.jumps < 3 && mc.player.onGround()) {
         event.setJumping(true);
      }
   }

   @EventTarget
   public void onAfterJump(AfterJumpEvent event) {
      if (this.stage == JUMPING) {
         this.jumps++;
         this.airborne = false;
      }
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      switch (this.stage) {
         case JUMPING -> {
            if (!mc.player.onGround()) {
               this.airborne = true;
            } else if (this.jumps >= 3 && this.airborne) {
               this.stage = WAIT_HURT;
            }
         }
         case WAIT_HURT -> {
            if (mc.player.hurtTime > 0) {
               this.flagged = false;
               PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(
                  mc.player.getX(), mc.player.getY() - 0.1, mc.player.getZ(), mc.player.onGround(), mc.player.horizontalCollision
               ));
               this.stage = WAIT_FLAG;
            }
         }
         case WAIT_FLAG -> {
            if (this.flagged) {
               Vec3 dir = Vec3.directionFromRotation(0.0F, mc.player.getYRot()).normalize();
               for (int i = 0; i < 3; i++) {
                  mc.player.setPos(mc.player.getX() + dir.x * 9.0, mc.player.getY(), mc.player.getZ() + dir.z * 9.0);
                  PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(
                     mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.onGround(), mc.player.horizontalCollision
                  ));
               }

               this.stage = DONE;
               this.getParent().toggle();
            }
         }
         default -> {
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (this.stage == JUMPING) {
         event.setX(0.0);
         event.setZ(0.0);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && this.stage == JUMPING) {
         event.setOnGround(false);
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.flagged = true;
      }
   }
}
