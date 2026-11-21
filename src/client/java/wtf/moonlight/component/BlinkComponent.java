package wtf.moonlight.component;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundKeyPacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.network.protocol.status.ServerboundStatusRequestPacket;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;

public final class BlinkComponent implements InstanceAccess {
   public static final ConcurrentLinkedQueue<Packet<?>> packets = new ConcurrentLinkedQueue<>();
   public static boolean blinking;
   public static boolean dispatch;
   public static ArrayList<Class<?>> exemptedPackets = new ArrayList<>();
   public static TimerUtil exemptionWatch = new TimerUtil();

   public static void setExempt(Class<?>... packets) {
      exemptedPackets = new ArrayList<>(Arrays.asList(packets));
      exemptionWatch.reset();
   }

   @EventTarget
   @EventPriority(-1)
   public void onPacketSend(PacketEvent event) {
      if (mc.player == null) {
         packets.clear();
         exemptedPackets.clear();
      } else {
         if (event.getState() == PacketEvent.State.OUTGOING) {
            if (!mc.player.isAlive() || mc.hasSingleplayerServer() || mc.gui.screen() instanceof LevelLoadingScreen) {
               packets.forEach(PacketUtils::sendPacketNoEvent);
               packets.clear();
               blinking = false;
               exemptedPackets.clear();
               return;
            }

            Packet<?> packet = event.getPacket();
            if (packet instanceof ClientIntentionPacket
               || packet instanceof ServerboundHelloPacket
               || packet instanceof ServerboundStatusRequestPacket
               || packet instanceof ServerboundPingRequestPacket
               || packet instanceof ServerboundKeyPacket) {
               return;
            }

            if (blinking && !dispatch) {
               if (exemptionWatch.hasTimeElapsed(100L)) {
                  exemptionWatch.reset();
                  exemptedPackets.clear();
               }

               if (!event.isCancelled() && exemptedPackets.stream().noneMatch(packetClass -> packetClass == packet.getClass())) {
                  packets.add(packet);
                  event.setCancelled(true);
               }
            } else if (packet instanceof ServerboundMovePlayerPacket) {
               packets.forEach(PacketUtils::sendPacketNoEvent);
               packets.clear();
               dispatch = false;
            }
         }
      }
   }

   public static void dispatch() {
      dispatch = true;
   }

   @EventTarget
   @EventPriority(-1)
   public void onWorld(WorldEvent event) {
      // 移动/交互包换世界后作废可以丢；KeepAlive/Pong 必须发出去，丢了的回应服务端（CubeCraft 在代理层按整条连接核对）永远等不到
      for (Packet<?> packet : packets) {
         if (packet instanceof net.minecraft.network.protocol.common.ServerboundPongPacket
            || packet instanceof net.minecraft.network.protocol.common.ServerboundKeepAlivePacket) {
            PacketUtils.sendPacketNoEvent(packet);
         }
      }

      packets.clear();
      blinking = false;
   }
}
