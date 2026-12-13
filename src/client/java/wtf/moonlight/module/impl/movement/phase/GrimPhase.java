// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.phase;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.movement.Phase;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.PlayerUtil;

/**
 * PrimeGrim 礼包 GrimPhase，逻辑未改，仅适配 Moonlight API。
 * 混淆映射：PlayerUtil.vk() = insideBlock()，pl = rotationYaw。原空的 PreMotion / S08 监听已省略。
 */
public class GrimPhase extends Mode<Phase> {
   private final List<Packet<?>> packets = new ArrayList<>();
   private final ListValue releaseMode = this.list("Release Mode", new String[]{"Simple", "Double", "Desync", "None"}, "Simple");
   private final SliderValue semiPackets = this.number("Semi Packets", 2, 1, 15, 1);
   private boolean phasing;
   private boolean selfDisabled;

   public GrimPhase(String name, Phase phase) {
      super(name, phase);
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING && mc.player != null) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ServerboundMovePlayerPacket) {
            this.packets.add(packet);
            event.setCancelled(true);
         }
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player != null && mc.level != null) {
         boolean flag = PlayerUtil.insideBlock();
         if (!this.phasing && flag) {
            double d0 = mc.player.getX();
            double d1 = mc.player.getY();
            double d2 = mc.player.getZ();
            float f = mc.player.yRot;
            float f1 = mc.player.xRot;
            boolean flag1 = mc.player.onGround();

            for (int i = 0; i < this.semiPackets.getValue().intValue(); i++) {
               PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1, d2, f, f1, flag1, mc.player.horizontalCollision));
            }

            this.phasing = true;
         } else if (this.phasing && !flag) {
            this.selfDisabled = true;
            this.toggle();
         }
      }
   }

   @Override
   public void onEnable() {
      this.packets.clear();
      this.phasing = false;
      this.selfDisabled = false;
   }

   @Override
   public void onDisable() {
      if (!this.selfDisabled && this.phasing) {
         if (!this.releaseMode.getValue().equals("None")) {
            this.release(this.releaseMode.getValue());
         } else {
            PacketUtils.sendPacketNoEvent(
               new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.yRot, mc.player.xRot, mc.player.onGround(), mc.player.horizontalCollision)
            );
         }
      }

      if (mc.player != null && !this.packets.isEmpty()) {
         this.packets.forEach(PacketUtils::sendPacketNoEvent);
         this.packets.clear();
      }
   }

   private void release(String var1) {
      double d0 = mc.player.getX();
      double d1 = mc.player.getY();
      double d2 = mc.player.getZ();
      float f = mc.player.yRot;
      float f1 = mc.player.xRot;
      switch (var1.toLowerCase()) {
         case "simple":
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0 - 5000.0, d1, d2 - 5000.0, f, f1, false, mc.player.horizontalCollision));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1, d2, f, f1, mc.player.onGround(), mc.player.horizontalCollision));
            return;
         case "double":
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0 - 5000.0, d1, d2 - 5000.0, f, f1, false, mc.player.horizontalCollision));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0 + 5000.0, d1, d2 + 5000.0, f, f1, false, mc.player.horizontalCollision));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1, d2, f, f1, mc.player.onGround(), mc.player.horizontalCollision));
            return;
         case "desync":
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1 + 0.0625, d2, f, f1, false, mc.player.horizontalCollision));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1, d2, f, f1, false, mc.player.horizontalCollision));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1 + 0.03125, d2, f, f1, true, mc.player.horizontalCollision));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(d0, d1, d2, f, f1, mc.player.onGround(), mc.player.horizontalCollision));
            return;
         default:
      }
   }
}
