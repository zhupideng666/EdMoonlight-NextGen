package wtf.moonlight.util;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.entity.Entity;

public final class ServerUtil {
   public static ServerUtil.Server server = ServerUtil.Server.Unknown;
   private static final Map<String, Long> serverIpPingCache = new HashMap<>();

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
      String[] strings = new String[]{"CLICK TO PLAY"};
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return false;
      }

      for (Entity entity : mc.level.entitiesForRendering()) {
         String name = StringUtil.legacy(entity.getName());
         if (name.startsWith("§e§l")) {
            for (String string : strings) {
               if (name.equals("§e§l" + string)) {
                  return true;
               }
            }
         }
      }

      return false;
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
