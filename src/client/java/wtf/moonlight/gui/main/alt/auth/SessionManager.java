package wtf.moonlight.gui.main.alt.auth;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.User;
import net.minecraft.core.UUIDUtil;
import wtf.moonlight.util.misc.InstanceAccess;

public class SessionManager {
   public static User getSession() {
      return InstanceAccess.mc.getUser();
   }

   /** 1.8 set Minecraft.session by reflection; 1.21 also rebuilds the session-bound services. */
   public static void setSession(User session) {
      wtf.moonlight.gui.ext.UserSwitchExt.of(InstanceAccess.mc).ed$setUser(session);
   }

   /**
    * 1.8 {@code new Session(name, uuid, token, type)}. An empty or invalid uuid becomes the offline uuid of the name;
    * type "microsoft"/"msa" becomes a Microsoft account, everything else a legacy/offline session.
    */
   public static User create(String name, String uuid, String token, String type) {
      UUID id;
      try {
         id = uuid == null || uuid.isEmpty() ? UUIDUtil.createOfflinePlayerUUID(name) : com.mojang.util.UndashedUuid.fromStringLenient(uuid);
      } catch (IllegalArgumentException exception) {
         id = UUIDUtil.createOfflinePlayerUUID(name);
      }
      return new User(name, id, token == null || token.isEmpty() ? "0" : token, Optional.empty(), Optional.empty());
   }

   public static User create(String name, UUID uuid, String token, String type) {
      return new User(name, uuid, token == null || token.isEmpty() ? "0" : token, Optional.empty(), Optional.empty());
   }
}
