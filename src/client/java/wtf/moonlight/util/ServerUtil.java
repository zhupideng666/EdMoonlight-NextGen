package wtf.moonlight.util;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.entity.player.Player;

public final class ServerUtil {
   public static ServerUtil.Server server = ServerUtil.Server.Unknown;
   private static final Map<String, Long> serverIpPingCache = new HashMap<>();
   private static volatile boolean hypixelLobby;

   public static void update(String ip, long ping) {
      serverIpPingCache.put(ip, ping);
   }

   public static boolean isOnServer(String ip) {
      return !Minecraft.getInstance().hasSingleplayerServer() && getCurrentServerIP().endsWith(ip);
   }

   public static String getCurrentServerIP() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.hasSingleplayerServer()) {
         return "Singleplayer";
      }
      ServerData data = mc.getCurrentServer();
      return data != null ? data.ip : "";
   }

   public static boolean isHypixelLobby() {
      // PacketEvent is also delivered on Netty. Read the client-thread snapshot there.
      return hypixelLobby;
   }

   /** Refreshes the lobby marker on the client thread; Legacy checked playerEntities only. */
   public static void refreshHypixelLobby() {
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isSameThread()) {
         return;
      }
      if (mc.level == null) {
         hypixelLobby = false;
         return;
      }

      boolean lobby = false;
      for (Player player : mc.level.players()) {
         if (player != null && "§e§lCLICK TO PLAY".equals(StringUtil.legacy(player.getName()))) {
            lobby = true;
            break;
         }
      }
      hypixelLobby = lobby;
   }

   public static boolean isOnHypixel() {
      return isOnServer("hypixel.net");
   }

   public static boolean isOnLoyisa() {
      return isOnServer("eu.loyisa.cn");
   }

   public static ServerUtil.Server getServer() {
      return server;
   }

   public static enum Server {
      Hypixel,
      HypixelCN,
      Mineplex,
      CubeCraft,
      Unknown,
      SinglePlayer;
   }
}
