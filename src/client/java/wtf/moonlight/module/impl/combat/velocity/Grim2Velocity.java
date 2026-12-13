package wtf.moonlight.module.impl.combat.velocity;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;

import com.cubk.EventTarget;
import java.util.Random;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;

/**
 * PrimeGrim 礼包 Grim2Velocity，逻辑未改，仅适配 Moonlight API。
 * Prime 用 setPacket 换成同类型的新 C05/C06；Moonlight 的发包路径不读 setPacket，
 * 因此改为原地修改该包的 yaw/pitch（包类型与坐标不变，发出的内容等价）。
 */
public final class Grim2Velocity extends Mode<Velocity> {
   private final BoolValue fullRotationFix = this.bool("Full Rotation Fix", true);
   private final BoolValue fakeS08 = this.bool("Fake S08", true);
   private final BoolValue cancelVelocity = this.bool("Cancel Velocity", true);
   private final SliderValue up = this.number("Rotation Noise", 0.001, 0.0, 0.1, 0.001);
   private final Random random = new Random();

   public Grim2Velocity(String name, Velocity velocity) {
      super(name, velocity);
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING && mc.player != null && mc.level != null) {
         if (this.fullRotationFix.get() && event.getPacket() instanceof ServerboundMovePlayerPacket c03packetplayer && c03packetplayer.hasRot) {
            float f = c03packetplayer.yRot;
            float f1 = c03packetplayer.xRot;
            if (this.h(f) || this.h(f1)) {
               float f2 = this.up.getValue();
               float f3 = f + (this.random.nextBoolean() ? 1 : -1) * f2;
               float f4 = f1 + (this.random.nextBoolean() ? 1 : -1) * f2;
               c03packetplayer.yRot = f3;
  // pitch 噪声可能把 ±90 推到 90.001，Grim 2.3.65 BadPacketsD 判定越界
                     c03packetplayer.xRot = Mth.clamp(f4, -90.0F, 90.0F);
               this.debug("Full rotation bypass");
            }
         }
      }
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && mc.player != null && mc.level != null) {
         Packet<?> packet = event.getPacket();
         if (this.fakeS08.get() && packet instanceof ClientboundPlayerPositionPacket s08packetplayerposlook) {
            mc.player.setPos(s08packetplayerposlook.change().position().x, s08packetplayerposlook.change().position().y, s08packetplayerposlook.change().position().z);
            mc.player.setDeltaMovement(0.0, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, 0.0);
            event.setCancelled(true);
            this.debug("Fake S08");
         }

         if (this.cancelVelocity.get()
            && packet instanceof ClientboundSetEntityMotionPacket s12packetentityvelocity
            && s12packetentityvelocity.id() == mc.player.getId()) {
            event.setCancelled(true);
            this.debug("Velocity cancelled");
         }
      }
   }

   private boolean h(float var1) {
      float f = Math.abs(var1 % 90.0F);
      return f < 0.01F || f > 89.99F;
   }

   private void debug(String var1) {
      if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.VELOCITY_GRIM2)) {
         DebugUtil.sendMessage("§8[§cGrimVelocity2§8] §7" + var1);
      }
   }
}
