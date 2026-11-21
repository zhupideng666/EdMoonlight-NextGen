package wtf.moonlight.util.packet;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import wtf.moonlight.Client;

/** Observe challenge/reply accounting without dropping, delaying or creating any protocol packet. */
public final class ProtocolAudit {
   private static final class Replies {
      final Map<Long, Integer> pending = new HashMap<>();
      long issued, sent, unsolicited;
      void issue(long id) {
         issued++;
         if (pending.size() < 4096 || pending.containsKey(id)) pending.merge(id, 1, Integer::sum);
      }
      void reply(long id) {
         sent++;
         Integer credit = pending.get(id);
         if (credit == null) unsolicited++;
         else if (credit == 1) pending.remove(id);
         else pending.put(id, credit - 1);
      }
      String summary() { return issued + "/" + sent + "/" + unsolicited + "/" + pending.size(); }
   }

   private static final Map<Object, Replies[]> CONNECTIONS = new java.util.WeakHashMap<>();
   private static final Map<Object, Long> LAST_FLAG_REPORT = new java.util.WeakHashMap<>();

   private ProtocolAudit() { }

   private static Replies[] state(Object connection) {
      return CONNECTIONS.computeIfAbsent(connection, ignored -> new Replies[]{new Replies(), new Replies(), new Replies()});
   }

   public static synchronized void received(Object connection, Packet<?> packet) {
      if (packet instanceof ClientboundPingPacket ping) state(connection)[0].issue(ping.getId());
      else if (packet instanceof ClientboundPlayerPositionPacket teleport) state(connection)[1].issue(teleport.id());
      else if (packet instanceof ClientboundKeepAlivePacket keepAlive) state(connection)[2].issue(keepAlive.getId());
      else if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) {
         String message = chat.content().getString().toLowerCase(java.util.Locale.ROOT);
         if ((message.contains("duplicatepong") || message.contains("duplicateteleportconfirm"))
            && System.currentTimeMillis() - LAST_FLAG_REPORT.getOrDefault(connection, 0L) >= 5000L) {
            LAST_FLAG_REPORT.put(connection, System.currentTimeMillis());
            Client.LOGGER.info("[ProtocolAudit] server alert; issued/submitted/unsolicited/pending {}", snapshot(connection));
         }
      }
   }

   public static synchronized void submitted(Object connection, Packet<?> packet) {
      Replies[] replies;
      long previous;
      if (packet instanceof ServerboundPongPacket pong) {
         replies = state(connection); previous = replies[0].unsolicited; replies[0].reply(pong.getId());
         if (replies[0].unsolicited != previous) report(connection);
      } else if (packet instanceof ServerboundAcceptTeleportationPacket teleport) {
         replies = state(connection); previous = replies[1].unsolicited; replies[1].reply(teleport.getId());
         if (replies[1].unsolicited != previous) report(connection);
      } else if (packet instanceof ServerboundKeepAlivePacket keepAlive) {
         replies = state(connection); previous = replies[2].unsolicited; replies[2].reply(keepAlive.getId());
         if (replies[2].unsolicited != previous) report(connection);
      }
   }

   /** issued / submitted / unsolicited / distinct outstanding IDs, per current connection. */
   public static synchronized String snapshot(Object connection) {
      Replies[] replies = state(connection);
      return "ping=" + replies[0].summary() + " teleport=" + replies[1].summary() + " keepalive=" + replies[2].summary();
   }

   public static synchronized void report(Object connection) {
      Replies[] replies = state(connection);
      long errors = replies[0].unsolicited + replies[1].unsolicited + replies[2].unsolicited;
      if (errors == 0 || errors <= 3 || errors % 100 == 0)
         Client.LOGGER.info("[ProtocolAudit] issued/submitted/unsolicited/pending {}", snapshot(connection));
   }
}
