package wtf.moonlight.module.impl.movement.longjump;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce VulcanLongJump（Vulcan 2.8.9）：站在地上时把一次完整跳跃的 12 个高度点连发 3 遍（全部不在地面），
 * 服务端判摔伤；hurtTime 10 时下沉 0.5，hurtTime 5 时上移 8 格并 strafe 0.3；
 * 中途被拉回则 Y 速度 1、上移 8 格、strafe 4.2。开启期间 Y 速度在 -0.0971 / -0.148 间交替（缓降）。
 * Auto Disable：完成一次后落地自动关闭（LB 里是不再重复触发）。
 */
public class VulcanLongJump extends Mode<LongJump> {
   private static final double[] JUMP = {
      0.41999998688698, 0.7531999805212, 1.00133597911214, 1.16610926093821, 1.24918707874468, 1.25220334025373,
      1.17675927506424, 1.02442408821369, 0.79673560066871, 0.49520087700593, 0.1212968405392, 0.0
   };
   private final BoolValue autoDisable = this.bool("Auto Disable", true);
   private volatile boolean receivedSetback;
   private boolean started;
   private boolean jumped;

   public VulcanLongJump(String name, LongJump parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.receivedSetback = false;
      this.started = false;
      this.jumped = false;
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (this.started) {
         if (this.receivedSetback) {
            Vec3 m = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(m.x, 1.0, m.z);
            mc.player.setPos(mc.player.getX(), mc.player.getY() + 8.0, mc.player.getZ());
            MovementUtil.strafe(4.2);
            this.receivedSetback = false;
         }

         if (mc.player.hurtTime == 10) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() - 0.5, mc.player.getZ());
         } else if (mc.player.hurtTime == 5) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() + 8.0, mc.player.getZ());
            MovementUtil.strafe(0.3);
            this.started = false;
            this.jumped = true;
         }
      }

      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(m.x, mc.player.tickCount % 2 == 0 ? -0.0971 : -0.148, m.z);
      if (this.jumped && this.autoDisable.get()) {
         if (mc.player.onGround()) {
            this.getParent().toggle();
         }

         return;
      }

      if (mc.player.onGround() && !this.receivedSetback && mc.player.hurtTime == 0) {
         for (int i = 0; i < 3; i++) {
            for (double y : JUMP) {
               PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(
                  mc.player.getX(), mc.player.getY() + y, mc.player.getZ(), false, false
               ));
            }
         }

         this.started = true;
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.receivedSetback = true;
      }
   }
}
